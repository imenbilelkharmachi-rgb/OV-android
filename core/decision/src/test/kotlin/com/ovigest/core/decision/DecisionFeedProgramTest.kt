package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DecisionFeedProgramTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val now: Instant = Instant.parse("2026-12-17T08:00:00Z")

    private fun animal(id: String) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, category = AnimalCategory.FATTENING,
        birthDate = today.minusDays(300), physiologicalStatus = PhysiologicalStatus.FATTENING,
        lifeStatus = LifeStatus.ALIVE, createdAt = now, updatedAt = now,
    )

    private fun feed(id: String, cat: FeedCategory, me: Double, cp: Double, price: Double?) = Feedstuff(
        id = id, name = id, category = cat, dryMatterPct = 90.0, energyMeMjPerKgDm = me,
        crudeProteinPctDm = cp, calciumPctDm = 0.5, phosphorusPctDm = 0.3,
        pricePerKgAsFed = price, createdAt = now, updatedAt = now,
    )

    private fun stock(id: String, feedId: String, kg: Double) = FeedStock(
        id = id, feedstuffId = feedId, quantityKg = kg, createdAt = now, updatedAt = now,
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
    fun `ration calculee pour un groupe engraissement avec aliments prices`() {
        val a = animal("F1")
        val w = Weighing(id = "w1", animalId = "F1", weighingDate = today.minusDays(5), weightKg = 35.0,
            kind = WeightKind.MEASURED, createdAt = now, updatedAt = now)
        val input = base(listOf(a)).copy(
            weighings = listOf(w),
            feedstuffs = listOf(feed("foin", FeedCategory.FORAGE, 7.0, 8.0, 0.35), feed("orge", FeedCategory.ENERGY, 12.5, 11.0, 0.60)),
            stocks = listOf(stock("s1", "foin", 500.0), stock("s2", "orge", 300.0)),
        )
        val report = DecisionEngine.analyze(input)
        val g = report.groupRations.single()
        assertEquals(GroupStage.FATTENING, g.stage)
        assertTrue(g.ingredients.isNotEmpty())
        assertNotNull(g.requirements)
        assertNotNull(g.costPerHeadDay)
        assertTrue((g.energyCoveragePercent ?: 0.0) >= 95.0)
        assertTrue(g.forageSharePercent != null && g.forageSharePercent!! >= 30.0)
    }

    @Test
    fun `stock bas avec consommation tracee produit une commande et une autonomie`() {
        val a = animal("F2")
        val dists = (1..10).map { i ->
            FeedDistribution(id = "d$i", feedStockId = "s1", distributionDate = today.minusDays(i.toLong()),
                quantityKg = 4.0, createdAt = now, updatedAt = now)
        }
        val input = base(listOf(a)).copy(
            feedstuffs = listOf(feed("foin", FeedCategory.FORAGE, 7.0, 8.0, 0.35)),
            stocks = listOf(stock("s1", "foin", 8.0)),
            distributions = dists,
        )
        val report = DecisionEngine.analyze(input)
        val plan = report.feedPlan!!
        val s = plan.stocks.single()
        assertNotNull(s.observedDailyUseKg)
        assertNotNull(s.observedDaysLeft)
        assertTrue(s.observedDaysLeft!! <= 7.0)
        assertTrue(StockRiskKind.RUNOUT in s.risks)
        assertNotNull(s.orderQuantityKg)
        assertTrue(report.recommendations.any { it.kind == ActionKind.STOCK_ORDER })
        assertNotNull(report.kpis.feedAutonomyDays)
    }

    @Test
    fun `sans aliment ni poids jeune la ration reste honnête et signale les lacunes`() {
        val report = DecisionEngine.analyze(base(listOf(animal("F3"))))
        val g = report.groupRations.single()
        assertTrue(g.ingredients.isEmpty())
        assertTrue(g.dataGapKeys.isNotEmpty())
        assertEquals(EvidenceLevel.INSUFFICIENT, g.evidence)
    }

    @Test
    fun `recommandation deja couverte par un plan actif est marquee et retiree du programme`() {
        val a = animal("F4")
        val plan = TaskPlan(
            id = "p1", catalogKey = "growth_weigh", templateId = null, titleOverride = null,
            domain = TaskDomain.GROWTH, recurrence = TaskRecurrence.Monthly(10), startDate = today.minusDays(30),
            graceDays = 3, reminderEnabled = false, assigneeId = null, lotId = null, active = true,
            notes = null, createdAt = now, updatedAt = now, deletedAt = null,
        )
        val report = DecisionEngine.analyze(base(listOf(a)).copy(taskPlans = listOf(plan)))
        val rec = report.recommendations.first { it.kind == ActionKind.WEIGHING_STALE }
        assertTrue(rec.alreadyPlanned)
        assertTrue(report.program!!.today.none { it.recommendation?.kind == ActionKind.WEIGHING_STALE })
        assertTrue(report.routines.first { it.key == "growth_weigh" }.alreadyPlanned)
    }

    @Test
    fun `occurrence en retard et action immediate alimentent le programme`() {
        val a = animal("F5")
        val plan = TaskPlan(
            id = "p2", catalogKey = "flock_water", templateId = null, titleOverride = null,
            domain = TaskDomain.FLOCK, recurrence = TaskRecurrence.Daily, startDate = today.minusDays(10),
            graceDays = 0, reminderEnabled = false, assigneeId = null, lotId = null, active = true,
            notes = null, createdAt = now, updatedAt = now, deletedAt = null,
        )
        val occ = TaskOccurrence(
            id = "o1", planId = "p2", dueDate = today.minusDays(2), status = TaskStatus.PLANNED,
            startedAt = null, completedAt = null, doneStepIds = emptySet(), assigneeId = null,
            notes = null, costAmount = null, expenseId = null, createdAt = now, updatedAt = now, deletedAt = null,
        )
        val report = DecisionEngine.analyze(base(listOf(a)).copy(taskPlans = listOf(plan), taskOccurrences = listOf(occ)))
        assertTrue(report.program!!.overdue.any { it.id == "occ:o1" && it.overdue })
        assertTrue(report.program!!.today.any { it.recommendation?.kind == ActionKind.WEIGHING_STALE })
    }

    @Test
    fun `materiel renseigne pour chaque recommandation et ids uniques`() {
        val report = DecisionEngine.analyze(base(listOf(animal("F6"))))
        assertTrue(report.recommendations.all { it.materials.isNotEmpty() })
        val ids = report.recommendations.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }
}