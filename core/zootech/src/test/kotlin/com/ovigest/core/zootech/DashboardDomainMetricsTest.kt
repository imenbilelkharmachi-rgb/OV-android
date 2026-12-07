package com.ovigest.core.zootech

import com.ovigest.core.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** LOT 2 — exactitude des synthèses de domaine. Exécution : ./gradlew :core:zootech:test */
class DashboardDomainMetricsTest {

    private val today = LocalDate.of(2026, 11, 29)
    private val range = DateRange(LocalDate.of(2026, 11, 1), today)
    private val epoch = Instant.EPOCH

    private fun mating(id: String, ewe: String, date: LocalDate) =
        Mating(id, null, ewe, null, MatingMethod.CONTROLLED, date, null, null, epoch, epoch, null)

    private fun kindling(id: String, mother: String, date: LocalDate, alive: Int, still: Int = 0) =
        Kindling(id, mother, null, null, date, KindlingEase.NORMAL, BirthType.SINGLE, alive, still, 0, null, epoch, epoch, null)

    private fun lamb(id: String, kindlingId: String, death: LocalDate? = null, wean: LocalDate? = null) =
        LambBirth(id, kindlingId, null, Sex.FEMALE, LambOutcome.LIVE, null, WeightKind.MEASURED,
            null, null, false, null, false, wean, null, death, null, null, epoch, epoch, null)

    private fun tx(id: String, type: TransactionType, cat: TransactionCategory, amount: Double, date: LocalDate) =
        FinancialTransaction(id, type, cat, date, amount, "TND", id, createdAt = epoch, updatedAt = epoch)

    private fun weighing(id: String, animal: String, date: LocalDate, kg: Double) =
        Weighing(id, animal, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, epoch, epoch, null)

    // ---- DateRange ----

    @Test fun range_length_previous_contains() {
        assertEquals(29, range.lengthDays)
        val prev = range.previous()
        assertEquals(LocalDate.of(2026, 10, 3), prev.from)
        assertEquals(LocalDate.of(2026, 10, 31), prev.to)
        assertEquals(range.lengthDays, prev.lengthDays)
        assertTrue(range.contains(LocalDate.of(2026, 11, 1)))
        assertTrue(range.contains(today))
        assertTrue(!range.contains(LocalDate.of(2026, 10, 31)))
    }

    // ---- Reproduction ----

    @Test fun reproduction_exact() {
        val matings = listOf(
            mating("m1", "e1", LocalDate.of(2026, 11, 2)),
            mating("m2", "e2", LocalDate.of(2026, 11, 5)),
            mating("m3", "e3", LocalDate.of(2026, 11, 8)),
            mating("m4", "e4", LocalDate.of(2026, 10, 1)), // hors période
        )
        val kindlings = listOf(
            kindling("k1", "e1", LocalDate.of(2026, 11, 10), alive = 2),
            kindling("k2", "e2", LocalDate.of(2026, 11, 15), alive = 1, still = 1),
        )
        val lambs = listOf(
            lamb("l1", "k1", death = LocalDate.of(2026, 11, 13)), // 3 j → néonatal
            lamb("l2", "k1", wean = LocalDate.of(2026, 11, 20)),
            lamb("l3", "k2", death = LocalDate.of(2026, 11, 28)), // 13 j → pas néonatal
        )
        val s = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
        assertEquals(3, s.exposedEwes)
        assertEquals(2, s.lambedEwes)
        assertEquals(2, s.kindlingCount)
        assertEquals(3, s.bornAlive)
        assertEquals(1, s.stillborn)
        assertEquals(66.6666666, s.fertilityPercent!!, 1e-6)
        assertEquals(1.5, s.prolificacy!!, 1e-9)
        assertEquals(1, s.weanedCount)
        assertEquals(33.3333333, s.numericalProductivityPercent!!, 1e-6)
        assertEquals(1, s.neonatalDeaths)
        assertEquals(33.3333333, s.neonatalMortalityPercent!!, 1e-6)
        assertEquals(2, s.deathsInPeriod)
    }

    @Test fun reproduction_cohortsDoNotOverlap_fertilityNull() {
        // Mises bas sans saillie sur la période → INVALID_INPUT → null (jamais de % inventé).
        val s = DashboardDomainMetrics.summarizeReproduction(
            emptyList(), listOf(kindling("k", "e", LocalDate.of(2026, 11, 10), 1)), emptyList(), range,
        )
        assertNull(s.fertilityPercent)
        assertEquals(1, s.kindlingCount)
    }

    @Test fun reproduction_empty_zerosAndNulls() {
        val s = DashboardDomainMetrics.summarizeReproduction(emptyList(), emptyList(), emptyList(), range)
        assertEquals(0, s.bornAlive)
        assertNull(s.fertilityPercent)
        assertNull(s.prolificacy)
        assertNull(s.neonatalMortalityPercent)
    }

    // ---- Santé ----

    @Test fun health_countsAndTopMeds() {
        fun treatment(id: String, name: String, date: LocalDate) = Treatment(
            id, "a", null, null, name, null, null, null, date, 1, null, null, null, null,
            null, null, null, epoch, epoch, null,
        )
        val treatments = listOf(
            treatment("t1", "Oxytétracycline", LocalDate.of(2026, 11, 3)),
            treatment("t2", "Oxytétracycline", LocalDate.of(2026, 11, 4)),
            treatment("t3", "Ivermectine", LocalDate.of(2026, 11, 5)),
            treatment("t4", "Hors période", LocalDate.of(2026, 10, 1)),
        )
        val records = listOf(
            HealthRecord("r1", "a", LocalDate.of(2026, 11, 2), HealthRecordType.OBSERVATION, emptyList(), null, null, null, epoch, epoch, null),
            HealthRecord("r2", "a", LocalDate.of(2026, 11, 3), HealthRecordType.OBSERVATION, emptyList(), null, null, null, epoch, epoch, null),
            HealthRecord("r3", "a", LocalDate.of(2026, 11, 4), HealthRecordType.DIAGNOSIS, emptyList(), null, null, null, epoch, epoch, null),
        )
        val s = DashboardDomainMetrics.summarizeHealth(records, treatments, emptyList(), emptyList(), range)
        assertEquals(3, s.treatmentCount)
        assertEquals(3, s.recordCount)
        assertEquals(2, s.recordsByType[HealthRecordType.OBSERVATION])
        assertEquals(NameCount("Oxytétracycline", 2), s.topMedications.first())
    }

    // ---- Croissance ----

    @Test fun growth_gmqMeanAndLeaders() {
        val weighings = listOf(
            weighing("w1", "a1", LocalDate.of(2026, 11, 1), 20.0),
            weighing("w2", "a1", LocalDate.of(2026, 11, 21), 30.0), // GMQ 0,5
            weighing("w3", "a2", LocalDate.of(2026, 11, 1), 30.0),
            weighing("w4", "a2", LocalDate.of(2026, 11, 11), 28.0), // GMQ -0,2 (perte valide)
            weighing("w5", "a3", LocalDate.of(2026, 11, 5), 15.0), // 1 point → pas de GMQ
        )
        val s = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
        assertEquals(5, s.weighingCount)
        assertEquals(0.15, s.meanGmqKgPerDay!!, 1e-9)
        assertEquals(2, s.gmqSample)
        assertEquals(3, s.latestSample)
        assertEquals((30.0 + 28.0 + 15.0) / 3, s.meanLatestWeightKg!!, 1e-9)
        assertEquals("a1", s.best.first().animalId)
        assertEquals("a2", s.watch.first().animalId)
    }

    // ---- Alimentation ----

    @Test fun nutrition_sums() {
        val stocks = listOf(
            FeedStock("s1", "f1", null, 100.0, 10.0, null, epoch, epoch, null),
            FeedStock("s2", "f2", null, 5.0, 10.0, null, epoch, epoch, null),
        )
        val distributions = listOf(
            FeedDistribution("d1", null, "s1", "lot", null, LocalDate.of(2026, 11, 10), 30.0, null, epoch, epoch, null),
            FeedDistribution("d2", null, "s1", "lot", null, LocalDate.of(2026, 10, 1), 99.0, null, epoch, epoch, null),
        )
        val s = DashboardDomainMetrics.summarizeNutrition(stocks, setOf("s2"), distributions, range)
        assertEquals(105.0, s.stockTotalKg, 1e-9)
        assertEquals(1, s.lowStockCount)
        assertEquals(30.0, s.distributedKg, 1e-9)
        assertEquals(1, s.distributionCount)
    }

    @Test fun herdRequirements_coverage() {
        fun animal(id: String, birthWeight: Double?) = Animal(
            id, id, birthWeightKg = birthWeight, sex = Sex.FEMALE,
            physiologicalStatus = PhysiologicalStatus.OPEN, lifeStatus = LifeStatus.ALIVE,
            createdAt = epoch, updatedAt = epoch,
        )
        val req = DashboardDomainMetrics.herdDailyRequirements(
            listOf(animal("a1", null), animal("a2", null), animal("a3", 40.0)),
            mapOf("a1" to 50.0),
        )
        assertEquals(2, req.sampleSize)
        assertEquals(3, req.eligibleCount)
        assertTrue(req.dailyDmKg > 0.0)
        assertTrue(req.dailyMeMj > 0.0)
    }

    // ---- Économie ----

    @Test fun economics_exact() {
        val txs = listOf(
            tx("t1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1200.0, LocalDate.of(2026, 11, 5)),
            tx("t2", TransactionType.EXPENSE, TransactionCategory.FEED, 600.0, LocalDate.of(2026, 11, 6)),
            tx("t3", TransactionType.EXPENSE, TransactionCategory.VETERINARY, 200.0, LocalDate.of(2026, 11, 7)),
            tx("t4", TransactionType.EXPENSE, TransactionCategory.ANIMAL_PURCHASE, 300.0, LocalDate.of(2026, 11, 8)),
            tx("t5", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 999.0, LocalDate.of(2026, 10, 1)),
        )
        val s = DashboardDomainMetrics.summarizeEconomics(txs, range, aliveHeads = 100)
        assertEquals(1200.0, s.income, 1e-9)
        assertEquals(1100.0, s.expenses, 1e-9)
        assertEquals(100.0, s.margin!!, 1e-9)
        assertEquals(8.3333333, s.marginPercent!!, 1e-6)
        assertEquals(54.5454545, s.feedCostSharePercent!!, 1e-6)
        assertEquals(12.0, s.revenuePerHead!!, 1e-9)
        assertEquals(1, s.salesCount)
        assertEquals(1, s.purchasesCount)
        assertEquals(TransactionCategory.FEED, s.expenseByCategory.first().category)
    }

    @Test fun economics_zeroIncome_marginPercentNull() {
        val s = DashboardDomainMetrics.summarizeEconomics(
            listOf(tx("t", TransactionType.EXPENSE, TransactionCategory.FEED, 100.0, LocalDate.of(2026, 11, 2))),
            range, 0,
        )
        assertEquals(-100.0, s.margin!!, 1e-9) // perte = résultat valide
        assertNull(s.marginPercent)
        assertNull(s.revenuePerHead)
    }

    // ---- Séries & deltas ----

    @Test fun monthlySeries_bucketsAndZeroFill() {
        val months = DashboardDomainMetrics.lastMonths(3, today) // sept, oct, nov
        assertEquals(YearMonth.of(2026, 9), months.first())
        val items = listOf(
            LocalDate.of(2026, 11, 2) to 5.0,
            LocalDate.of(2026, 11, 20) to 3.0,
            LocalDate.of(2026, 8, 1) to 99.0, // hors fenêtre
        )
        val series = DashboardDomainMetrics.monthlySeries(items, months, { it.first }, { it.second })
        assertEquals(listOf(0.0, 0.0, 8.0), series.map { it.value })
    }

    @Test fun delta_percentAndGuards() {
        assertEquals(25.0, DashboardDomainMetrics.deltaPercent(125.0, 100.0).valueOrNull()!!, 1e-9)
        assertEquals(-50.0, DashboardDomainMetrics.deltaPercent(50.0, 100.0).valueOrNull()!!, 1e-9)
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), DashboardDomainMetrics.deltaPercent(10.0, 0.0))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), DashboardDomainMetrics.deltaPercent(-5.0, 10.0))
    }
}