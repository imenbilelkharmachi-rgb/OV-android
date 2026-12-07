package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.AdviceSource
import java.util.Locale

/** Famille de connaissances vérifiées : 28 variantes contextuelles = 28 conseils distincts. */
internal data class TipFamily(
    val key: String,
    val category: AdviceCategory,
    val themeKey: String,
    val priority: AdvicePriority,
    val sources: List<AdviceSource>,
    val variants: List<Map<String, String>>,
)

/** Variante nommée (sources vararg) — conservée pour compatibilité. */
internal fun fam(
    key: String,
    category: AdviceCategory,
    themeKey: String,
    priority: AdvicePriority,
    vararg sources: AdviceSource,
    variants: List<Map<String, String>>,
): TipFamily {
    check(variants.size == 28) { "Famille $key : ${variants.size} variantes ≠ 28" }
    return TipFamily(key, category, themeKey, priority, sources.toList(), variants)
}

/**
 * Surcharge à UNE source positionnelle.
 */
internal fun fam(
    key: String,
    category: AdviceCategory,
    themeKey: String,
    priority: AdvicePriority,
    source: AdviceSource,
    variants: List<Map<String, String>>,
): TipFamily {
    check(variants.size == 28) { "Famille $key : ${variants.size} variantes ≠ 28" }
    return TipFamily(key, category, themeKey, priority, listOf(source), variants)
}

/**
 * LOT 2 — surcharge à DEUX sources positionnelles : les appels des lots 1 et 2
 * passent (clé, catégorie, thème, priorité, source1, source2, variantes) sans
 * argument nommé. Résolution d'overload Kotlin : cette signature est choisie.
 */
internal fun fam(
    key: String,
    category: AdviceCategory,
    themeKey: String,
    priority: AdvicePriority,
    source1: AdviceSource,
    source2: AdviceSource,
    variants: List<Map<String, String>>,
): TipFamily {
    check(variants.size == 28) { "Famille $key : ${variants.size} variantes ≠ 28" }
    return TipFamily(key, category, themeKey, priority, listOf(source1, source2), variants)
}

/** Produit cartésien d'axes nommés ; le produit des tailles doit valoir 28. */
internal fun grid(
    vararg axes: Pair<String, List<String>>,
    compute: (Map<String, String>) -> Map<String, String> = { it },
): List<Map<String, String>> {
    var acc = listOf(mapOf<String, String>())
    axes.forEach { (name, values) -> acc = acc.flatMap { m -> values.map { m + (name to it) } } }
    return acc.map(compute)
}

/** Format numérique neutre (le rendu final localise les chiffres : fr/ar/en). */
internal fun n(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.ROOT, "%.1f", v)

// ---- Axes partagés (traduits via le dictionnaire des fichiers linguistiques) ----
internal val CLASSES7 = listOf("ewe_dry", "ewe_gest", "ewe_lact", "ram", "ewe_lamb", "ram_lamb", "lamb")
internal val SEASONS4 = listOf("winter", "spring", "summer", "autumn")
internal val STAGES7 = listOf("mating", "early_gest", "late_gest", "lambing", "lactation", "weaning", "dry")
internal val SYSTEMS4 = listOf("pastoral", "agropastoral", "intensive", "feedlot")
internal val MOMENTS4 = listOf("before_mating", "mid_gest", "late_gest", "weaning")
internal val AGES7 = listOf("newborn", "suckling", "weaned", "hogget", "young_adult", "adult", "aged")
internal val BREEDS7 = listOf("barbarine", "ouled_djellal", "dman", "timahdite", "sardi", "merinos", "suffolk")
internal val LITTER4 = listOf("single", "twin", "triplet", "quad")
internal val RAMAGES4 = listOf("ram_lamb", "hogget", "adult", "aged")
internal val BCS4 = listOf("thin", "fair", "good", "fat")
internal val WEEKS7 = listOf("w6", "w5", "w4", "w3", "w2", "w1", "w0")
internal val DAYS7 = listOf("d1", "d2", "d3", "d4", "d5", "d6", "d7")
internal val HOURS7 = listOf("h0", "h1", "h2", "h4", "h6", "h12", "h24")