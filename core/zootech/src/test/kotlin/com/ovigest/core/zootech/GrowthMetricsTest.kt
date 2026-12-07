package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GrowthMetricsTest {
    private fun <T> ZootechResult<T>.requireValue(): T = when (this) {
        is ZootechResult.Measured -> value
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Undefined -> error("Résultat inattendu : Undefined($reason)")
    }

    @Test
    fun gmq_nominal() {
        val result = GrowthMetrics.averageDailyGainKg(30.0, 50.0, 40)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(0.5, result.requireValue(), 1e-9)
        assertEquals(Units.KG_PER_DAY, (result as ZootechResult.Calculated).unit)
    }

    @Test
    fun gmq_zeroDays_isUndefined() {
        val result = GrowthMetrics.averageDailyGainKg(30.0, 50.0, 0)
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), result)
    }

    @Test
    fun gmq_negativeDays_isUndefined() {
        val result = GrowthMetrics.averageDailyGainKg(30.0, 50.0, -5)
        assertEquals(ZootechResult.Undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL), result)
    }

    @Test
    fun gmq_invalidWeights() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), GrowthMetrics.averageDailyGainKg(0.0, 50.0, 10))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), GrowthMetrics.averageDailyGainKg(30.0, -1.0, 10))
    }

    @Test
    fun gmq_weightLoss_isValidNegative() {
        assertEquals(-0.2, GrowthMetrics.averageDailyGainKg(50.0, 46.0, 20).requireValue(), 1e-9)
    }

    @Test
    fun interpolation_exactDate_returnsMeasured() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 30.0),
        )
        val result = GrowthMetrics.interpolateWeightKg(points, LocalDate.of(2026, 1, 1))
        assertTrue(result is ZootechResult.Measured)
        assertEquals(20.0, result.requireValue(), 1e-9)
    }

    @Test
    fun interpolation_midpoint_isEstimated() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 21), 30.0),
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0), // non trié volontairement
        )
        val result = GrowthMetrics.interpolateWeightKg(points, LocalDate.of(2026, 1, 11))
        assertTrue(result is ZootechResult.Estimated)
        assertEquals(25.0, result.requireValue(), 1e-9)
    }

    @Test
    fun interpolation_outOfRange_insufficient() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 30.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            GrowthMetrics.interpolateWeightKg(points, LocalDate.of(2026, 2, 1)),
        )
    }

    @Test
    fun interpolation_singlePoint_nonExact_insufficient() {
        val points = listOf(WeightPoint(LocalDate.of(2026, 1, 1), 20.0))
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            GrowthMetrics.interpolateWeightKg(points, LocalDate.of(2026, 1, 10)),
        )
    }

    @Test
    fun forecast_nominal() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 30.0),
        )
        // GMQ 0,5 kg/j ; reste 15 kg → 30 jours après le 21/01 → 20/02/2026.
        val result = GrowthMetrics.forecastCommercialWeightDate(points, 45.0)
        assertTrue(result is ZootechResult.Estimated)
        assertEquals(LocalDate.of(2026, 2, 20), result.requireValue())
    }

    @Test
    fun forecast_alreadyReached() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 46.0),
        )
        assertEquals(LocalDate.of(2026, 1, 21), GrowthMetrics.forecastCommercialWeightDate(points, 45.0).requireValue())
    }

    @Test
    fun forecast_noGain_insufficient() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 30.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 30.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            GrowthMetrics.forecastCommercialWeightDate(points, 45.0),
        )
    }

    @Test
    fun forecast_horizonExceeded_insufficient() {
        val points = listOf(
            WeightPoint(LocalDate.of(2026, 1, 1), 20.0),
            WeightPoint(LocalDate.of(2026, 1, 21), 21.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            GrowthMetrics.forecastCommercialWeightDate(points, 45.0, maxHorizonDays = 100),
        )
    }

    @Test
    fun feedConversionRatio_nominal() {
        val result = GrowthMetrics.feedConversionRatio(60.0, 20.0)
        assertEquals(3.0, result.requireValue(), 1e-9)
        assertEquals(Units.KG_DM_PER_KG_GAIN, (result as ZootechResult.Calculated).unit)
    }

    @Test
    fun feedConversionRatio_zeroGain() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), GrowthMetrics.feedConversionRatio(60.0, 0.0))
    }

    @Test
    fun feedConversionRatio_negativeGain_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), GrowthMetrics.feedConversionRatio(60.0, -5.0))
    }

    @Test
    fun weaningAge_nominal_andReversed() {
        val birth = LocalDate.of(2026, 1, 1)
        val weaning = LocalDate.of(2026, 4, 1)
        assertEquals(90, GrowthMetrics.weaningAgeDays(birth, weaning).requireValue())
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL),
            GrowthMetrics.weaningAgeDays(weaning, birth),
        )
    }
}