package com.ovigest.core.zootech

import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class NutritionRequirementsTest {

    private fun <T> ZootechResult<T>.requireValue(): T = when (this) {
        is ZootechResult.Calculated -> value
        is ZootechResult.Estimated -> value
        is ZootechResult.Measured -> value
        is ZootechResult.Undefined -> error("Undefined($reason)")
    }

    private fun maintenanceEwe() = RequirementsInput(
        weightKg = 50.0, sex = Sex.FEMALE, physiologicalStatus = PhysiologicalStatus.OPEN,
    )

    @Test
    fun maintenance_energy_matchesModel() {
        val result = NutritionRequirements.estimate(maintenanceEwe())
        assertTrue(result is ZootechResult.Estimated)
        val req = result.requireValue()
        val expectedMe = 0.45 * 50.0.pow(0.75)
        assertEquals(expectedMe, req.energyMeMjPerDay, 1e-6)
        assertEquals(1.25, req.dryMatterIntakeKg, 1e-9) // 2,5 % de 50 kg
        assertEquals(req.calciumGPerDay / 1.5, req.phosphorusGPerDay, 1e-9)
    }

    @Test
    fun lactation_needsMoreThanMaintenance() {
        val maintenance = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val lactating = NutritionRequirements.estimate(
            maintenanceEwe().copy(physiologicalStatus = PhysiologicalStatus.LACTATING, litterSize = 2),
        ).requireValue()
        assertTrue(lactating.energyMeMjPerDay > maintenance.energyMeMjPerDay)
        assertTrue(lactating.dryMatterIntakeKg > maintenance.dryMatterIntakeKg)
        assertTrue(lactating.crudeProteinGPerDay > maintenance.crudeProteinGPerDay)
    }

    @Test
    fun lateGestation_twinsHigherThanSingle() {
        val single = NutritionRequirements.estimate(
            maintenanceEwe().copy(physiologicalStatus = PhysiologicalStatus.PREGNANT, lateGestation = true, litterSize = 1),
        ).requireValue()
        val twins = NutritionRequirements.estimate(
            maintenanceEwe().copy(physiologicalStatus = PhysiologicalStatus.PREGNANT, lateGestation = true, litterSize = 2),
        ).requireValue()
        assertTrue(twins.energyMeMjPerDay > single.energyMeMjPerDay)
    }

    @Test
    fun flushing_increasesEnergy() {
        val base = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val flushed = NutritionRequirements.estimate(maintenanceEwe().copy(flushing = true)).requireValue()
        assertEquals(base.energyMeMjPerDay * 1.15, flushed.energyMeMjPerDay, 1e-9)
    }

    @Test
    fun invalidWeight_isUndefined() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.estimate(maintenanceEwe().copy(weightKg = 0.0)),
        )
    }

    @Test
    fun ration_totals_computed() {
        val ingredient = RationIngredientInput(
            name = "Orge", quantityAsFedKg = 1.0, dryMatterPct = 89.0,
            energyMeMjPerKgDm = 13.0, crudeProteinPctDm = 11.0,
            calciumPctDm = 0.05, phosphorusPctDm = 0.35, pricePerKgAsFed = 0.6,
        )
        val req = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val eval = NutritionRequirements.evaluateRation(listOf(ingredient), req).requireValue()
        assertEquals(0.89, eval.totals.dryMatterKg, 1e-9)
        assertEquals(0.89 * 13.0, eval.totals.energyMeMj, 1e-9)
        assertEquals(0.89 * 0.11 * 1000, eval.totals.crudeProteinG, 1e-9)
        assertEquals(0.6, eval.totals.costPerDay!!, 1e-9)
        // CORRECTIF C : besoin entretien 50 kg = 0,45 × 50^0,75 ≈ 8,4614 MJ.
        // Ration = 0,89 kg MS × 13 MJ = 11,57 MJ → couverture ≈ 136,75 % > 115 % → EXCÈS.
        // (L'assertion précédente attendait un déficit : erreur arithmétique du test.)
        assertTrue(eval.flags.contains(RationFlag.ENERGY_EXCESS))
        assertTrue(eval.energyCoveragePercent!! > 115.0)
    }

    @Test
    fun ration_caPLow_flagged() {
        val ingredient = RationIngredientInput(
            name = "Son", quantityAsFedKg = 1.0, dryMatterPct = 88.0,
            energyMeMjPerKgDm = 10.5, crudeProteinPctDm = 15.0,
            calciumPctDm = 0.10, phosphorusPctDm = 1.00, pricePerKgAsFed = null,
        )
        val req = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val eval = NutritionRequirements.evaluateRation(listOf(ingredient), req).requireValue()
        assertNotNull(eval.caPRatio)
        assertTrue(eval.caPRatio!! < 1.2)
        assertTrue(eval.flags.contains(RationFlag.CA_P_RATIO_LOW))
        assertNull(eval.totals.costPerDay) // prix manquant → pas de coût inventé
    }

    @Test
    fun ration_missingMinerals_flagged() {
        val ingredient = RationIngredientInput(
            name = "Paille", quantityAsFedKg = 0.5, dryMatterPct = 90.0,
            energyMeMjPerKgDm = 6.0, crudeProteinPctDm = 3.0,
            calciumPctDm = null, phosphorusPctDm = null, pricePerKgAsFed = 0.2,
        )
        val req = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val eval = NutritionRequirements.evaluateRation(listOf(ingredient), req).requireValue()
        assertTrue(eval.flags.contains(RationFlag.MINERAL_DATA_MISSING))
    }

    @Test
    fun ration_invalidInput() {
        val req = NutritionRequirements.estimate(maintenanceEwe()).requireValue()
        val bad = RationIngredientInput("X", -1.0, 89.0, 13.0, 11.0, 0.05, 0.35, 0.6)
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), NutritionRequirements.evaluateRation(listOf(bad), req))
    }

    @Test
    fun seasonalNeed_nominal() {
        assertEquals(1.25 * 100 * 90, NutritionRequirements.seasonalDryMatterNeedKg(1.25, 100, 90).requireValue(), 1e-9)
    }

    @Test
    fun seasonalNeed_negative_invalid() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INVALID_INPUT),
            NutritionRequirements.seasonalDryMatterNeedKg(1.25, 100, -1),
        )
    }
}