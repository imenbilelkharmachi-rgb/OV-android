package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT GÉNÉTIQUE 2 — moteur de troupeau : synthèse, classement, plan de lutte, audit. */
class HerdGeneticsTest {

    private fun node(id: String, sire: String? = null, dam: String? = null) = PedigreeAnimal(id, sire, dam)

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        life: LifeStatus = LifeStatus.ALIVE,
        lot: String? = null,
        phys: PhysiologicalStatus = PhysiologicalStatus.OPEN,
        birth: LocalDate? = null,
        deleted: Boolean = false,
    ) = Animal(
        id = id,
        internalCode = id,
        sex = sex,
        lifeStatus = life,
        lotId = lot,
        physiologicalStatus = phys,
        birthDate = birth,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        deletedAt = if (deleted) Instant.EPOCH else null,
    )

    // ==================== Classement de béliers ====================

    @Test
    fun rankSires_sortedByExpectedInbreeding_withCorrectLevels() {
        val pedigree = mapOf(
            "S" to node("S"), "D1" to node("D1"), "D2" to node("D2"),
            "E" to node("E", "S", "D1"),
            "R_HALF" to node("R_HALF", "S", "D2"),
            "R_FREE" to node("R_FREE"),
        )
        val ranking = HerdGenetics.rankSires("E", listOf("S", "R_HALF", "R_FREE"), pedigree)
        assertEquals(listOf("R_FREE", "R_HALF", "S"), ranking.map { it.sireId })
        assertEquals(0.0, ranking[0].assessment.offspringInbreedingCoefficient!!, 1e-9)
        assertEquals(RiskLevel.LOW, ranking[0].assessment.level)
        assertEquals(0.125, ranking[1].assessment.offspringInbreedingCoefficient!!, 1e-9)
        assertEquals(RiskLevel.MODERATE, ranking[1].assessment.level)
        assertEquals(0.25, ranking[2].assessment.offspringInbreedingCoefficient!!, 1e-9)
        assertEquals(RiskLevel.HIGH, ranking[2].assessment.level)
    }

    /** NON-RÉGRESSION : chaque évaluation du classement est IDENTIQUE à assessMatingRisk. */
    @Test
    fun rankSires_assessmentsIdenticalToAssessMatingRisk() {
        val pedigree = mapOf(
            "S" to node("S"), "D1" to node("D1"), "D2" to node("D2"),
            "E" to node("E", "S", "D1"),
            "R_HALF" to node("R_HALF", "S", "D2"),
            "R_FREE" to node("R_FREE"),
        )
        val ranking = HerdGenetics.rankSires("E", listOf("S", "R_HALF", "R_FREE"), pedigree)
        ranking.forEach { entry ->
            assertEquals(GeneticsMetrics.assessMatingRisk(entry.sireId, "E", pedigree), entry.assessment)
        }
    }

    @Test
    fun rankSires_unknownDam_allUnknown_noCrash() {
        val pedigree = mapOf("R" to node("R"))
        val ranking = HerdGenetics.rankSires("MISSING", listOf("R"), pedigree)
        assertEquals(1, ranking.size)
        assertEquals(RiskLevel.UNKNOWN, ranking[0].assessment.level)
        assertNull(ranking[0].assessment.offspringInbreedingCoefficient)
    }

    @Test
    fun rankSires_cyclicPedigree_unknown_noCrash() {
        val pedigree = mapOf("A" to node("A", sire = "B"), "B" to node("B", sire = "A"), "C" to node("C"))
        val ranking = HerdGenetics.rankSires("A", listOf("B", "C"), pedigree)
        assertEquals(2, ranking.size)
        assertTrue(ranking.all { it.assessment.level == RiskLevel.UNKNOWN })
        assertTrue(ranking.all { it.assessment.offspringInbreedingCoefficient == null })
    }

    @Test
    fun rankSires_excludesDamItself_andDeduplicates() {
        val pedigree = mapOf("E" to node("E"), "R" to node("R"))
        val ranking = HerdGenetics.rankSires("E", listOf("E", "R", "R"), pedigree)
        assertEquals(listOf("R"), ranking.map { it.sireId })
    }

    // ==================== Plan de lutte ====================

    @Test
    fun matingPlan_unlimited_eachEweGetsBestRam() {
        val pedigree = mapOf(
            "S1" to node("S1"), "D1" to node("D1"),
            "S2" to node("S2"), "D2" to node("D2"),
            "E1" to node("E1", "S1", "D1"),
            "E2" to node("E2", "S2", "D2"),
            "R1" to node("R1", "S2", "D2"),
            "R2" to node("R2", "S1", "D1"),
        )
        val plan = HerdGenetics.matingPlan(listOf("E1", "E2"), listOf("R1", "R2"), pedigree)
        assertEquals(2, plan.entries.size)
        assertEquals("R1", plan.entries.first { it.eweId == "E1" }.sireId)
        assertEquals("R2", plan.entries.first { it.eweId == "E2" }.sireId)
        assertEquals(0.0, plan.averageOffspringInbreeding!!, 1e-9)
        assertTrue(plan.unassignedEweIds.isEmpty())
        assertEquals(0, plan.highCount)
    }

    @Test
    fun matingPlan_capacityOne_spreadsEwesAcrossRams() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "E1" to node("E1", "S", "D"),
            "E2" to node("E2", "S", "D"),
            "R_BEST" to node("R_BEST"),
            "R_SIB" to node("R_SIB", "S", "D"),
        )
        val plan = HerdGenetics.matingPlan(listOf("E1", "E2"), listOf("R_BEST", "R_SIB"), pedigree, capacityPerRam = 1)
        assertEquals(2, plan.entries.size)
        assertEquals("R_BEST", plan.entries.first { it.eweId == "E1" }.sireId)
        assertEquals("R_SIB", plan.entries.first { it.eweId == "E2" }.sireId)
        assertEquals(0.25, plan.entries.first { it.eweId == "E2" }.offspringInbreeding!!, 1e-9)
        assertEquals(1, plan.highCount)
        assertEquals(0.125, plan.averageOffspringInbreeding!!, 1e-9)
        assertEquals(mapOf("R_BEST" to 1, "R_SIB" to 1), plan.ramLoads.toMap())
        assertTrue(plan.unassignedEweIds.isEmpty())
    }

    @Test
    fun matingPlan_insufficientCapacity_unassignedReported() {
        val pedigree = mapOf("E1" to node("E1"), "E2" to node("E2"), "E3" to node("E3"), "R" to node("R"))
        val plan = HerdGenetics.matingPlan(listOf("E1", "E2", "E3"), listOf("R"), pedigree, capacityPerRam = 2)
        assertEquals(2, plan.entries.size)
        assertEquals(listOf("E3"), plan.unassignedEweIds)
        assertEquals(2, plan.ramLoads.toMap()["R"])
    }

    @Test
    fun matingPlan_noRams_allUnassigned() {
        val plan = HerdGenetics.matingPlan(listOf("E1", "E2"), emptyList(), emptyMap())
        assertTrue(plan.entries.isEmpty())
        assertEquals(listOf("E1", "E2"), plan.unassignedEweIds)
        assertNull(plan.averageOffspringInbreeding)
    }

    @Test
    fun matingPlan_unknownPedigree_assignedLastResort_unknownLevel() {
        val pedigree = mapOf("R" to node("R"))
        val plan = HerdGenetics.matingPlan(listOf("E_MISSING"), listOf("R"), pedigree)
        assertEquals(1, plan.entries.size)
        assertEquals(RiskLevel.UNKNOWN, plan.entries[0].level)
        assertNull(plan.entries[0].offspringInbreeding)
        assertEquals(1, plan.unknownCount)
        assertNull(plan.averageOffspringInbreeding)
    }

    // ==================== Synthèse du troupeau ====================

    @Test
    fun herdSummary_fullSibFamily_exactValues() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "A" to node("A", "S", "D"),
            "B" to node("B", "S", "D"),
            "X" to node("X", "A", "B"),
        )
        val alive = setOf("S", "D", "A", "B", "X")
        val summary = HerdGenetics.herdSummary(pedigree, alive)
        assertEquals(5, summary.aliveCount)
        assertEquals(0.25, summary.coefficients["X"]!!, 1e-9)
        assertEquals(0.05, summary.meanInbreeding!!, 1e-9)
        assertEquals(0.25, summary.maxInbreeding!!, 1e-9)
        assertEquals(1, summary.elevatedCount)
        assertEquals(1, summary.highCount)
        assertEquals(0.6, summary.knownSireShare!!, 1e-9)
        assertEquals(0.6, summary.knownDamShare!!, 1e-9)
        assertEquals(2, summary.founderCount)
        assertEquals(2.0, summary.effectiveFounders!!, 1e-9)
        assertEquals("X", summary.topInbred.first().animalId)
        assertEquals("S", summary.sireUsage.first().sireId)
        assertEquals(2, summary.sireUsage.first().offspringCount)
        assertEquals(2.0 / 3.0, summary.sireUsage.first().share, 1e-9)
        assertEquals(0.6, summary.completenessByGeneration[0], 1e-9)
        assertEquals(0.2, summary.completenessByGeneration[1], 1e-9)
        assertEquals(0.0, summary.completenessByGeneration[2], 1e-9)
        assertTrue(!summary.pedigreeCyclic)
    }

    @Test
    fun herdSummary_empty_noCrash() {
        val summary = HerdGenetics.herdSummary(emptyMap(), emptySet())
        assertEquals(0, summary.aliveCount)
        assertNull(summary.meanInbreeding)
        assertNull(summary.maxInbreeding)
        assertNull(summary.knownSireShare)
        assertNull(summary.effectiveFounders)
        assertEquals(0, summary.founderCount)
        assertTrue(summary.topInbred.isEmpty())
        assertTrue(summary.completenessByGeneration.isEmpty())
    }

    @Test
    fun herdSummary_cyclic_flagsAndKeepsStructuralStats() {
        val pedigree = mapOf("A" to node("A", sire = "B"), "B" to node("B", sire = "A"))
        val summary = HerdGenetics.herdSummary(pedigree, setOf("A", "B"))
        assertTrue(summary.pedigreeCyclic)
        assertTrue(summary.coefficients.isEmpty())
        assertNull(summary.meanInbreeding)
        assertNull(summary.effectiveFounders)
        assertEquals(1.0, summary.knownSireShare!!, 1e-9)
    }

    /** Base génétique étroite : un seul fondateur contributeur → fe = 1. */
    @Test
    fun herdSummary_singleFounder_effectiveOne() {
        val pedigree = mapOf(
            "F" to node("F"),
            "A" to node("A", "F", null),
            "B" to node("B", "F", null),
        )
        val summary = HerdGenetics.herdSummary(pedigree, setOf("A", "B"))
        assertEquals(1, summary.founderCount)
        assertEquals(1.0, summary.effectiveFounders!!, 1e-9)
    }

    // ==================== Complétude ====================

    @Test
    fun completeness_implexCountedInEverySlot() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "A" to node("A", "S", "D"),
            "B" to node("B", "S", "D"),
            "X" to node("X", "A", "B"),
        )
        val completeness = HerdGenetics.completenessByGeneration("X", pedigree, 3)
        assertEquals(listOf(1.0, 1.0, 0.0), completeness)
    }

    @Test
    fun completeness_partialPedigree() {
        val pedigree = mapOf("S" to node("S"), "Y" to node("Y", "S", null))
        assertEquals(listOf(0.5, 0.0, 0.0), HerdGenetics.completenessByGeneration("Y", pedigree, 3))
        assertTrue(HerdGenetics.completenessByGeneration("MISSING", pedigree, 3).isEmpty())
    }

    @Test
    fun completeness_cycleSafe() {
        val pedigree = mapOf("A" to node("A", sire = "B"), "B" to node("B", sire = "A"))
        val completeness = HerdGenetics.completenessByGeneration("A", pedigree, 3)
        assertEquals(listOf(0.5, 0.25, 0.0), completeness)
    }

    // ==================== Audit d'intégrité ====================

    @Test
    fun audit_detectsAllIssueKinds() {
        val pedigree = mapOf(
            "P" to node("P", sire = "P"),
            "C" to node("C", sire = "M"),
            "M" to node("M"),
            "K" to node("K", sire = "F"),
            "F" to node("F"),
            "U" to node("U", sire = "GHOST"),
            "A" to node("A", sire = "B"),
            "B" to node("B", sire = "A"),
        )
        val animals = listOf(
            animal("P", sex = Sex.MALE),
            animal("C"),
            animal("M", sex = Sex.FEMALE),
            animal("K", birth = LocalDate.of(2024, 1, 1)),
            animal("F", sex = Sex.MALE, birth = LocalDate.of(2024, 6, 1)),
            animal("U"),
            animal("A"), animal("B"),
        )
        val issues = HerdGenetics.audit(pedigree, animals)
        assertTrue(issues.any { it.kind == PedigreeIssueKind.SELF_PARENT && it.animalId == "P" })
        assertTrue(issues.any { it.kind == PedigreeIssueKind.SEX_MISMATCH && it.animalId == "C" && it.parentId == "M" })
        assertTrue(issues.any { it.kind == PedigreeIssueKind.PARENT_NOT_OLDER && it.animalId == "K" && it.parentId == "F" })
        assertTrue(issues.any { it.kind == PedigreeIssueKind.UNKNOWN_PARENT && it.animalId == "U" && it.parentId == "GHOST" })
        assertTrue(issues.any { it.kind == PedigreeIssueKind.CYCLE && it.animalId == "A" })
        assertTrue(issues.any { it.kind == PedigreeIssueKind.CYCLE && it.animalId == "B" })
    }

    @Test
    fun audit_cleanPedigree_noIssues() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "X" to node("X", "S", "D"),
        )
        val animals = listOf(
            animal("S", sex = Sex.MALE, birth = LocalDate.of(2020, 1, 1)),
            animal("D", sex = Sex.FEMALE, birth = LocalDate.of(2020, 1, 1)),
            animal("X", birth = LocalDate.of(2024, 1, 1)),
        )
        assertTrue(HerdGenetics.audit(pedigree, animals).isEmpty())
    }

    /** Sexe UNKNOWN toléré (comme la garde locale du repository) ; ancêtre supprimé sans métadonnées ignoré. */
    @Test
    fun audit_unknownSexAndDeletedAncestor_tolerated() {
        val pedigree = mapOf("OLD" to node("OLD"), "X" to node("X", "OLD", null))
        val animals = listOf(animal("X"), animal("OLD", sex = Sex.UNKNOWN, deleted = true))
        assertTrue(HerdGenetics.audit(pedigree, animals).isEmpty())
    }

    // ==================== Périmètre du plan ====================

    @Test
    fun eweScope_filtersAndSorts() {
        val animals = listOf(
            animal("E2", lot = "L1"),
            animal("E1", lot = "L1"),
            animal("PREG", lot = "L1", phys = PhysiologicalStatus.PREGNANT),
            animal("RAM", sex = Sex.MALE, lot = "L1"),
            animal("SOLD", life = LifeStatus.SOLD, lot = "L1"),
            animal("DEL", lot = "L1", deleted = true),
            animal("OTHER", lot = "L2"),
        )
        val scope = HerdGenetics.eweScope(animals, "L1", excludePregnant = true)
        assertEquals(listOf("E1", "E2"), scope.map { it.id })
        val withPregnant = HerdGenetics.eweScope(animals, "L1", excludePregnant = false)
        assertEquals(listOf("E1", "E2", "PREG"), withPregnant.map { it.id })
        val allLots = HerdGenetics.eweScope(animals, null, excludePregnant = true)
        assertEquals(listOf("E1", "E2", "OTHER"), allLots.map { it.id })
    }
}