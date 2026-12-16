package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LOT G5 — exactitude du moteur de barymétrie : valeurs publiées, gardes, étalonnage.
 * :core:zootech:test
 */
class WeightEstimationTest {

    private fun <T> ZootechResult<T>.requireValue(): T = when (this) {
        is ZootechResult.Measured -> value
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Undefined -> error("Résultat inattendu : Undefined($reason)")
    }

    // ---- Modèle queue grasse (ICARDA 2021) : Log10(PV) = 0,408 + 0,015 × PT ----

    @Test
    fun fatTailed_nominal_matchesPublishedEquation() {
        // PT 72 → 10^1,488 ≈ 30,761 kg (moyenne de l'étude : ~30 kg à PT 71,7 cm).
        val r72 = WeightEstimation.estimateFromHeartGirth(72.0, GirthModel.FAT_TAILED)
        assertTrue(r72 is ZootechResult.Estimated)
        assertEquals(Units.KG, (r72 as ZootechResult.Estimated).unit)
        assertEquals(30.761, r72.requireValue(), 0.001)
        // Bornes de la plage validée : 52 cm → 10^1,188 ≈ 15,417 ; 90 cm → 10^1,758 ≈ 57,280.
        assertEquals(15.417, WeightEstimation.estimateFromHeartGirth(52.0, GirthModel.FAT_TAILED).requireValue(), 0.001)
        assertEquals(57.280, WeightEstimation.estimateFromHeartGirth(90.0, GirthModel.FAT_TAILED).requireValue(), 0.001)
    }

    @Test
    fun fatTailed_resultIsAlwaysEstimated_neverMeasured() {
        val r = WeightEstimation.estimateFromHeartGirth(70.0, GirthModel.FAT_TAILED)
        assertTrue(r is ZootechResult.Estimated)
    }

    // ---- Modèle brebis poil (Chay-Canul 2019) : PV = −47,97 + 1,07 × PT ----

    @Test
    fun hairEwe_nominal_matchesPublishedEquation() {
        // PT moyen de l'étude : 87,55 cm → 45,7085 kg (moyenne observée 45,7 kg).
        assertEquals(45.7085, WeightEstimation.estimateFromHeartGirth(87.55, GirthModel.HAIR_EWE).requireValue(), 1e-4)
        assertEquals(26.93, WeightEstimation.estimateFromHeartGirth(70.0, GirthModel.HAIR_EWE).requireValue(), 1e-9)
        assertEquals(73.99, WeightEstimation.estimateFromHeartGirth(114.0, GirthModel.HAIR_EWE).requireValue(), 1e-9)
    }

    // ---- Gardes : plage validée, entrées non finies ----

    @Test
    fun outOfValidatedRange_isInvalid_noExtrapolation() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(51.9, GirthModel.FAT_TAILED))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(90.1, GirthModel.FAT_TAILED))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(69.9, GirthModel.HAIR_EWE))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(114.1, GirthModel.HAIR_EWE))
    }

    @Test
    fun invalidGirth_isInvalid() {
        listOf(0.0, -10.0, Double.NaN, Double.POSITIVE_INFINITY).forEach { bad ->
            assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(bad, GirthModel.FAT_TAILED))
            assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(bad, GirthModel.HAIR_EWE))
        }
    }

    @Test
    fun invalidCalibrationFactor_isInvalid() {
        listOf(0.5, 1.5, Double.NaN, Double.POSITIVE_INFINITY).forEach { bad ->
            assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.estimateFromHeartGirth(72.0, GirthModel.FAT_TAILED, bad))
        }
    }

    // ---- Étalonnage ----

    @Test
    fun calibration_roundTrip_reproducesMeasuredWeight() {
        val raw = WeightEstimation.estimateFromHeartGirth(72.0, GirthModel.FAT_TAILED).requireValue()
        val factorResult = WeightEstimation.calibrationFactor(33.0, 72.0, GirthModel.FAT_TAILED)
        assertTrue(factorResult is ZootechResult.Calculated)
        assertEquals(Units.FRACTION, (factorResult as ZootechResult.Calculated).unit)
        assertEquals(33.0 / raw, factorResult.value, 1e-12)
        val calibrated = WeightEstimation.estimateFromHeartGirth(72.0, GirthModel.FAT_TAILED, factorResult.value)
        assertEquals(33.0, calibrated.requireValue(), 1e-9)
    }

    @Test
    fun calibration_interiorFactors_accepted() {
        val raw = WeightEstimation.estimateFromHeartGirth(80.0, GirthModel.HAIR_EWE).requireValue()
        assertEquals(0.75, WeightEstimation.calibrationFactor(0.75 * raw, 80.0, GirthModel.HAIR_EWE).requireValue(), 1e-9)
        assertEquals(1.30, WeightEstimation.calibrationFactor(1.30 * raw, 80.0, GirthModel.HAIR_EWE).requireValue(), 1e-9)
    }

    @Test
    fun calibration_outsideClamp_isRejected() {
        // 50 kg pour PT 72 (queue grasse) → facteur ≈ 1,63 > 1,40 : refusé.
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.calibrationFactor(50.0, 72.0, GirthModel.FAT_TAILED))
        // 15 kg pour PT 72 → facteur ≈ 0,49 < 0,70 : refusé.
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.calibrationFactor(15.0, 72.0, GirthModel.FAT_TAILED))
    }

    @Test
    fun calibration_invalidMeasuredWeight_isInvalid() {
        listOf(0.0, -5.0, Double.NaN).forEach { bad ->
            assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.calibrationFactor(bad, 72.0, GirthModel.FAT_TAILED))
        }
    }

    @Test
    fun calibration_outOfRangeGirth_propagatesUndefined() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), WeightEstimation.calibrationFactor(30.0, 95.0, GirthModel.FAT_TAILED))
    }

    // ---- Intervalle de confiance ----

    @Test
    fun confidenceBand_nominal_symmetric() {
        val fat = WeightEstimation.confidenceBandKg(30.0, GirthModel.FAT_TAILED)!!
        assertEquals(28.11, fat.first, 1e-9)   // 30 − 6,3 %
        assertEquals(31.89, fat.second, 1e-9)  // 30 + 6,3 %
        val hair = WeightEstimation.confidenceBandKg(45.0, GirthModel.HAIR_EWE)!!
        assertEquals(40.815, hair.first, 1e-9) // 45 − 9,3 %
        assertEquals(49.185, hair.second, 1e-9)
    }

    @Test
    fun confidenceBand_invalidInput_isNull() {
        assertNull(WeightEstimation.confidenceBandKg(0.0, GirthModel.FAT_TAILED))
        assertNull(WeightEstimation.confidenceBandKg(-1.0, GirthModel.FAT_TAILED))
        assertNull(WeightEstimation.confidenceBandKg(Double.NaN, GirthModel.HAIR_EWE))
    }
}