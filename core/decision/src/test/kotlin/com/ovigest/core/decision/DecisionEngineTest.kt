package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DecisionEngineTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val now: Instant = Instant.parse("2026-12-17T08:00:00Z")

    private fun animal(
        id: String, sex: Sex = Sex.FEMALE, category: AnimalCategory = AnimalCategory.BREEDING_EWE,
        birth: LocalDate? = today.minusYears(3), status: PhysiologicalStatus = PhysiologicalStatus.OPEN,
    ) = Animal(
        id = id, internalCode = id, sex = sex, category = category, birthDate = birth,
        physiologicalStatus = status, lifeStatus = LifeStatus.ALIVE, createdAt = now, updatedAt = now,
    )

    private fun weighing(id: String, date: LocalDate, kg: Double) = Weighing(
        id = "$id-${date}", animalId = id, weighingDate = date, weightKg = kg,
        kind = WeightKind.MEASURED, createdAt = now, updatedAt = now,
    )

    private fun treatment(id: String, animalId: String, date: LocalDate) = Treatment(
        id = id, animalId = animalId, medicationName = "X", startDate = date,
        createdAt = now, updatedAt = now,
    )

    private fun input(
        animals: List<Animal>,
        weighings: List<Weighing> = emptyList(),
        treatments: List<Treatment> = emptyList(),
        records: List<HealthRecord> = emptyList(),
        withdrawals: List<Treatment> = emptyList(),
    ) = DecisionInput(
        today = today, animals = animals, breeds = emptyList(), lots = emptyList(), pedigree = emptyList(),
        campaigns = emptyList(), matings = emptyList(), kindlings = emptyList(), lambs = emptyList(),
        pregnancyChecks = emptyList(), weighings = weighings, growthTargets = emptyList(),
        treatments = treatments, healthRecords = records, coprology = emptyList(),
        latestVaccinations = emptyList(), vaccinesDue = emptyList(), withdrawals = withdrawals,
        quarantines = emptyList(), stocks = emptyList(), lowStockIds = emptySet(), distributions = emptyList(),
        transactions = emptyList(), milkRecords = emptyList(), currency = "TND",
        country = FarmCountry.TUNISIA, milkEnabled = false,
    )

    @Test
    fun `animal sans donnees reste WATCH avec lacunes explicites`() {
        val report = DecisionEngine.analyze(input(listOf(animal("E1"))))
        val e = report.evaluations.single()
        assertEquals(AnimalClass.WATCH, e.classification)
        assertTrue(e.dataGapKeys.isNotEmpty())
        assertTrue(e.coverage < 0.60)
    }

    @Test
    fun `un seul signal negatif ne declenche jamais la reforme`() {
        // Croissance chronique faible UNIQUEMENT (3 pesées mesurées, GMQ ~0.02) + santé enregistrée.
        val a = animal("E2", category = AnimalCategory.FATTENING, birth = today.minusDays(400))
        val w = listOf(
            weighing("E2", today.minusDays(120), 20.0),
            weighing("E2", today.minusDays(60), 21.2),
            weighing("E2", today.minusDays(1), 22.4),
        )
        val rec = listOf(HealthRecord(id = "R1", animalId = "E2", recordDate = today.minusDays(10),
            type = HealthRecordType.OBSERVATION, createdAt = now, updatedAt = now))
        val report = DecisionEngine.analyze(input(listOf(a), w, records = rec))
        val e = report.evaluations.single()
        assertTrue(NegativeSignal.CHRONIC_LOW_GROWTH in e.negativeSignals)
        assertEquals(1, e.negativeSignals.size)
        assertTrue(e.classification != AnimalClass.SELL_OR_CULL)
    }

    @Test
    fun `deux signaux independants et couverture suffisante proposent la reforme`() {
        val a = animal("E3", category = AnimalCategory.FATTENING, birth = today.minusDays(500))
        val w = listOf(
            weighing("E3", today.minusDays(150), 20.0),
            weighing("E3", today.minusDays(75), 21.0),
            weighing("E3", today.minusDays(1), 22.0),
        )
        val treatments = (1..3).map { treatment("T$it", "E3", today.minusDays((30 * it).toLong())) }
        val report = DecisionEngine.analyze(input(listOf(a), w, treatments))
        val e = report.evaluations.single()
        assertTrue(e.negativeSignals.size >= 2)
        assertEquals(AnimalClass.SELL_OR_CULL, e.classification)
    }

    @Test
    fun `jeune animal jamais propose a la reforme`() {
        val a = animal("E4", category = AnimalCategory.EWE_LAMB, birth = today.minusDays(200))
        val w = listOf(
            weighing("E4", today.minusDays(90), 12.0),
            weighing("E4", today.minusDays(45), 12.5),
            weighing("E4", today.minusDays(1), 13.0),
        )
        val treatments = (1..3).map { treatment("T$it", "E4", today.minusDays((20 * it).toLong())) }
        val report = DecisionEngine.analyze(input(listOf(a), w, treatments))
        assertTrue(report.evaluations.single().classification != AnimalClass.SELL_OR_CULL)
    }

    @Test
    fun `brebis gestante jamais proposee a la reforme`() {
        val a = animal("E5", birth = today.minusYears(4), status = PhysiologicalStatus.PREGNANT)
        val w = listOf(
            weighing("E5", today.minusDays(150), 30.0),
            weighing("E5", today.minusDays(75), 30.5),
            weighing("E5", today.minusDays(1), 31.0),
        )
        val treatments = (1..3).map { treatment("T$it", "E5", today.minusDays((20 * it).toLong())) }
        val report = DecisionEngine.analyze(input(listOf(a), w, treatments))
        val e = report.evaluations.single()
        assertTrue(AnimalFlag.PREGNANT in e.flags)
        assertTrue(e.classification != AnimalClass.SELL_OR_CULL)
    }

    @Test
    fun `delai d attente actif produit une action immediate critique`() {
        val a = animal("E6")
        val w = treatment("W1", "E6", today.minusDays(2)).copy(withdrawalMeatUntil = today.plusDays(10))
        val report = DecisionEngine.analyze(input(listOf(a), withdrawals = listOf(w)))
        val rec = report.recommendations.first { it.kind == ActionKind.WITHDRAWAL_ACTIVE }
        assertEquals(DecisionHorizon.IMMEDIATE, rec.horizon)
        assertEquals(DecisionPriority.CRITICAL, rec.priority)
        assertEquals(today.plusDays(10), rec.dueDate)
    }

    @Test
    fun `troupeau vide ne plante pas et signale la lacune`() {
        val report = DecisionEngine.analyze(input(emptyList()))
        assertTrue(report.evaluations.isEmpty())
        assertTrue("herd_gap_empty" in report.herdGapKeys)
    }
}