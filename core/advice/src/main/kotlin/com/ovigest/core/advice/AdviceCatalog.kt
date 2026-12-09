package com.ovigest.core.advice

import com.ovigest.core.advice.knowledge.BackupKnowledge
import com.ovigest.core.advice.knowledge.DashboardKnowledge
import com.ovigest.core.advice.knowledge.EconomicsKnowledge
import com.ovigest.core.advice.knowledge.FlockKnowledge
import com.ovigest.core.advice.knowledge.GeneticsKnowledge
import com.ovigest.core.advice.knowledge.GrowthKnowledge
import com.ovigest.core.advice.knowledge.HealthKnowledge
import com.ovigest.core.advice.knowledge.InfrastructureKnowledge
import com.ovigest.core.advice.knowledge.KnowledgeMarkdown
import com.ovigest.core.advice.knowledge.LambingKnowledge
import com.ovigest.core.advice.knowledge.NutritionKnowledge
import com.ovigest.core.advice.knowledge.ProductionKnowledge
import com.ovigest.core.advice.knowledge.ReportsKnowledge
import com.ovigest.core.advice.knowledge.ReproductionKnowledge
import com.ovigest.core.advice.knowledge.SettingsKnowledge
import com.ovigest.core.advice.knowledge.SyncKnowledge
import com.ovigest.core.advice.knowledge.TipFamily
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Serializable
internal data class TemplateText(val t: String, val b: String)

/** Fichier linguistique indépendant du module : modèles de conseils + dictionnaire contextuel. */
@Serializable
internal data class KnowledgeFile(val templates: Map<String, TemplateText>, val dict: Map<String, String>)

/**
 * Chargeur modulaire : fichier BASE (lot 1, inchangé) + surcharge PAR MODULE
 * (`knowledge_<module>_<lang>.json`, lots 2 et 3). Les surcharges sont fusionnées
 * (templates + dict) ; chaque lot ajoute ses fichiers sans réécrire les existants.
 */
internal object KnowledgeLoader {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, KnowledgeFile>()
    private val absent = KnowledgeFile(emptyMap(), emptyMap())

    private fun safe(lang: String): String = if (lang in setOf("fr", "ar", "en")) lang else "fr"

    private fun readMd(path: String, lang: String, scope: String): KnowledgeFile? {
        val stream = KnowledgeLoader::class.java.getResourceAsStream(path) ?: return null
        return stream.use { KnowledgeMarkdown.parse(it.readBytes().decodeToString(), lang, scope) }
    }

    private fun readJson(path: String): KnowledgeFile? {
        val stream = KnowledgeLoader::class.java.getResourceAsStream(path) ?: return null
        return stream.use { json.decodeFromString<KnowledgeFile>(it.readBytes().decodeToString()) }
    }

    /**
     * Markdown d'abord (cible phase 2), repli JSON (phase 1) : transition SANS régression.
     * Tant que les .md ne sont pas livrés, les JSON existants restent la source active.
     * Les surcharges module sont mises en cache (correctif : elles étaient relues à chaque appel).
     */
    fun load(lang: String): KnowledgeFile {
        val l = safe(lang)
        return cache.getOrPut("base:$l") {
            readMd("/advice/knowledge/$l/base.md", l, "base")
                ?: readJson("/advice/knowledge_$l.json")
                ?: error("Fichier linguistique advice introuvable pour $l")
        }
    }

    fun loadModule(module: AdviceModule, lang: String): KnowledgeFile? {
        val l = safe(lang)
        val key = "module:${module.key}:$l"
        val hit = cache[key]
        if (hit != null) return if (hit === absent) null else hit
        val file = readMd("/advice/knowledge/$l/${module.key}.md", l, module.key)
            ?: readJson("/advice/knowledge_${module.key}_$l.json")
        cache[key] = file ?: absent
        return file
    }
}

/**
 * Catalogue déterministe : 25 familles × 28 contextes = 700 conseils par module.
 * Identifiants stables (module.famille.index) : favoris et historique survivent aux mises à jour.
 * LOT 3 : les 15 modules de l'application sont couverts (10 500 conseils au total).
 */
object AdviceCatalog {
    const val TIPS_PER_MODULE = 700

    internal fun families(module: AdviceModule): List<TipFamily> = when (module) {
        AdviceModule.DASHBOARD -> DashboardKnowledge.families
        AdviceModule.FLOCK -> FlockKnowledge.families
        AdviceModule.GENETICS -> GeneticsKnowledge.families
        AdviceModule.REPRODUCTION -> ReproductionKnowledge.families
        AdviceModule.LAMBING -> LambingKnowledge.families
        AdviceModule.GROWTH -> GrowthKnowledge.families
        AdviceModule.HEALTH -> HealthKnowledge.families
        AdviceModule.NUTRITION -> NutritionKnowledge.families
        AdviceModule.PRODUCTION -> ProductionKnowledge.families
        AdviceModule.INFRASTRUCTURE -> InfrastructureKnowledge.families
        AdviceModule.ECONOMICS -> EconomicsKnowledge.families
        AdviceModule.REPORTS -> ReportsKnowledge.families
        AdviceModule.SETTINGS -> SettingsKnowledge.families
        AdviceModule.BACKUP -> BackupKnowledge.families
        AdviceModule.SYNC -> SyncKnowledge.families
    }

    fun hasCatalog(module: AdviceModule): Boolean = families(module).isNotEmpty()

    fun availableModules(): List<AdviceModule> = AdviceModule.entries.filter { hasCatalog(it) }

    fun build(module: AdviceModule, langCode: String): List<AdviceTip> {
        val families = families(module)
        if (families.isEmpty()) return emptyList()
        val base = KnowledgeLoader.load(langCode)
        val overlay = KnowledgeLoader.loadModule(module, langCode)
        val templates = if (overlay == null) base.templates else base.templates + overlay.templates
        val dict = if (overlay == null) base.dict else base.dict + overlay.dict
        val locale = Locale.forLanguageTag(if (langCode in setOf("fr", "ar", "en")) langCode else "fr")
        val tips = families.flatMap { fam ->
            val tpl = templates["${module.key}.${fam.key}"]
                ?: templates["${shortModuleKey(module)}.${fam.key}"]
                ?: error("Modèle manquant : ${module.key}.${fam.key} ($langCode)")
            fam.variants.mapIndexed { index, params ->
                AdviceTip(
                    id = "${module.key}.${fam.key}.$index",
                    module = module,
                    category = fam.category,
                    theme = dict[fam.themeKey] ?: fam.themeKey,
                    priority = fam.priority,
                    title = render(tpl.t, params, dict, locale),
                    body = render(tpl.b, params, dict, locale),
                    sources = fam.sources,
                    tags = params.values.toSet() + fam.themeKey + fam.category.name.lowercase(),
                )
            }
        }
        check(tips.size == TIPS_PER_MODULE) { "Catalogue ${module.key} : ${tips.size} conseils ≠ $TIPS_PER_MODULE" }
        return tips
    }

    /**
     * CORRECTIF CRASH — l'accolade fermante DOIT être échappée (\}).
     * Le moteur regex d'Android (ICU, com.android.icu.util.regex.PatternNative) est plus
     * strict que java.util.regex du JVM desktop : un « } » littéral non échappé lève
     * PatternSyntaxException. Comme ce val vit dans l'object, l'échec se produisait en
     * <clinit> → ExceptionInInitializerError au premier accès au catalogue (crash après
     * l'onboarding), puis NoClassDefFoundError à chaque accès suivant. Les tests JVM
     * passaient car le JVM tolère « } » seul. Comportement strictement identique :
     * matche {slot} dans les modèles, sur JVM ET sur Android.
     */
    private val slotRegex = Regex("\\{(\\w+)\\}")

    private fun render(template: String, params: Map<String, String>, dict: Map<String, String>, locale: Locale): String =
        slotRegex.replace(template) { match ->
            val raw = params[match.groupValues[1]] ?: return@replace match.value
            val numeric = raw.toDoubleOrNull()
            if (numeric != null) {
                val format = NumberFormat.getInstance(locale)
                val decimals = if (raw.contains('.')) 1 else 0
                format.minimumFractionDigits = decimals
                format.maximumFractionDigits = decimals
                format.format(numeric)
            } else {
                dict[raw] ?: raw
            }
        }

    private fun shortModuleKey(module: AdviceModule): String = when (module) {
        AdviceModule.INFRASTRUCTURE -> "infra"
        AdviceModule.ECONOMICS -> "econ"
        AdviceModule.REPORTS -> "rep"
        AdviceModule.SETTINGS -> "set"
        AdviceModule.BACKUP -> "bak"
        AdviceModule.SYNC -> "syn"
        else -> module.key
    }
}