package com.ovigest.core.zootech

import kotlin.math.pow

/**
 * LOT G5 — Barymétrie ovine : estimation du poids vif SANS balance à partir du tour de
 * poitrine (périmètre thoracique, mètre ruban juste derrière les épaules, 4e côte,
 * animal debout, ruban ajusté sans serrer).
 *
 * Modèles PUBLIÉS et VALIDÉS sur ovins (jamais de coefficient inventé) :
 *
 *  - [FAT_TAILED] : moutons à queue grasse (type Barbarine / Adilo-Doyogena), agneaux,
 *    jeunes et adultes non gestants. Log10(PV) = 0,408 + 0,015 × PT.
 *    Wamatu J. & Alkhtib A. (2021), « Feasibility of heart girth models in estimating
 *    live weight of fat-long-tailed sheep », Veterinary Medicine and Science 7:1287–1296,
 *    doi:10.1002/vms3.476 (ICARDA). n = 320, PT 52–90 cm, PV 16–60 kg ;
 *    erreur de prédiction 95e percentile = 6,3 % (modèle Box-Cox log10, seul ≤ 10 %).
 *
 *  - [HAIR_EWE] : brebis adultes de type poil, NON gestantes et NON allaitantes.
 *    PV = −47,97 + 1,07 × PT. Chay-Canul A.J. et al. (2019), « Development and evaluation
 *    of equations to predict body weight of Pelibuey ewes using heart girth »,
 *    Revista Mexicana de Ciencias Pecuarias 10(3) (SciELO S2007-11242019000300767).
 *    n = 366, PT 70–114 cm, PV 25,5–75 kg, RMSE 3,46 kg ; validation indépendante
 *    (n = 67) : R² = 0,913, CCC = 0,95, RMSEP ≈ 9,3 % du poids observé.
 *
 * Honnêteté (conventions core/zootech) :
 *  - le résultat est TOUJOURS [ZootechResult.Estimated] (jamais Measured) ;
 *  - hors plage validée du modèle → INVALID_INPUT : AUCUNE extrapolation silencieuse
 *    (même convention que GrowthMetrics.interpolateWeightKg) ;
 *  - les équations sont spécifiques au type racial : transférées à d'autres races,
 *    l'erreur published peut dépasser 10–20 % (Wamatu & Alkhtib 2021 ; Boujenane &
 *    Halhaly 2015, Sardi/Timahdite). D'où l'ÉTALONNAGE optionnel par l'éleveur :
 *    facteur = poids réel / estimation brute, borné [MIN_CALIBRATION_FACTOR,
 *    MAX_CALIBRATION_FACTOR] — un écart > 30–40 % signale une erreur de mesure ou un
 *    animal hors morphotype : refusé plutôt que de poisoning les estimations futures.
 *
 * Fonctions pures, testées JVM (WeightEstimationTest).
 */
enum class GirthModel(
    /** Borne basse de la plage de PT validée par l'étude source (cm, inclus). */
    val minGirthCm: Double,
    /** Borne haute de la plage de PT validée par l'étude source (cm, inclus). */
    val maxGirthCm: Double,
    /** Erreur relative documentée (%, 95e percentile / RMSEP selon l'étude). */
    val relativeErrorPercent: Double,
) {
    /** Queue grasse — ICARDA 2021 (Adilo/Doyogena), log-linéaire, PT 52–90 cm. */
    FAT_TAILED(52.0, 90.0, 6.3),

    /** Brebis adulte de type poil — Chay-Canul 2019 (Pelibuey), linéaire, PT 70–114 cm. */
    HAIR_EWE(70.0, 114.0, 9.3),
    ;

    /** Équation source, sans garde (les gardes sont dans [WeightEstimation]). */
    internal fun rawWeightKg(girthCm: Double): Double = when (this) {
        FAT_TAILED -> 10.0.pow(0.408 + 0.015 * girthCm)
        HAIR_EWE -> -47.97 + 1.07 * girthCm
    }
}

/**
 * LOT G5 — moteur de barymétrie. Toutes les fonctions sont pures.
 * Unité de sortie : kg ([Units.KG]) ; facteur d'étalonnage : sans dimension ([Units.FRACTION]).
 */
object WeightEstimation {

    /** Garde anti-étalonnage aberrant : facteur = poids réel / estimation brute. */
    const val MIN_CALIBRATION_FACTOR = 0.70
    const val MAX_CALIBRATION_FACTOR = 1.40

    /**
     * Estimation du poids vif (kg) depuis le tour de poitrine (cm).
     * - PT non fini ou ≤ 0 → INVALID_INPUT ;
     * - PT hors plage validée du modèle → INVALID_INPUT (pas d'extrapolation) ;
     * - facteur non fini ou hors [0,70 ; 1,40] → INVALID_INPUT.
     * Le facteur 1,0 (défaut) = modèle source non étalonné.
     */
    fun estimateFromHeartGirth(
        girthCm: Double,
        model: GirthModel,
        calibrationFactor: Double = 1.0,
    ): ZootechResult<Double> {
        if (!girthCm.isFinite() || girthCm <= 0.0) return invalidInput()
        if (girthCm < model.minGirthCm || girthCm > model.maxGirthCm) return invalidInput()
        if (!calibrationFactor.isFinite() ||
            calibrationFactor < MIN_CALIBRATION_FACTOR ||
            calibrationFactor > MAX_CALIBRATION_FACTOR
        ) return invalidInput()
        val kg = model.rawWeightKg(girthCm) * calibrationFactor
        if (!kg.isFinite() || kg <= 0.0) return invalidInput()
        return ZootechResult.Estimated(kg, Units.KG)
    }

    /**
     * Facteur d'étalonnage = poids réel mesuré / estimation BRUTE (facteur 1,0) du modèle.
     * - poids réel non fini ou ≤ 0 → INVALID_INPUT ;
     * - PT invalide / hors plage → même Undefined que [estimateFromHeartGirth] (propagé) ;
     * - facteur hors [0,70 ; 1,40] → INVALID_INPUT (mesure à vérifier, jamais persistée).
     */
    fun calibrationFactor(
        measuredKg: Double,
        girthCm: Double,
        model: GirthModel,
    ): ZootechResult<Double> {
        if (!measuredKg.isFinite() || measuredKg <= 0.0) return invalidInput()
        val raw = estimateFromHeartGirth(girthCm, model)
        val rawKg = raw.valueOrNull() ?: return raw
        val factor = measuredKg / rawKg
        if (!factor.isFinite() ||
            factor < MIN_CALIBRATION_FACTOR ||
            factor > MAX_CALIBRATION_FACTOR
        ) return invalidInput()
        return ZootechResult.Calculated(factor, Units.FRACTION)
    }

    /**
     * Intervalle de confiance indicatif (bas, haut) en kg, symétrique autour de
     * l'estimation, à ± [GirthModel.relativeErrorPercent] %. null si entrée invalide.
     */
    fun confidenceBandKg(estimatedKg: Double, model: GirthModel): Pair<Double, Double>? {
        if (!estimatedKg.isFinite() || estimatedKg <= 0.0) return null
        val delta = estimatedKg * model.relativeErrorPercent / 100.0
        return (estimatedKg - delta).coerceAtLeast(0.0) to (estimatedKg + delta)
    }
}