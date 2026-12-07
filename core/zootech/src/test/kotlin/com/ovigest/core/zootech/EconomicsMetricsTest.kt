package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests JVM des indicateurs économiques (LOT 1). Exécution : ./gradlew :core:zootech:test */
class EconomicsMetricsTest {
    private fun ZootechResult<Double>.requireValue(): Double = when (this) {
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    @Test fun margin_nominal() {
        val result = EconomicsMetrics.margin(1200.0, 800.0)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(400.0, result.requireValue(), 1e-9)
    }

    @Test fun margin_loss_isValidNegative() {
        assertEquals(-200.0, EconomicsMetrics.margin(800.0, 1000.0).requireValue(), 1e-9)
    }

    @Test fun margin_negativeInput_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), EconomicsMetrics.margin(-1.0, 100.0))
    }

    @Test fun marginPercent_nominal() {
        assertEquals(33.3333333, EconomicsMetrics.marginPercent(1200.0, 800.0).requireValue(), 1e-6)
    }

    @Test fun marginPercent_zeroRevenue() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), EconomicsMetrics.marginPercent(0.0, 500.0))
    }

    @Test fun feedCostPerKgGain_nominal() {
        val result = EconomicsMetrics.feedCostPerKgGain(300.0, 20.0)
        assertEquals(15.0, result.requireValue(), 1e-9)
        assertEquals(Units.AMOUNT_PER_KG, (result as ZootechResult.Calculated).unit)
    }

    @Test fun feedCostPerKgGain_zeroGain() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), EconomicsMetrics.feedCostPerKgGain(300.0, 0.0))
    }

    @Test fun feedCostPerKgGain_negativeGain_invalid() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), EconomicsMetrics.feedCostPerKgGain(300.0, -2.0))
    }

    @Test fun feedCostShare_nominal_andZeroTotal() {
        assertEquals(60.0, EconomicsMetrics.feedCostSharePercent(600.0, 1000.0).requireValue(), 1e-9)
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), EconomicsMetrics.feedCostSharePercent(0.0, 0.0))
    }

    @Test fun breakEven_nominal_andZeroProduction() {
        assertEquals(25.0, EconomicsMetrics.breakEvenPricePerKg(1000.0, 40.0).requireValue(), 1e-9)
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), EconomicsMetrics.breakEvenPricePerKg(1000.0, 0.0))
    }

    @Test fun revenuePerHead_nominal_andZeroHeads() {
        assertEquals(12.0, EconomicsMetrics.revenuePerHead(1200.0, 100).requireValue(), 1e-9)
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), EconomicsMetrics.revenuePerHead(1200.0, 0))
    }
}