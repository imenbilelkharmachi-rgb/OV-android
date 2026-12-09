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
 * LOT ADVICE+ — langue de CONTENU pilotable et persistée (fr/en/ar), INDÉPENDANTE de la
 * langue de l'application. Résolution : paramètre explicite > préférence persistée >
 * langue système > repli « fr ». Les identifiants de conseils (module.famille.index)
 * sont stables entre langues : favoris, vus, masqués et rotation survivent au changement.
 * Le cache du catalogue est indexé par (module, langue) : chaque langue est construite
 * une seule fois, 100 % hors ligne (ressources Markdown embarquées), puis DÉDUPLIQUÉE par
 * contenu (AdviceDedup) — les doublons sont éliminés à la source, pas dans l'interface.
 */
@Singleton
class AdviceManager @Inject constructor(
    private val prefs: AdvicePreferences,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Réglage utilisateur persistant (DataStore applicatif) : survit au redémarrage. */
    val enabled: StateFlow<Boolean> = settingsRepository.observePreferences()
        .map { it.adviceEnabled }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), true)

    /** Langue de contenu choisie ; null = suivre la langue système (défaut historique). */
    val language: StateFlow<String?> = prefs.language
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val favorites: Flow<Set<String>> = prefs.favorites

    private val cache = ConcurrentHashMap<String, AdviceDedup.Result>()

    fun availableModules(): List<AdviceModule> = AdviceCatalog.availableModules()

    /** Persiste la langue de contenu (null = système). N'affecte PAS la langue de l'app. */
    suspend fun setLanguage(tag: String?) = withContext(io) {
        prefs.setLanguage(tag?.let { normalizeLanguage(it) })
    }

    private suspend fun resolveLang(explicit: String?): String =
        normalizeLanguage(explicit ?: prefs.languageNow() ?: Locale.getDefault().language)

    suspend fun catalog(module: AdviceModule, lang: String? = null): List<AdviceTip> = withContext(io) {
        val resolved = resolveLang(lang)
        cache.getOrPut("${module.key}:$resolved") { AdviceDedup.dedupe(AdviceCatalog.build(module, resolved)) }.tips
    }

    suspend fun tipById(module: AdviceModule, id: String, lang: String? = null): AdviceTip? = withContext(io) {
        val resolved = resolveLang(lang)
        val result = cache.getOrPut("${module.key}:$resolved") { AdviceDedup.dedupe(AdviceCatalog.build(module, resolved)) }
        val canonical = result.aliases[id] ?: id
        result.tips.firstOrNull { it.id == canonical }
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
        sorted[(index + 1) % sorted.size]
    }

    suspend fun toggleFavorite(id: String) = withContext(io) { prefs.toggleFavorite(id) }
    suspend fun markSeen(id: String) = withContext(io) { prefs.markSeen(id) }
    suspend fun dismissToday(id: String) = withContext(io) { prefs.dismiss(id, today()) }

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
        /** Normalise un tag vers fr/en/ar ; tout tag inconnu retombe sur « fr » (contrat KnowledgeLoader). */
        fun normalizeLanguage(tag: String?): String =
            if (tag in setOf("fr", "en", "ar")) tag!! else "fr"
    }
}