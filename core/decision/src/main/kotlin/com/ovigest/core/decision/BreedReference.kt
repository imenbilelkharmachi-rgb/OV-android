package com.ovigest.core.decision

import java.text.Normalizer

/**
 * Référentiel racial INDICATIF (systèmes extensifs / semi-extensifs d'Afrique du Nord).
 * Utilisé UNIQUEMENT comme ancrage ESTIMATED quand aucun objectif de croissance (GrowthTarget)
 * n'est enregistré pour la race/sexe/âge. Jamais de valeur substituée à une mesure.
 *
 * Sources : INRA (2018) ; NRC (2007) ; Safari et al. (2005, Livest. Prod. Sci. 92:271–289) ;
 * FAO — races ovines nord-africaines ; travaux INRAT/INAT (Tunisie) sur Barbarine / QFO /
 * Noire de Thibar / Sicilo-Sarde / D'man. Valeurs arrondies, volontairement prudentes.
 */
internal object BreedReference {

    data class Profile(
        val key: String,
        val adultFemaleKg: Double,
        val adultMaleKg: Double,
        val gmq0to90: Double,
        val gmq90to180: Double,
        val gmq180to365: Double,
        val prolificacy: Double,
        val dairy: Boolean,
    )

    private val profiles = listOf(
        Profile("barbarine", 50.0, 70.0, 0.22, 0.16, 0.11, 1.15, false),
        Profile("qfo", 48.0, 68.0, 0.21, 0.15, 0.10, 1.10, false),
        Profile("thibar", 52.0, 72.0, 0.23, 0.17, 0.12, 1.20, false),
        Profile("sicilo", 48.0, 65.0, 0.20, 0.14, 0.10, 1.30, true),
        Profile("dman", 38.0, 52.0, 0.18, 0.13, 0.09, 2.10, false),
        Profile("awassi", 55.0, 75.0, 0.24, 0.18, 0.13, 1.30, true),
        Profile("lacaune", 55.0, 75.0, 0.24, 0.18, 0.13, 1.40, true),
    )

    /** Race générique extensive (repli honnête quand la race n'est pas reconnue). */
    val generic = Profile("generic", 48.0, 68.0, 0.20, 0.15, 0.10, 1.20, false)

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace("\\p{M}+".toRegex(), "")
            .replace("'", "")
            .replace("-", " ")

    fun match(breedName: String?): Profile? {
        if (breedName.isNullOrBlank()) return null
        val n = normalize(breedName)
        return when {
            "barbarine" in n -> profiles[0]
            "queue fine" in n || "qfo" in n || "ouest" in n -> profiles[1]
            "thibar" in n -> profiles[2]
            "sicilo" in n || "sarde" in n -> profiles[3]
            "dman" in n || "d man" in n -> profiles[4]
            "awassi" in n || "ossimi" in n -> profiles[5]
            "lacaune" in n -> profiles[6]
            else -> null
        }
    }

    fun expectedGmq(p: Profile, ageDays: Int?): Double = when {
        ageDays == null -> p.gmq90to180
        ageDays <= 90 -> p.gmq0to90
        ageDays <= 180 -> p.gmq90to180
        else -> p.gmq180to365
    }

    /** Score 0–100 à partir du ratio GMQ observé / GMQ attendu (ancrage ESTIMATED). */
    fun anchor(gmq: Double, expected: Double): Double {
        if (expected <= 0.0) return 50.0
        val r = gmq / expected
        return when {
            r <= 0.0 -> 0.0
            r <= 0.20 -> lerp(r, 0.0, 0.20, 0.0, 20.0)
            r <= 0.45 -> lerp(r, 0.20, 0.45, 20.0, 45.0)
            r <= 0.70 -> lerp(r, 0.45, 0.70, 45.0, 70.0)
            r <= 1.00 -> lerp(r, 0.70, 1.00, 70.0, 100.0)
            else -> 100.0
        }
    }

    private fun lerp(x: Double, x0: Double, x1: Double, y0: Double, y1: Double): Double =
        y0 + (x - x0) / (x1 - x0) * (y1 - y0)
}