package com.ovigest.core.zootech

import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LOT N2 — autonomie de stock + capacité d'ingestion (ajouts purs du moteur).
 * Les comportements existants de NutritionRequirementsTest restent inchangés.
 */
class NutritionBatchTest {

    private fun <T> ZootechResult<T>.requireValue(): T = when (this) {
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    private fun maintenanceRequirements() = NutritionRequirements.estimate(
        RequirementsInput(weightKg = 50.0, sex = Sex.FEMALE, physiologicalStatus = PhysiologicalStatus.OPEN),
    ).requireValue()

    // ---- Autonomie de stock ----

    @Test
    fun autonomy_nominal() {
        val result = NutritionRequirements.stockAutonomyDays(quantityKg = 100.0, dailyConsumptionKg = 5.0)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(20.0, result.requireValue(), 1e-9)
        assertEquals(Units.DAYS, (result as ZootechResult.Calculated<*>).unit)
    }

    @Test
    fun autonomy_emptyStock_isZeroDays() {
        assertEquals(0.0, NutritionRequirements.stockAutonomyDays(0.0, 3.0).requireValue(), 1e-9)
    }

    @Test
    fun autonomy_noConsumption_isUndefined() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR),
            NutritionRequirements.stockAutonomyDays(100.0, 0.0),
        )
    }

    @Test
    fun autonomy_invalidInputs_areUndefined() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.stockAutonomyDays(-1.0, 5.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.stockAutonomyDays(100.0, -5.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.stockAutonomyDays(Double.POSITIVE_INFINITY, 5.0),
        )
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.stockAutonomyDays(100.0, Double.NaN),
        )
    }

    // ---- Capacité d'ingestion ----

    private fun ingredient(asFedKg: Double, dmPct: Double) = RationIngredientInput(
        name = "Foin", quantityAsFedKg = asFedKg, dryMatterPct = dmPct,
        energyMeMjPerKgDm = 8.0, crudeProteinPctDm = 8.0,
        calciumPctDm = 0.5, phosphorusPctDm = 0.2, pricePerKgAsFed = null,
    )

    @Test
    fun ration_withinIntakeCapacity_notFlagged() {
        // CMS estimé entretien 50 kg = 1,25 kg MS. Ration = 1,0 kg MS -> ingestible.
        val eval = NutritionRequirements.evaluateRation(
            listOf(ingredient(asFedKg = 1.0 / 0.88, dmPct = 88.0)),
            maintenanceRequirements(),
        ).requireValue()
        assertFalse(eval.flags.contains(RationFlag.DM_INTAKE_EXCEEDED))
    }

    @Test
    fun ration_aboveIntakeCapacity_flagged() {
        // 2,0 kg MS > 1,25 x 1,10 = 1,375 -> ration physiquement non ingestible.
        val eval = NutritionRequirements.evaluateRation(
            listOf(ingredient(asFedKg = 2.0 / 0.88, dmPct = 88.0)),
            maintenanceRequirements(),
        ).requireValue()
        assertTrue(eval.flags.contains(RationFlag.DM_INTAKE_EXCEEDED))
    }

    @Test
    fun ration_toleranceBand_notFlagged() {
        // 1,30 kg MS <= 1,375 (tolérance +10 %) -> pas de drapeau.
        val eval = NutritionRequirements.evaluateRation(
            listOf(ingredient(asFedKg = 1.30 / 0.88, dmPct = 88.0)),
            maintenanceRequirements(),
        ).requireValue()
        assertFalse(eval.flags.contains(RationFlag.DM_INTAKE_EXCEEDED))
    }
}