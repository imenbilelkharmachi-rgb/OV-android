package com.ovigest.core.zootech

import com.ovigest.core.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT 3 — exactitude des règles, garde-fous d'échantillon, prévisions. ./gradlew :core:zootech:test */
class DashboardIntelligenceTest {

    private val today = LocalDate.of(2026, 11, 29)
    private val e = Instant.EPOCH

    private fun repro(
        bornAlive: Int = 0, neonatalDeaths: Int = 0, neonatalPct: Double? = null,
        exposed: Int = 0, fertility: Double? = null,
    ) = ReproductionSummary(exposed, 0, 0, bornAlive, 0, 0, fertility, null, 0, null, neonatalDeaths, neonatalPct, 0)

    private fun econ(expenses: Double = 0.0, margin: Double? = null, feedShare: Double? = null) =
        EconomicsSummary(0.0, expenses, margin, null, feedShare, null, 0, 0, emptyList())

    private fun growth(watch: List<GmqRow> = emptyList()) =
        HerdGrowthSummary(0, null, 0, null, 0, emptyList(), watch)

    private fun animal(id: String, category: AnimalCategory = AnimalCategory.BREEDING_EWE, birth: LocalDate? = null) =
        Animal(id, id, category = category, lifeStatus = LifeStatus.ALIVE, birthDate = birth, createdAt = e, updatedAt = e)

    private fun weighing(animalId: String, date: LocalDate, kg: Double) =
        Weighing("w$animalId$date", animalId, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, null)

    private fun input(
        animals: List<Animal> = emptyList(), repro: ReproductionSummary = repro(),
        economics: EconomicsSummary = econ(), growth: HerdGrowthSummary = growth(),
        stocks: List<FeedStock> = emptyList(), lowIds: Set<String> = emptySet(),
        distributions: List<FeedDistribution> = emptyList(), vaccinations: List<Vaccination> = emptyList(),
        withdrawals: List<Treatment> = emptyList(), quarantines: List<Quarantine> = emptyList(),
        upcoming: List<PregnancyCheck> = emptyList(), weighings: List<Weighing> = emptyList(),
        lambs: List<LambBirth> = emptyList(), kindlings: List<Kindling> = emptyList(),
    ) = IntelligenceInput(today, animals, repro, economics, growth, stocks, lowIds, distributions, vaccinations, withdrawals, quarantines, upcoming, weighings, lambs, kindlings)

    // ---- Prévisions de stock ----

    @Test fun stockForecast_nominal() {
        val stock = FeedStock("s1", "f", null, 90.0, null, null, e, e, null)
        val dist = FeedDistribution("d1", null, "s1", "lot", null, today.minusDays(5), 30.0, null, e, e, null)
        val f = DashboardIntelligence.stockForecasts(listOf(stock), listOf(dist), today).first()
        assertEquals(1.0, f.avgDailyOutKg!!, 1e-9)
        assertEquals(90.0, f.daysOfCover!!, 1e-9)
        assertEquals(today.plusDays(90), f.runOutDate)
    }

    @Test fun stockForecast_noConsumption_isNull() {
        val f = DashboardIntelligence.stockForecasts(
            listOf(FeedStock("s", "f", null, 50.0, null, null, e, e, null)), emptyList(), today,
        ).first()
        assertNull(f.daysOfCover)
        assertNull(f.runOutDate)
    }

    @Test fun stockForecast_outsideWindow_ignored() {
        val stock = FeedStock("s", "f", null, 10.0, null, null, e, e, null)
        val old = FeedDistribution("d", null, "s", "lot", null, today.minusDays(40), 99.0, null, e, e, null)
        assertNull(DashboardIntelligence.stockForecasts(listOf(stock), listOf(old), today).first().daysOfCover)
    }

    @Test fun runout_criticalUnder3Days_warningUnder7() {
        fun stock(id: String, kg: Double) = FeedStock(id, "f", null, kg, null, null, e, e, null)
        fun dist(id: String, stockId: String) = FeedDistribution(id, null, stockId, "lot", null, today.minusDays(2), 30.0, null, e, e, null)
        val report = DashboardIntelligence.analyze(
            input(stocks = listOf(stock("s2", 2.0), stock("s6", 6.0)), distributions = listOf(dist("d1", "s2"), dist("d2", "s6"))),
        )
        val insight = report.insights.first { it.kind == InsightKind.STOCK_RUNOUT }
        assertEquals(InsightSeverity.CRITICAL, insight.severity)
        assertEquals(2, insight.count)
        assertEquals("s2", insight.subjectId)
        assertEquals(2.0, insight.value!!, 1e-9)
    }

    // ---- Pipeline commercial ----

    @Test fun commercial_nominal_30days() {
        val a = animal("a1")
        val w = listOf(weighing("a1", today.minusDays(20), 20.0), weighing("a1", today, 30.0))
        val p = DashboardIntelligence.commercialPipeline(listOf(a), w, today)
        assertEquals(1, p.sampleSize)
        assertEquals(today.plusDays(30), p.items.first().date) // GMQ 0,5 ; reste 15 kg
        assertEquals(1, p.ready30)
        assertEquals(1, p.ready60)
    }

    @Test fun commercial_alreadyReached_countsNow() {
        val w = listOf(weighing("a", today.minusDays(20), 40.0), weighing("a", today, 46.0))
        val p = DashboardIntelligence.commercialPipeline(listOf(animal("a")), w, today)
        assertEquals(today, p.items.first().date)
        assertEquals(1, p.ready30)
    }

    @Test fun commercial_singlePoint_excluded() {
        val p = DashboardIntelligence.commercialPipeline(listOf(animal("a")), listOf(weighing("a", today, 30.0)), today)
        assertEquals(0, p.sampleSize)
        assertTrue(p.items.isEmpty())
    }

    // ---- Règles & garde-fous ----

    @Test fun neonatal_rule_andSampleGuard() {
        val high = DashboardIntelligence.analyze(input(repro = repro(bornAlive = 10, neonatalDeaths = 1, neonatalPct = 10.0)))
        assertEquals(InsightSeverity.WARNING, high.insights.first { it.kind == InsightKind.NEONATAL_HIGH }.severity)
        val critical = DashboardIntelligence.analyze(input(repro = repro(bornAlive = 10, neonatalDeaths = 2, neonatalPct = 20.0)))
        assertEquals(InsightSeverity.CRITICAL, critical.insights.first { it.kind == InsightKind.NEONATAL_HIGH }.severity)
        val guarded = DashboardIntelligence.analyze(input(repro = repro(bornAlive = 3, neonatalDeaths = 1, neonatalPct = 33.3)))
        assertTrue(guarded.insights.none { it.kind == InsightKind.NEONATAL_HIGH })
    }

    @Test fun margin_negativeCritical_zeroActivityIgnored() {
        val loss = DashboardIntelligence.analyze(input(economics = econ(expenses = 500.0, margin = -100.0)))
        assertEquals(InsightSeverity.CRITICAL, loss.insights.first { it.kind == InsightKind.MARGIN_NEGATIVE }.severity)
        assertTrue(DashboardIntelligence.analyze(input(economics = econ(expenses = 0.0, margin = 0.0))).insights.none { it.kind == InsightKind.MARGIN_NEGATIVE })
    }

    @Test fun feedShare_andFertility_guards() {
        val feed = DashboardIntelligence.analyze(input(economics = econ(expenses = 100.0, margin = 10.0, feedShare = 80.0)))
        assertTrue(feed.insights.any { it.kind == InsightKind.FEED_SHARE_HIGH })
        val fertOk = DashboardIntelligence.analyze(input(repro = repro(exposed = 10, fertility = 60.0)))
        assertTrue(fertOk.insights.any { it.kind == InsightKind.FERTILITY_LOW })
        val fertGuard = DashboardIntelligence.analyze(input(repro = repro(exposed = 4, fertility = 50.0)))
        assertTrue(fertGuard.insights.none { it.kind == InsightKind.FERTILITY_LOW })
    }

    @Test fun vaccineOverdue_andQuarantineOverdue() {
        val v = Vaccination("v", "a", "vac", today.minusDays(200), null, today.minusDays(1), null, null, e, e, null)
        val q = Quarantine("q", "a", null, today.minusDays(30), today.minusDays(2), null, QuarantineStatus.ACTIVE, null, null, e, e, null)
        val r = DashboardIntelligence.analyze(input(vaccinations = listOf(v), quarantines = listOf(q)))
        assertEquals(1, r.insights.first { it.kind == InsightKind.VACCINE_OVERDUE }.count)
        assertEquals(1, r.insights.first { it.kind == InsightKind.QUARANTINE_OVERDUE }.count)
        assertTrue(r.agenda.any { it.kind == AgendaKind.BOOSTER && it.date.isBefore(today) })
    }

    @Test fun kindlingSoon_andAgenda() {
        val c = PregnancyCheck("c", "a", null, today.minusDays(100), PregnancyResult.DOUBLE, null, today.plusDays(10), null, e, e, null)
        val r = DashboardIntelligence.analyze(input(upcoming = listOf(c)))
        assertEquals(1, r.insights.first { it.kind == InsightKind.KINDLING_SOON }.count)
        assertEquals(AgendaKind.KINDLING, r.agenda.first { it.subjectId == "a" }.kind)
    }

    @Test fun withdrawalActive_isCritical() {
        val t = Treatment("t", "a", null, null, "Antibio", null, null, null, today.minusDays(2), 1, 7, null, today.plusDays(5), null, null, null, null, e, e, null)
        val r = DashboardIntelligence.analyze(input(withdrawals = listOf(t)))
        assertEquals(InsightSeverity.CRITICAL, r.insights.first { it.kind == InsightKind.WITHDRAWAL_ACTIVE }.severity)
        assertTrue(r.agenda.any { it.kind == AgendaKind.WITHDRAWAL_MEAT })
    }

    @Test fun weightLoss_andStaleWeighing() {
        val r = DashboardIntelligence.analyze(
            input(
                animals = listOf(animal("g1", AnimalCategory.GROWING), animal("g2", AnimalCategory.GROWING)),
                growth = growth(watch = listOf(GmqRow("g1", -0.2, 2))),
                weighings = listOf(weighing("g2", today.minusDays(3), 25.0)),
            ),
        )
        assertEquals(1, r.insights.first { it.kind == InsightKind.WEIGHT_LOSS }.count)
        assertEquals(1, r.insights.first { it.kind == InsightKind.WEIGHING_STALE }.count) // g1 sans pesée
    }

    @Test fun dataAnomalies_futureBirth_andDeathBeforeBirth() {
        val k = Kindling("k", "m", null, null, today, KindlingEase.NORMAL, BirthType.SINGLE, 1, 0, 0, null, e, e, null)
        val l = LambBirth("l", "k", null, Sex.FEMALE, LambOutcome.LIVE, null, WeightKind.MEASURED, null, null, false, null, false, null, null, today.minusDays(1), null, null, e, e, null)
        val r = DashboardIntelligence.analyze(
            input(animals = listOf(animal("x", birth = today.plusDays(5))), lambs = listOf(l), kindlings = listOf(k)),
        )
        assertEquals(1, r.insights.first { it.kind == InsightKind.BIRTH_FUTURE }.count)
        assertEquals(1, r.insights.first { it.kind == InsightKind.DEATH_BEFORE_BIRTH }.count)
    }

    @Test fun emptyInput_emptyReport_andSorting() {
        val empty = DashboardIntelligence.analyze(input())
        assertTrue(empty.insights.isEmpty())
        assertTrue(empty.agenda.isEmpty())
        assertEquals(0, empty.commercial.sampleSize)
        val t = Treatment("t", "a", null, null, "X", null, null, null, today, 1, 7, null, today.plusDays(7), null, null, null, null, e, e, null)
        val r = DashboardIntelligence.analyze(input(withdrawals = listOf(t), economics = econ(expenses = 10.0, margin = -5.0)))
        assertEquals(InsightSeverity.CRITICAL, r.insights.first().severity)
        assertEquals(r.agenda.map { it.date }, r.agenda.map { it.date }.sorted())
    }
}