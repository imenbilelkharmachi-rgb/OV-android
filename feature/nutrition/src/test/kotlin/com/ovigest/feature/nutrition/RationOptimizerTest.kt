package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.NutrientRequirements
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.RationFlag
import com.ovigest.core.zootech.RequirementsInput
import com.ovigest.core.zootech.UndefinedReason
import com.ovigest.core.zootech.valueOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * LOT N3 — tests JVM purs de la formulation au moindre coût (pattern NutritionPlanningTest) :
 * solveur simplexe (optimum connu, infaisable, dégénérescence, normalisation), puis
 * formulation complète (scénarios réels ovins, garde-fous, honnêteté des résultats).
 */
class RationOptimizerTest {

    private val now: Instant = Instant.parse("2026-12-01T10:00:00Z")

    private fun feed(
        id: String,
        category: FeedCategory,
        dm: Double,
        me: Double,
        cp: Double,
        ca: Double?,
        p: Double?,
        price: Double?,
        deleted: Boolean = false,
    ) = Feedstuff(
        id = id, name = "Aliment $id", category = category,
        dryMatterPct = dm, energyMeMjPerKgDm = me, crudeProteinPctDm = cp,
        fiberNdfPctDm = null, calciumPctDm = ca, phosphorusPctDm = p,
        pricePerKgAsFed = price, isPreloaded = false, notes = null,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private val hay = feed("hay", FeedCategory.FORAGE, 89.0, 7.5, 8.0, 0.4, 0.2, 0.25)
    private val barley = feed("barley", FeedCategory.ENERGY, 89.0, 12.5, 11.0, 0.05, 0.35, 0.55)
    private val soy = feed("soy", FeedCategory.PROTEIN, 89.0, 13.0, 48.0, 0.3, 0.65, 1.10)
    private val lime = feed("lime", FeedCategory.MINERAL, 100.0, 0.0, 0.0, 38.0, 0.0, 0.40)

    private fun requirements(weight: Double, status: PhysiologicalStatus, gain: Double? = null): NutrientRequirements =
        NutritionRequirements.estimate(
            RequirementsInput(weightKg = weight, sex = Sex.FEMALE, physiologicalStatus = status, targetDailyGainKg = gain),
        ).valueOrNull()!!

    // ==================== Solveur simplexe ====================

    @Test
    fun solver_boundedMaximum_knownOptimum() {
        // max 3x + 2y sous x+y ≤ 4, x ≤ 2, y ≤ 3 → optimum (2, 2), objectif −10.
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(-3.0, -2.0),
            listOf(
                LpConstraint(doubleArrayOf(1.0, 1.0), LpRelation.LE, 4.0),
                LpConstraint(doubleArrayOf(1.0, 0.0), LpRelation.LE, 2.0),
                LpConstraint(doubleArrayOf(0.0, 1.0), LpRelation.LE, 3.0),
            ),
        )
        val optimal = solution as LinearProgramSolver.Solution.Optimal
        assertEquals(2.0, optimal.values[0], 1e-6)
        assertEquals(2.0, optimal.values[1], 1e-6)
        assertEquals(-10.0, optimal.objective, 1e-6)
    }

    @Test
    fun solver_greaterEqualConstraints_phase1() {
        // min 2x + 3y sous x+y ≥ 10, x ≥ 4 → (10, 0), objectif 20.
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(2.0, 3.0),
            listOf(
                LpConstraint(doubleArrayOf(1.0, 1.0), LpRelation.GE, 10.0),
                LpConstraint(doubleArrayOf(1.0, 0.0), LpRelation.GE, 4.0),
            ),
        )
        val optimal = solution as LinearProgramSolver.Solution.Optimal
        assertEquals(10.0, optimal.values[0], 1e-6)
        assertEquals(0.0, optimal.values[1], 1e-6)
        assertEquals(20.0, optimal.objective, 1e-6)
    }

    @Test
    fun solver_infeasibleDetected() {
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(1.0, 1.0),
            listOf(
                LpConstraint(doubleArrayOf(1.0, 0.0), LpRelation.GE, 5.0),
                LpConstraint(doubleArrayOf(1.0, 0.0), LpRelation.LE, 3.0),
            ),
        )
        assertTrue(solution is LinearProgramSolver.Solution.Infeasible)
    }

    @Test
    fun solver_degenerateProblem_terminates() {
        // Problème dégénéré (contraintes redondantes saturées) : Bland garantit la terminaison.
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(1.0, 1.0),
            listOf(
                LpConstraint(doubleArrayOf(1.0, 1.0), LpRelation.GE, 5.0),
                LpConstraint(doubleArrayOf(1.0, 0.0), LpRelation.LE, 5.0),
                LpConstraint(doubleArrayOf(0.0, 1.0), LpRelation.LE, 5.0),
                LpConstraint(doubleArrayOf(1.0, 1.0), LpRelation.LE, 5.0),
            ),
        )
        val optimal = solution as LinearProgramSolver.Solution.Optimal
        assertEquals(5.0, optimal.objective, 1e-6)
    }

    @Test
    fun solver_negativeRhs_normalized() {
        // −x ≤ −4 équivaut à x ≥ 4 ; min x → 4.
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(1.0),
            listOf(LpConstraint(doubleArrayOf(-1.0), LpRelation.LE, -4.0)),
        )
        val optimal = solution as LinearProgramSolver.Solution.Optimal
        assertEquals(4.0, optimal.values[0], 1e-6)
    }

    @Test
    fun solver_redundantZeroRow_ignored() {
        val solution = LinearProgramSolver.minimize(
            doubleArrayOf(1.0),
            listOf(
                LpConstraint(doubleArrayOf(0.0), LpRelation.GE, 0.0),
                LpConstraint(doubleArrayOf(1.0), LpRelation.GE, 1.0),
            ),
        )
        val optimal = solution as LinearProgramSolver.Solution.Optimal
        assertEquals(1.0, optimal.values[0], 1e-6)
    }

    @Test
    fun solver_emptyVariables_andInvalidInputs() {
        assertTrue(
            LinearProgramSolver.minimize(DoubleArray(0), listOf(LpConstraint(DoubleArray(0), LpRelation.LE, 5.0)))
                is LinearProgramSolver.Solution.Optimal
        )
        assertTrue(
            LinearProgramSolver.minimize(DoubleArray(0), listOf(LpConstraint(DoubleArray(0), LpRelation.GE, 5.0)))
                is LinearProgramSolver.Solution.Infeasible
        )
        assertTrue(
            LinearProgramSolver.minimize(doubleArrayOf(Double.NaN), emptyList())
                is LinearProgramSolver.Solution.Failed
        )
    }

    // ==================== Formulation de ration ====================

    @Test
    fun formulation_maintenanceEwe_allHayCheapest() {
        // Brebis 50 kg entretien : le foin couvre tout au moindre coût, MS = CMS (1,25 kg).
        val result = RationOptimizer.formulate(listOf(hay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN))
        val proposal = (result as OptimizerResult.Success).proposal
        assertEquals(1, proposal.ingredients.size)
        assertEquals("hay", proposal.ingredients.single().feedstuffId)
        assertEquals(1.25 / 0.89, proposal.ingredients.single().quantityAsFedKg, 0.001)
        assertEquals(0.25 * (1.25 / 0.89), proposal.costPerDay, 0.001)
        assertTrue(proposal.mineralsGuaranteed)
        assertEquals(100.0, proposal.forageShareActualPercent!!, 1e-6)
        assertEquals(0, proposal.excludedUnpricedCount)
        // Évaluation recalculée depuis les quantités arrondies : besoins couverts.
        assertTrue(proposal.evaluation.totals.energyMeMj >= proposal.requirements.energyMeMjPerDay - 1e-6)
        assertTrue(proposal.evaluation.totals.crudeProteinG >= proposal.requirements.crudeProteinGPerDay - 1e-6)
        assertTrue(proposal.evaluation.totals.dryMatterKg <= proposal.requirements.dryMatterIntakeKg + 0.03)
    }

    @Test
    fun formulation_fatteningLamb_forageConstraintInfeasible_hint() {
        // Agneau 30 kg GMQ 250 g : densité énergétique requise > mélange 30 % fourrage →
        // infaisable AVEC fourrage, faisable SANS → diagnostic REDUCE_FORAGE_MIN.
        val req = requirements(30.0, PhysiologicalStatus.FATTENING, gain = 0.25)
        val result = RationOptimizer.formulate(listOf(hay, barley, soy, lime), req)
        val infeasible = result as OptimizerResult.Infeasible
        assertEquals(RelaxationHint.REDUCE_FORAGE_MIN, infeasible.hint)
    }

    @Test
    fun formulation_fatteningLamb_forageDisabled_succeeds() {
        val req = requirements(30.0, PhysiologicalStatus.FATTENING, gain = 0.25)
        val result = RationOptimizer.formulate(listOf(hay, barley, soy, lime), req, forageMinPercent = null)
        val proposal = (result as OptimizerResult.Success).proposal
        assertTrue(proposal.forageShareActualPercent!! < 30.0)
        assertTrue(proposal.evaluation.totals.energyMeMj >= req.energyMeMjPerDay - 1e-6)
        assertTrue(proposal.evaluation.totals.calciumG >= req.calciumGPerDay - 1e-6)
    }

    @Test
    fun formulation_capTooStrict_hintRaiseCaps() {
        // Foin limité à 0,5 kg : Ca:P minimal incompatible avec le reste → infaisable,
        // faisable sans le plafond → diagnostic RAISE_CAPS.
        val result = RationOptimizer.formulate(
            listOf(hay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN),
            capsKgPerDay = mapOf("hay" to 0.5),
        )
        assertEquals(RelaxationHint.RAISE_CAPS, (result as OptimizerResult.Infeasible).hint)
    }

    @Test
    fun formulation_capRespected_whenFeasible() {
        val result = RationOptimizer.formulate(
            listOf(hay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN),
            capsKgPerDay = mapOf("hay" to 1.0),
        )
        val proposal = (result as OptimizerResult.Success).proposal
        val hayQty = proposal.ingredients.firstOrNull { it.feedstuffId == "hay" }?.quantityAsFedKg ?: 0.0
        assertTrue(hayQty <= 1.0 + 1e-9)
        assertTrue(proposal.evaluation.totals.energyMeMj >= proposal.requirements.energyMeMjPerDay - 1e-6)
    }

    @Test
    fun formulation_zeroCap_excludesFeed() {
        val result = RationOptimizer.formulate(
            listOf(hay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN),
            capsKgPerDay = mapOf("hay" to 0.0),
        )
        // Sans foin : minéraux incompatibles → infaisable, aucun aliment restant ne convient.
        assertTrue(result is OptimizerResult.Infeasible)
    }

    @Test
    fun formulation_unpricedFeed_excludedAndCounted() {
        val unpricedSoy = soy.copy(pricePerKgAsFed = null)
        val result = RationOptimizer.formulate(listOf(hay, barley, unpricedSoy), requirements(50.0, PhysiologicalStatus.OPEN))
        val proposal = (result as OptimizerResult.Success).proposal
        assertEquals(1, proposal.excludedUnpricedCount)
        assertTrue(proposal.ingredients.none { it.feedstuffId == "soy" })
    }

    @Test
    fun formulation_allUnpriced_undefined() {
        val result = RationOptimizer.formulate(
            listOf(hay.copy(pricePerKgAsFed = null), barley.copy(pricePerKgAsFed = null)),
            requirements(50.0, PhysiologicalStatus.OPEN),
        )
        assertEquals(UndefinedReason.INSUFFICIENT_DATA, (result as OptimizerResult.Undefined).reason)
    }

    @Test
    fun formulation_mineralDataMissing_notGuaranteed() {
        // Le foin (aliment retenu) manque Ca : contraintes minérales désactivées et signalées.
        val noCaHay = hay.copy(calciumPctDm = null)
        val result = RationOptimizer.formulate(listOf(noCaHay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN))
        val proposal = (result as OptimizerResult.Success).proposal
        assertTrue(!proposal.mineralsGuaranteed)
        assertTrue(RationFlag.MINERAL_DATA_MISSING in proposal.evaluation.flags)
    }

    @Test
    fun formulation_deletedAndExcludedFeeds_ignored() {
        val deletedHay = hay.copy(deletedAt = now)
        val result = RationOptimizer.formulate(listOf(deletedHay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN))
        // Sans foin (seule source Ca:P équilibré) : infaisable → conseil d'ajouter des aliments.
        assertEquals(RelaxationHint.ADD_FEEDS, (result as OptimizerResult.Infeasible).hint)
        val excluded = RationOptimizer.formulate(
            listOf(hay, barley, soy), requirements(50.0, PhysiologicalStatus.OPEN),
            excludedFeedIds = setOf("hay"),
        )
        assertTrue(excluded is OptimizerResult.Infeasible)
    }

    @Test
    fun formulation_invalidRequirements_undefined() {
        val invalid = NutrientRequirements(0.0, 10.0, 100.0, 5.0, 3.0)
        val result = RationOptimizer.formulate(listOf(hay), invalid)
        assertEquals(UndefinedReason.INVALID_INPUT, (result as OptimizerResult.Undefined).reason)
    }

    @Test
    fun formulation_deterministic() {
        val feeds = listOf(soy, hay, barley, lime)
        val req = requirements(45.0, PhysiologicalStatus.PREGNANT)
        val a = RationOptimizer.formulate(feeds, req)
        val b = RationOptimizer.formulate(feeds, req)
        val pa = (a as OptimizerResult.Success).proposal
        val pb = (b as OptimizerResult.Success).proposal
        assertEquals(pa.ingredients, pb.ingredients)
        assertEquals(pa.costPerDay, pb.costPerDay, 0.0)
    }

    @Test
    fun formulation_rounding_keepsNutrientCoverage() {
        // Grossesse multiple 60 kg : vérifie que l'arrondi au gramme supérieur ne dégrade
        // pas la couverture énergie/protéines (contraintes ≥ préservées).
        val req = NutritionRequirements.estimate(
            RequirementsInput(
                weightKg = 60.0, sex = Sex.FEMALE, physiologicalStatus = PhysiologicalStatus.PREGNANT,
                lateGestation = true, litterSize = 2,
            ),
        ).valueOrNull()!!
        val result = RationOptimizer.formulate(listOf(hay, barley, soy, lime), req)
        val proposal = (result as OptimizerResult.Success).proposal
        assertTrue(proposal.evaluation.totals.energyMeMj >= req.energyMeMjPerDay - 1e-6)
        assertTrue(proposal.evaluation.totals.crudeProteinG >= req.crudeProteinGPerDay - 1e-6)
        proposal.ingredients.forEach { assertTrue(it.quantityAsFedKg >= 0.001) }
        assertNotNull(proposal.evaluation.caPRatio)
    }
}