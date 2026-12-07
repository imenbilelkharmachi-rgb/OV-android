package com.ovigest.core.advice

/** Modules de l'application couverts par le moteur de conseils. */
enum class AdviceModule(val key: String) {
    DASHBOARD("dashboard"), FLOCK("flock"), GENETICS("genetics"), REPRODUCTION("reproduction"),
    LAMBING("lambing"), GROWTH("growth"), HEALTH("health"), NUTRITION("nutrition"),
    PRODUCTION("production"), INFRASTRUCTURE("infrastructure"), ECONOMICS("economics"),
    REPORTS("reports"), SETTINGS("settings"), BACKUP("backup"), SYNC("sync");

    companion object {
        fun fromKey(key: String?): AdviceModule? = entries.firstOrNull { it.key == key }
    }
}

/** Catégories thématiques transversales (couleur + icône dédiées côté UI). */
enum class AdviceCategory { NUTRITION, HEALTH, REPRODUCTION, GENETICS, GROWTH, MANAGEMENT, WELFARE, ECONOMY, DATA }

/** Niveaux de priorité : essentiel (sécurité/santé), recommandé (bonne pratique), approfondi (expertise). */
enum class AdvicePriority { ESSENTIAL, RECOMMENDED, ADVANCED }

/** Référence scientifique ou professionnelle vérifiée (citation bibliographique stable). */
data class AdviceSource(val id: String, val citation: String)

object AdviceSources {
    val NRC = AdviceSource("nrc2007", "NRC (2007). Nutrient Requirements of Small Ruminants. National Academies Press, Washington DC.")
    val INRA = AdviceSource("inra2018", "INRA (2018). Alimentation des ruminants : apports nutritionnels, besoins et réponses. Éditions Quæ.")
    val MERCK = AdviceSource("merck", "Merck Veterinary Manual — Sheep: Management, Nutrition & Disease (revue par vétérinaires).")
    val FAO = AdviceSource("fao", "FAO — Production et santé des petits ruminants : guides techniques d'élevage.")
    val FAWC = AdviceSource("fawc", "FAWC — Farm Animal Welfare Council : les cinq libertés fondamentales.")
    val WOAH = AdviceSource("woah", "WOAH (OIE) — Code sanitaire pour les animaux terrestres : identification, biosécurité, transport.")
    val PUGH = AdviceSource("pugh", "Pugh D.G. & Baird N.N. (2012). Sheep and Goat Medicine, 2e éd., Elsevier.")
    val SARGISON = AdviceSource("sargison", "Sargison N. (2008). Sheep Flock Health: A Planned Approach. Blackwell Publishing.")
    val ALL: List<AdviceSource> = listOf(NRC, INRA, MERCK, FAO, FAWC, WOAH, PUGH, SARGISON)
}

/** Conseil concret, contextualisé et sourcé. Identifiant stable : module.famille.index. */
data class AdviceTip(
    val id: String,
    val module: AdviceModule,
    val category: AdviceCategory,
    val theme: String,
    val priority: AdvicePriority,
    val title: String,
    val body: String,
    val sources: List<AdviceSource>,
    val tags: Set<String>,
)

/** Contexte de navigation : module actif + signaux (saison, stade, type d'écran…). */
data class AdviceContext(val module: AdviceModule, val tags: Set<String> = emptySet())