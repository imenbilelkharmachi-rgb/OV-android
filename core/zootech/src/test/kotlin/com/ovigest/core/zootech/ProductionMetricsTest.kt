package com.ovigest.core.zootech

import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.WoolQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests JVM des synthèses laine/lait (LOT 1) et de la modulation du prix du lait (LOT FINAL).
 * Exécution : ./gradlew :core:zootech:test
 */
class ProductionMetricsTest {

    private fun shearing(kg: Double) = ShearingRecord(
        id = "s$kg", animalId = "a", shearingDate = LocalDate.of(2026, 6, 1),
        fleeceWeightKg = kg, quality = WoolQuality.MEDIUM, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    private fun milk(date: LocalDate, liters: Double) = MilkRecord(
        id = "m$date$liters", animalId = "a", recordDate = date, quantityLiters = liters,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    private fun ZootechResult<Double>.requireValue(): Double = when (this) {
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    // ==================== Synthèses (inchangées) ====================

    @Test fun wool_nominal() {
        val s = ProductionMetrics.summarizeWool(listOf(shearing(2.0), shearing(3.0)))!!
        assertEquals(5.0, s.totalKg, 1e-9)
        assertEquals(2.5, s.averageKg, 1e-9)
        assertEquals(2, s.count)
    }

    @Test fun wool_emptyOrNull() {
        assertNull(ProductionMetrics.summarizeWool(emptyList()))
        assertNull(ProductionMetrics.summarizeWool(listOf(shearing(0.0))))
    }

    @Test fun wool_invalidIgnored() {
        val s = ProductionMetrics.summarizeWool(listOf(shearing(-1.0), shearing(4.0)))!!
        assertEquals(1, s.count)
        assertEquals(4.0, s.totalKg, 1e-9)
    }

    @Test fun milk_nominal_sameDayAggregated() {
        val d = LocalDate.of(2026, 3, 1)
        val s = ProductionMetrics.summarizeMilk(listOf(milk(d, 1.5), milk(d, 0.5), milk(d.plusDays(1), 2.0)))!!
        assertEquals(4.0, s.totalLiters, 1e-9)
        assertEquals(2, s.recordedDays)
        assertEquals(2.0, s.averagePerRecordedDayLiters, 1e-9) // 4 L / 2 jours DISTINCTS
        assertEquals(4.0 / 3.0, s.averagePerRecordLiters, 1e-9)
    }

    @Test fun milk_emptyOrNull() {
        assertNull(ProductionMetrics.summarizeMilk(emptyList()))
        assertNull(ProductionMetrics.summarizeMilk(listOf(milk(LocalDate.of(2026, 3, 1), 0.0))))
    }

    // ==================== LOT FINAL : modulation TB/TP ====================

    @Test fun modulation_noComposition_returnsBasePrice() {
        val result = ProductionMetrics.modulatedMilkPricePerLiter(1.0)
        assertEquals(1.0, result.requireValue(), 1e-9)
        assertEquals(Units.AMOUNT_PER_LITER, (result as ZootechResult.Calculated).unit)
    }

    @Test fun modulation_measuredAboveReference_addsBonus() {
        // TB 8,0 (réf 7,0 → +1,0 point × 0,05) ; TP 6,0 (réf 5,5 → +0,5 × 0,04).
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            basePricePerLiter = 1.0, fatPct = 8.0, proteinPct = 6.0,
            fatBonusPerPoint = 0.05, proteinBonusPerPoint = 0.04,
        ).requireValue()
        assertEquals(1.07, price, 1e-9)
    }

    @Test fun modulation_belowReference_isAValidPenalty() {
        // TB 5,0 → −2,0 points × 0,05 = −0,10.
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            basePricePerLiter = 1.0, fatPct = 5.0, fatBonusPerPoint = 0.05,
        ).requireValue()
        assertEquals(0.90, price, 1e-9)
    }

    @Test fun modulation_unmeasuredRate_appliesNothing() {
        // Bonus saisi mais TB non mesuré : AUCUNE composition supposée.
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            basePricePerLiter = 1.0, fatPct = null, fatBonusPerPoint = 0.05,
        ).requireValue()
        assertEquals(1.0, price, 1e-9)
    }

    @Test fun modulation_measuredRateWithoutBonus_appliesNothing() {
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            basePricePerLiter = 1.0, fatPct = 9.0, fatBonusPerPoint = null,
        ).requireValue()
        assertEquals(1.0, price, 1e-9)
    }

    @Test fun modulation_referenceConstants_areSourced() {
        assertEquals(7.0, ProductionMetrics.REFERENCE_FAT_PCT, 1e-9)
        assertEquals(5.5, ProductionMetrics.REFERENCE_PROTEIN_PCT, 1e-9)
        // Pile sur les références → prix de base inchangé.
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            1.0, ProductionMetrics.REFERENCE_FAT_PCT, ProductionMetrics.REFERENCE_PROTEIN_PCT, 0.05, 0.04,
        ).requireValue()
        assertEquals(1.0, price, 1e-9)
    }

    @Test fun modulation_invalidInputs_areUndefined() {
        val invalid = ZootechResult.Undefined(UndefinedReason.INVALID_INPUT)
        assertEquals(invalid, ProductionMetrics.modulatedMilkPricePerLiter(0.0))
        assertEquals(invalid, ProductionMetrics.modulatedMilkPricePerLiter(-1.0))
        assertEquals(invalid, ProductionMetrics.modulatedMilkPricePerLiter(1.0, fatPct = 120.0, fatBonusPerPoint = 0.05))
        assertEquals(invalid, ProductionMetrics.modulatedMilkPricePerLiter(1.0, proteinPct = -1.0, proteinBonusPerPoint = 0.05))
        assertEquals(invalid, ProductionMetrics.modulatedMilkPricePerLiter(1.0, fatPct = 8.0, fatBonusPerPoint = -0.05))
    }

    @Test fun modulation_nonPositiveFinalPrice_isUndefined() {
        // Base 0,10 ; TB 0 → −7 points × 0,05 = −0,35 → prix négatif refusé.
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            ProductionMetrics.modulatedMilkPricePerLiter(0.10, fatPct = 0.0, fatBonusPerPoint = 0.05),
        )
    }

    @Test fun deliveryAmount_nominal_andUnit() {
        val result = ProductionMetrics.milkDeliveryAmount(100.0, 1.07)
        assertEquals(107.0, result.requireValue(), 1e-9)
        assertEquals(Units.AMOUNT, (result as ZootechResult.Calculated).unit)
    }

    @Test fun deliveryAmount_invalidInputs_areUndefined() {
        val invalid = ZootechResult.Undefined(UndefinedReason.INVALID_INPUT)
        assertEquals(invalid, ProductionMetrics.milkDeliveryAmount(0.0, 1.0))
        assertEquals(invalid, ProductionMetrics.milkDeliveryAmount(10.0, 0.0))
        assertEquals(invalid, ProductionMetrics.milkDeliveryAmount(-5.0, 1.0))
    }
}