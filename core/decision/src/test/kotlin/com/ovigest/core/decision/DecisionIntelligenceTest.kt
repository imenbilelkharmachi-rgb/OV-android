package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Treatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DecisionIntelligenceTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val now: Instant = Instant.parse("2026-12-17T08:00:00Z")

    private fun ewe(id: String, status: PhysiologicalStatus = PhysiologicalStatus.PREGNANT) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, category = AnimalCategory.BREEDING_EWE,
        birthDate = today.minusYears(3), physiologicalStatus = status, lifeStatus = LifeStatus.ALIVE,
        createdAt = now, updatedAt = now,
    )

    private fun bcs(id: String, animalId: String, date: LocalDate, score: Double) = BodyConditionScore(
        id = id, animalId = animalId, scoreDate = date, score = score, createdAt = now, updatedAt = now,
    )

    private fun base(animals: List<Animal>) = DecisionInput(
        today = today, animals = animals, breeds = emptyList(), lots = emptyList(), pedigree = emptyList(),
        campaigns = emptyList(), matings = emptyList(), kindlings = emptyList(), lambs = emptyList(),
        pregnancyChecks = emptyList(), weighings = emptyList(), growthTargets = emptyList(),
        treatments = emptyList(), healthRecords = emptyList(), coprology = emptyList(),
        latestVaccinations = emptyList(), vaccinesDue = emptyList(), withdrawals = emptyList(),
        quarantines = emptyList(), stocks = emptyList(), lowStockIds = emptySet(), distributions = emptyList(),
        transactions = emptyList(), milkRecords = emptyList(), currency = "TND",
        country = FarmCountry.TUNISIA, milkEnabled = false,
    )

    @Test
    fun `NEC basse en fin de gestation declenche action immediate critique`() {
        val a = ewe("B1")
        val check = PregnancyCheck(id = "C1", animalId = "B1", checkDate = today.minusDays(100),
            result = PregnancyResult.DOUBLE, expectedKindlingDate = today.plusDays(20), createdAt = now, updatedAt = now)
        val input = base(listOf(a)).copy(
            pregnancyChecks = listOf(check),
            bcsScores = listOf(bcs("N1", "B1", today.minusDays(5), 2.0)),
        )
        val report = DecisionEngine.analyze(input)
        val rec = report.recommendations.first { it.kind == ActionKind.BCS_LOW_LATE_GESTATION }
        assertEquals(DecisionHorizon.IMMEDIATE, rec.horizon)
        assertEquals(DecisionPriority.CRITICAL, rec.priority)
        assertTrue("B1" in rec.animalIds)
    }

    @Test
    fun `delai d attente viande actif bloque toute proposition de reforme`() {
        val a = Animal(id = "W1", internalCode = "W1", sex = Sex.FEMALE, category = AnimalCategory.FATTENING,
            birthDate = today.minusDays(500), lifeStatus = LifeStatus.ALIVE, createdAt = now, updatedAt = now)
        // Deux signaux : croissance chronique + traitements récurrents, mais délai d'attente actif.
        val w = listOf(
            com.ovigest.core.domain.model.Weighing(id = "w1", animalId = "W1", weighingDate = today.minusDays(150), weightKg = 20.0, createdAt = now, updatedAt = now),
            com.ovigest.core.domain.model.Weighing(id = "w2", animalId = "W1", weighingDate = today.minusDays(75), weightKg = 21.0, createdAt = now, updatedAt = now),
            com.ovigest.core.domain.model.Weighing(id = "w3", animalId = "W1", weighingDate = today.minusDays(1), weightKg = 22.0, createdAt = now, updatedAt = now),
        )
        val treatments = (1..3).map { Treatment(id = "T$it", animalId = "W1", medicationName = "X", startDate = today.minusDays((30 * it).toLong()), createdAt = now, updatedAt = now) }
        val withdrawal = Treatment(id = "WD", animalId = "W1", medicationName = "X", startDate = today.minusDays(2),
            withdrawalMeatUntil = today.plusDays(15), createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(base(listOf(a)).copy(weighings = w, treatments = treatments, withdrawals = listOf(withdrawal)))
        assertTrue(report.evaluations.single().classification != AnimalClass.SELL_OR_CULL)
    }

    @Test
    fun `troupeau sans NEC produit une requete de donnees ciblee`() {
        val report = DecisionEngine.analyze(base(listOf(ewe("B2", PhysiologicalStatus.OPEN))))
        assertTrue(report.recommendations.any { it.kind == ActionKind.DATA_BCS })
        assertTrue("herd_gap_bcs" in report.herdGapKeys)
    }

    @Test
    fun `identifiants de recommandation uniques meme avec diagnostic partage`() {
        val a = ewe("B3", PhysiologicalStatus.OPEN)
        val r1 = com.ovigest.core.domain.model.HealthRecord(id = "H1", animalId = "B3", recordDate = today.minusDays(5),
            type = com.ovigest.core.domain.model.HealthRecordType.DIAGNOSIS, diagnosis = "boiterie", createdAt = now, updatedAt = now)
        val r2 = r1.copy(id = "H2", diagnosis = "parasitisme")
        val r3 = r1.copy(id = "H3", animalId = "B4", diagnosis = "boiterie")
        val r4 = r1.copy(id = "H4", animalId = "B4", diagnosis = "parasitisme")
        val b = ewe("B4", PhysiologicalStatus.OPEN)
        val report = DecisionEngine.analyze(base(listOf(a, b)).copy(healthRecords = listOf(r1, r2, r3, r4)))
        val ids = report.recommendations.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }
}