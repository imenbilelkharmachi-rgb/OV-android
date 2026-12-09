package com.ovigest.core.advice

import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Assistant pédagogique intégré : sélection contextuelle, rotation quotidienne déterministe,
 * priorités, favoris et historique. La désactivation masque tout affichage sans rien supprimer.
 *
 * Langue de CONTENU pilotable et persistée (fr/en/ar), INDÉPENDANTE de la langue de l'app.
 * Le cache est indexé par (module, langue) ; le catalogue est DÉDUPLIQUÉ par titre rendu
 * (AdviceDedup) — chaque conseil n'apparaît qu'une seule fois dans la liste.
 *
 * [favoriteIds] canonicalise les favoris (alias de déduplication → représentant) pour
 * l'affichage ; les écritures (favoris / lus / masqués) sont elles aussi canonicalisées,
 * afin qu'aucune donnée ne soit perdue lorsqu'un identifiant écarté est référencé.
 */
@Singleton
class AdviceManager @Inject constructor(
    private val prefs: AdvicePreferences,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
) {
    val enabled: StateFlow<Boolean> = settingsRepository.observePreferences()
        .map { it.adviceEnabled }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), true)

    val language: StateFlow<String?> = prefs.language
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val favorites: Flow<Set<String>> = prefs.favorites

    private val cache = ConcurrentHashMap<String, AdviceDedup.Result>()

    fun availableModules(): List<AdviceModule> = AdviceCatalog.availableModules()

    suspend fun setLanguage(tag: String?) = withContext(io) {
        prefs.setLanguage(tag?.let { normalizeLanguage(it) })
    }

    private suspend fun resolveLang(explicit: String?): String =
        normalizeLanguage(explicit ?: prefs.languageNow() ?: Locale.getDefault().language)

    /**
     * CORRECTIF — déduplication UNIQUE du catalogue BRUT (et non de [AdviceCatalog.build] déjà
     * dédupliqué) : la table d'alias variante → représentant est ainsi correctement peuplée,
     * ce qui rétablit la canonicalisation des favoris / lus / masqués. [Result.tips] est
     * strictement identique à [AdviceCatalog.build] pour le même (module, langue).
     */
    private fun deduped(module: AdviceModule, resolved: String): AdviceDedup.Result =
        cache.getOrPut("${module.key}:$resolved") { AdviceDedup.dedupe(AdviceCatalog.buildRaw(module, resolved)) }

    private suspend fun canonicalId(id: String): String {
        val module = AdviceModule.fromKey(id.substringBefore('.')) ?: return id
        return deduped(module, resolveLang(null)).aliases[id] ?: id
    }

    suspend fun catalog(module: AdviceModule, lang: String? = null): List<AdviceTip> = withContext(io) {
        deduped(module, resolveLang(lang)).tips
    }

    suspend fun tipById(module: AdviceModule, id: String, lang: String? = null): AdviceTip? = withContext(io) {
        val result = deduped(module, resolveLang(lang))
        val canonical = result.aliases[id] ?: id
        result.tips.firstOrNull { it.id == canonical }
    }

    /** Favoris canonicalisés pour un module (alias → représentant), pour l'affichage. */
    suspend fun favoriteIds(module: AdviceModule, lang: String?, ids: Set<String>): Set<String> = withContext(io) {
        if (ids.isEmpty()) return@withContext ids
        val aliases = deduped(module, resolveLang(lang)).aliases
        ids.mapTo(HashSet()) { aliases[it] ?: it }
    }

    /** Meilleur conseil pour le contexte : priorité, signaux, non-lu, rotation du jour. */
    suspend fun contextual(module: AdviceModule, tags: Set<String>, lang: String? = null): AdviceTip? = withContext(io) {
        val tips = catalog(module, lang)
        if (tips.isEmpty()) return@withContext null
        val day = today()
        val dismissed = prefs.dismissedFor(day)
        val seen = prefs.seenNow()
        val ctx = tags + seasonTag()
        tips.filter { it.id !in dismissed }.maxByOrNull { score(it, ctx, seen, day) }
    }

    /** Rotation « Suivant » : parcourt la liste classée, en boucle, sans répétition immédiate. */
    suspend fun rotate(module: AdviceModule, tags: Set<String>, afterId: String?, lang: String? = null): AdviceTip? = withContext(io) {
        val day = today()
        val dismissed = prefs.dismissedFor(day)
        val seen = prefs.seenNow()
        val ctx = tags + seasonTag()
        val sorted = catalog(module, lang).filter { it.id !in dismissed }.sortedByDescending { score(it, ctx, seen, day) }
        if (sorted.isEmpty()) return@withContext null
        val index = sorted.indexOfFirst { it.id == afterId }
        val next = sorted[(index + 1) % sorted.size]
        if (next.id == afterId && sorted.size > 1) sorted.first { it.id != afterId } else next
    }

    suspend fun toggleFavorite(id: String) = withContext(io) {
        val canonical = canonicalId(id)
        prefs.toggleFavorite(canonical)
        val module = AdviceModule.fromKey(id.substringBefore('.')) ?: return@withContext
        val aliases = deduped(module, resolveLang(null)).aliases
        val legacy = aliases.filterValues { it == canonical }.keys
        if (legacy.isNotEmpty()) {
            val current = prefs.favorites.first()
            legacy.filter { it in current }.forEach { prefs.toggleFavorite(it) }
        }
    }

    suspend fun markSeen(id: String) = withContext(io) { prefs.markSeen(canonicalId(id)) }
    suspend fun dismissToday(id: String) = withContext(io) { prefs.dismiss(canonicalId(id), today()) }

    private fun score(tip: AdviceTip, ctx: Set<String>, seen: Set<String>, day: Long): Int {
        val priority = when (tip.priority) {
            AdvicePriority.ESSENTIAL -> 3
            AdvicePriority.RECOMMENDED -> 2
            AdvicePriority.ADVANCED -> 1
        }
        val overlap = tip.tags.count { it in ctx }
        val unseen = if (tip.id in seen) 0 else 1
        val jitter = ((tip.id.hashCode() * 31 + day.hashCode()) and 0x7fffffff) % 7
        return priority * 10 + overlap * 6 + unseen * 3 + jitter
    }

    private fun today(): Long = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault()).toEpochDay()

    private fun seasonTag(): String = when (LocalDate.ofInstant(clock.now(), ZoneId.systemDefault()).monthValue) {
        12, 1, 2 -> "winter"
        3, 4, 5 -> "spring"
        6, 7, 8 -> "summer"
        else -> "autumn"
    }

    companion object {
        /** Normalise un tag vers fr/en/ar ; tout tag inconnu retombe sur « fr ». */
        fun normalizeLanguage(tag: String?): String =
            if (tag in setOf("fr", "en", "ar")) tag!! else "fr"
    }
}