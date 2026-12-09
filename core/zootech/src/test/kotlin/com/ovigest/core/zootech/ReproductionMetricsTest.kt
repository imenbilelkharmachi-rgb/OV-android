package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReproductionMetricsTest {
    // CORRECTIF B2 (AUDIT 2026-12) — helper générique : lambingIntervalDays retourne
    // ZootechResult<Int> ; le helper spécial Double provoquait « receiver type mismatch »
    // et cassait :core:zootech:compileTestKotlin (donc ./gradlew test).
    private fun <T> ZootechResult<T>.requireValue(): T = when (this) {        
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    @Test
    fun fertility_nominal() {
        val result = ReproductionMetrics.fertilityPercent(80, 100)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(80.0, result.requireValue(), 1e-9)
    }

    @Test
    fun fertility_zeroExposed() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), ReproductionMetrics.fertilityPercent(0, 0))
    }

    @Test
    fun fertility_lambedGreaterThanExposed_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), ReproductionMetrics.fertilityPercent(110, 100))
    }

    @Test
    fun prolificacy_nominal() {
        assertEquals(1.5, ReproductionMetrics.prolificacy(150, 100).requireValue(), 1e-9)
        assertEquals(Units.LAMBS_PER_EWE, (ReproductionMetrics.prolificacy(150, 100) as ZootechResult.Calculated).unit)
    }

    @Test
    fun prolificacy_zeroLambed() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), ReproductionMetrics.prolificacy(0, 0))
    }

    @Test
    fun fecundity_nominal() {
        assertEquals(1.4, ReproductionMetrics.fecundity(140, 100).requireValue(), 1e-9)
    }

    @Test
    fun numericalProductivity_canExceed100() {
        assertEquals(150.0, ReproductionMetrics.numericalProductivityPercent(150, 100).requireValue(), 1e-9)
    }

    @Test
    fun numericalProductivity_zeroExposed() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), ReproductionMetrics.numericalProductivityPercent(10, 0))
    }

    @Test
    fun lambingInterval_nominal() {
        val a = LocalDate.of(2025, 3, 1)
        val b = LocalDate.of(2026, 3, 1)
        assertEquals(365, ReproductionMetrics.lambingIntervalDays(a, b).requireValue())
    }

    @Test
    fun lambingInterval_sameDay_invalid() {
        val d = LocalDate.of(2026, 1, 1)
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), ReproductionMetrics.lambingIntervalDays(d, d))
    }

    @Test
    fun lambingInterval_reversed_negative() {
        val a = LocalDate.of(2026, 1, 1)
        val b = LocalDate.of(2025, 1, 1)
        assertEquals(ZootechResult.Undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL), ReproductionMetrics.lambingIntervalDays(a, b))
    }

    @Test
    fun meanLambingInterval_nominal() {
        val dates = listOf(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2026, 1, 1),
        )
        assertEquals(365.5, ReproductionMetrics.meanLambingIntervalDays(dates).requireValue(), 1e-9)
    }

    @Test
    fun meanLambingInterval_insufficient() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            ReproductionMetrics.meanLambingIntervalDays(listOf(LocalDate.of(2026, 1, 1))),
        )
    }

    @Test
    fun expectedKindlingDate_nominal() {
        val result = ReproductionMetrics.expectedKindlingDate(LocalDate.of(2026, 1, 1), 150)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(LocalDate.of(2026, 5, 31), (result as ZootechResult.Calculated).value)
    }

    @Test
    fun expectedKindlingDate_invalidGestation() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            ReproductionMetrics.expectedKindlingDate(LocalDate.of(2026, 1, 1), 0),
        )
    }
}