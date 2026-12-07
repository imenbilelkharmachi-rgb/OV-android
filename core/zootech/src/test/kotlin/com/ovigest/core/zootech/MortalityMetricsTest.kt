package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Test

class MortalityMetricsTest {
    private fun ZootechResult<Double>.requireValue(): Double = when (this) {
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    @Test
    fun neonatal_nominal() {
        assertEquals(5.0, MortalityMetrics.neonatalMortalityPercent(5, 100).requireValue(), 1e-9)
    }

    @Test
    fun neonatal_zeroBornAlive() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), MortalityMetrics.neonatalMortalityPercent(0, 0))
    }

    @Test
    fun neonatal_deathsExceedBornAlive_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), MortalityMetrics.neonatalMortalityPercent(10, 5))
    }

    @Test
    fun overall_nominal() {
        assertEquals(2.0, MortalityMetrics.overallMortalityPercent(4, 200.0).requireValue(), 1e-9)
    }

    @Test
    fun overall_zeroPopulation() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), MortalityMetrics.overallMortalityPercent(0, 0.0))
    }

    @Test
    fun overall_negative_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), MortalityMetrics.overallMortalityPercent(-1, 100.0))
    }

    @Test
    fun averagePopulation_nominal() {
        assertEquals(150.0, MortalityMetrics.averagePopulation(100, 200).requireValue(), 1e-9)
        assertEquals(Units.HEADS, (MortalityMetrics.averagePopulation(100, 200) as ZootechResult.Calculated).unit)
    }
}