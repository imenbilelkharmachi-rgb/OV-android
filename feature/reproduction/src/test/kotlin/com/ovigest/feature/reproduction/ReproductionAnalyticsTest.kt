package com.ovigest.feature.reproduction

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.BirthType
import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.MatingMethod
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.PedigreeAnimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT R1 — statut, union des prévisions, chaleurs, KPIs, campagnes, garde-fous. */
class ReproductionAnalyticsTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun mating(
        id: String, ewe: String, date: LocalDate, expected: LocalDate? = null,
        ram: String? = "r1", campaign: String? = null, deleted: Boolean = false,
    ) = Mating(id, campaign, ewe, ram, MatingMethod.CONTROLLED, date, expected, null, e, e, if (deleted) e else null)

    private fun check(
        id: String, ewe: String, date: LocalDate, result: PregnancyResult,
        expected: LocalDate? = null, matingId: String? = null, deleted: Boolean = false,
    ) = PregnancyCheck(id, ewe, matingId, date, result, null, expected, null, e, e, if (deleted) e else null)

    private fun kindling(
        id: String, mother: String, date: LocalDate, alive: Int = 1, still: Int = 0,
        matingId: String? = null, deleted: Boolean = false,
    ) = Kindling(id, mother, null, matingId, date, KindlingEase.NORMAL, BirthType.SINGLE, alive, still, 0, null, e, e, if (deleted) e else null)

    private fun heat(id: String, ewe: String, date: LocalDate, deleted: Boolean = false) =
        HeatObservation(id, ewe, date, null, e, e, if (deleted) e else null)

    private fun ewe(
        id: String, birth: LocalDate? = LocalDate.of(2023, 1, 1),
        status: PhysiologicalStatus = PhysiologicalStatus.OPEN, lot: String? = null,
    ) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, birthDate = birth,
        physiologicalStatus = status, lifeStatus = LifeStatus.ALIVE, lotId = lot,
        createdAt = e, updatedAt = e,
    )

    // ---- Constantes sourcées ----
    @Test fun constants_areSourced() {
        assertEquals(17L, ReproductionAnalytics.CYCLE_DAYS)
        assertEquals(18L, ReproductionAnalytics.RETURN_WINDOW_START)
        assertEquals(24L, ReproductionAnalytics.RETURN_WINDOW_END)
        assertEquals(35L, ReproductionAnalytics.CHECK_DUE_DAYS)
        assertEquals(120L, ReproductionAnalytics.FORECAST_HORIZON_DAYS)
    }

    // ---- Statut ----
    @Test fun status_openWithoutMating_andNextHeat() {
        val s = ReproductionAnalytics.eweStatus("e1", emptyList(), emptyList(), emptyList(), listOf(heat("h", "e1", today.minusDays(5))), today)
        assertEquals(ReproductionAnalytics.EwePhase.OPEN, s.phase)
        assertEquals(today.minusDays(5).plusDays(17), s.nextHeatDate)
    }

    @Test fun status_matedThenOverdueAt35Days() {
        val recent = ReproductionAnalytics.eweStatus("e1", listOf(mating("m", "e1", today.minusDays(10))), emptyList(), emptyList(), emptyList(), today)
        assertEquals(ReproductionAnalytics.EwePhase.MATED, recent.phase)
        val overdue = ReproductionAnalytics.eweStatus("e1", listOf(mating("m", "e1", today.minusDays(35))), emptyList(), emptyList(), emptyList(), today)
        assertEquals(ReproductionAnalytics.EwePhase.CHECK_OVERDUE, overdue.phase)
        assertEquals(today.minusDays(35).plusDays(35), overdue.checkDueDate)
    }

    @Test fun status_positiveCheckOverridesMating_negativeReturnsOpen() {
        val m = mating("m", "e1", today.minusDays(60), today.plusDays(90))
        val pregnant = ReproductionAnalytics.eweStatus("e1", listOf(m), listOf(check("c", "e1", today.minusDays(20), PregnancyResult.DOUBLE, today.plusDays(88), "m")), emptyList(), emptyList(), today)
        assertEquals(ReproductionAnalytics.EwePhase.PREGNANT, pregnant.phase)
        assertEquals(today.plusDays(88), pregnant.expectedKindlingDate)
        val open = ReproductionAnalytics.eweStatus("e1", listOf(m), listOf(check("c", "e1", today.minusDays(20), PregnancyResult.NEGATIVE, matingId = "m")), emptyList(), emptyList(), today)
        assertEquals(ReproductionAnalytics.EwePhase.OPEN, open.phase)
    }

    @Test fun status_lambedAfterMating_closesCycle() {
        val s = ReproductionAnalytics.eweStatus("e1", listOf(mating("m", "e1", today.minusDays(160))), emptyList(), listOf(kindling("k", "e1", today.minusDays(10))), emptyList(), today)
        assertEquals(ReproductionAnalytics.EwePhase.LAMBED, s.phase)
        assertEquals(today.minusDays(10), s.lastKindlingDate)
    }

    @Test fun status_returnSuspected_heat18to24AfterMating() {
        val m = mating("m", "e1", today.minusDays(20))
        val s = ReproductionAnalytics.eweStatus("e1", listOf(m), emptyList(), emptyList(), listOf(heat("h", "e1", today)), today)
        assertEquals(ReproductionAnalytics.EwePhase.RETURN_SUSPECTED, s.phase)
        assertTrue(s.returnSuspected)
    }

    // ---- Union des prévisions (corrige le trou « saillies seules ») ----
    @Test fun forecast_matingOnly_appearsWithoutCheck() {
        val f = ReproductionAnalytics.kindlingForecasts(listOf(mating("m", "e1", today.minusDays(30), today.plusDays(120))), emptyList(), emptyList(), today)
        assertEquals(1, f.size)
        assertEquals(ReproductionAnalytics.ForecastSource.MATING, f.first().source)
        assertTrue(!f.first().confirmed)
    }

    @Test fun forecast_checkOverridesMating_dedupPerEwe() {
        val m = mating("m", "e1", today.minusDays(60), today.plusDays(90))
        val c = check("c", "e1", today.minusDays(20), PregnancyResult.DOUBLE, today.plusDays(88), "m")
        val f = ReproductionAnalytics.kindlingForecasts(listOf(m), listOf(c), emptyList(), today)
        assertEquals(1, f.size)
        assertEquals(ReproductionAnalytics.ForecastSource.PREGNANCY_CHECK, f.first().source)
        assertEquals(today.plusDays(88), f.first().date)
        assertTrue(f.first().confirmed)
    }

    @Test fun forecast_consumedMating_negativeCheck_horizon_excluded() {
        val consumed = mating("m1", "e1", today.minusDays(160), today.plusDays(10))
        val negative = mating("m2", "e2", today.minusDays(40), today.plusDays(110))
        val out = mating("m3", "e3", today.minusDays(10), today.plusDays(200))
        val f = ReproductionAnalytics.kindlingForecasts(
            listOf(consumed, negative, out),
            listOf(check("c", "e2", today.minusDays(5), PregnancyResult.NEGATIVE, matingId = "m2")),
            listOf(kindling("k", "e1", today.minusDays(10), matingId = "m1")),
            today,
        )
        assertTrue(f.isEmpty())
    }

    @Test fun forecast_kindlingAfterCheck_excludes_andSorted() {
        val a = mating("ma", "e1", today.minusDays(30), today.plusDays(60))
        val b = mating("mb", "e2", today.minusDays(30), today.plusDays(20))
        val done = check("cd", "e3", today.minusDays(40), PregnancyResult.SINGLE, today.plusDays(30))
        val f = ReproductionAnalytics.kindlingForecasts(listOf(a, b), listOf(done), listOf(kindling("k", "e3", today.minusDays(5))), today)
        assertEquals(listOf("e2", "e1"), f.map { it.eweId })
    }

    // ---- Chaleurs ----
    @Test fun heat_nextPlus17_andReturnWindowBoundaries() {
        val m = mating("m", "e1", today.minusDays(18))
        val insights = ReproductionAnalytics.heatInsights(listOf(heat("h", "e1", today)), listOf(m), emptyList(), today)
        assertEquals(today.plusDays(17), insights.first().nextHeatDate)
        assertTrue(insights.first().returnSuspected)
        val tooEarly = ReproductionAnalytics.heatInsights(listOf(heat("h", "e1", today)), listOf(mating("m", "e1", today.minusDays(17))), emptyList(), today)
        assertTrue(!tooEarly.first().returnSuspected)
        val tooLate = ReproductionAnalytics.heatInsights(listOf(heat("h", "e1", today)), listOf(mating("m", "e1", today.minusDays(25))), emptyList(), today)
        assertTrue(!tooLate.first().returnSuspected)
    }

    @Test fun heat_positiveCheck_cancelsSuspicion() {
        val m = mating("m", "e1", today.minusDays(20))
        val insights = ReproductionAnalytics.heatInsights(listOf(heat("h", "e1", today)), listOf(m), listOf(check("c", "e1", today.minusDays(2), PregnancyResult.SINGLE, matingId = "m")), today)
        assertTrue(!insights.first().returnSuspected)
    }

    @Test fun nonReturn_eligibleWindowOnly_andNullWhenEmpty() {
        assertNull(ReproductionAnalytics.nonReturnRatePercent(emptyList(), emptyList(), emptyList(), today))
        val old = mating("m1", "e1", today.minusDays(40))
        val recent = mating("m2", "e2", today.minusDays(5))
        val returned = mating("m3", "e3", today.minusDays(40))
        val rate = ReproductionAnalytics.nonReturnRatePercent(
            listOf(old, recent, returned), listOf(heat("h", "e3", today.minusDays(20))), emptyList(), today,
        )!!
        assertEquals(50.0, rate, 1e-9) // 2 éligibles, 1 sans retour
    }

    // ---- KPIs ----
    @Test fun kpis_delegateAndHonestNulls() {
        val range = DateRange(today.withDayOfMonth(1), today)
        val ms = listOf(mating("m1", "e1", today.minusDays(5)), mating("m2", "e2", today.minusDays(4)))
        val ks = listOf(kindling("k1", "e1", today.minusDays(3), alive = 2), kindling("k2", "e2", today.minusDays(2), alive = 1, still = 1))
        val k = ReproductionAnalytics.summarize(ms, emptyList(), ks, emptyList(), range, today)
        assertEquals(2, k.exposedEwes)
        assertEquals(2, k.lambedEwes)
        assertEquals(100.0, k.fertilityPercent!!, 1e-9)
        assertEquals(1.5, k.prolificacy!!, 1e-9)
        assertEquals(1, k.stillborn)
        val mismatch = ReproductionAnalytics.summarize(emptyList(), emptyList(), ks, emptyList(), range, today)
        assertNull(mismatch.fertilityPercent) // cohorte non recouvrante → null
    }

    @Test fun kpis_meanInterval_perEwe_notMixed() {
        val ks = listOf(
            kindling("a1", "e1", today.minusDays(400)), kindling("a2", "e1", today.minusDays(40)),
            kindling("b1", "e2", today.minusDays(300)), kindling("b2", "e2", today.minusDays(100)),
        )
        val k = ReproductionAnalytics.summarize(emptyList(), emptyList(), ks, emptyList(), DateRange(today.minusDays(500), today), today)
        assertEquals((360.0 + 200.0) / 2, k.meanLambingIntervalDays!!, 1e-9)
    }

    // ---- Campagnes ----
    @Test fun campaign_countsWindowAndLotDenominator() {
        val campaign = MatingCampaign("c1", "Lutte", today.minusDays(60), null, MatingMethod.FREE, "lot1", null, e, e, null)
        val animals = listOf(ewe("e1", lot = "lot1"), ewe("e2", lot = "lot1"), ewe("e3", lot = "lot2"))
        val ms = listOf(
            mating("m1", "e1", today.minusDays(50), today.plusDays(100), campaign = "c1"),
            mating("m2", "e2", today.minusDays(40), today.plusDays(110), campaign = "c1"),
        )
        val p = ReproductionAnalytics.campaignProgress(
            campaign, animals, ms,
            listOf(check("c", "e1", today.minusDays(10), PregnancyResult.DOUBLE, matingId = "m1")),
            listOf(kindling("k", "e2", today.minusDays(5), matingId = "m2")),
        )
        assertEquals(2, p.eweCount)
        assertEquals(2, p.matedEwes)
        assertEquals(1, p.confirmedEwes)
        assertEquals(1, p.lambedEwes)
        assertEquals(today.plusDays(100), p.expectedFirst)
        assertEquals(today.plusDays(110), p.expectedLast)
    }

    @Test fun campaign_noLot_denominatorNull() {
        val campaign = MatingCampaign("c1", "Lutte", today.minusDays(60), null, MatingMethod.FREE, null, null, e, e, null)
        val p = ReproductionAnalytics.campaignProgress(campaign, listOf(ewe("e1")), emptyList(), emptyList(), emptyList())
        assertNull(p.eweCount)
    }

    // ---- Garde-fous saillie ----
    @Test fun warnings_pregnantYoungBeforeBirthDuplicate() {
        val young = ewe("e1", birth = today.minusDays(100))
        val w = ReproductionAnalytics.matingWarnings(
            young, null, today, listOf(mating("m", "e1", today.minusDays(5))),
            listOf(check("c", "e1", today.minusDays(10), PregnancyResult.SINGLE)), emptyList(), emptyMap(),
        )
        assertTrue(w.any { it.kind == ReproductionAnalytics.MatingWarningKind.TOO_YOUNG })
        assertTrue(w.any { it.kind == ReproductionAnalytics.MatingWarningKind.DUPLICATE_CYCLE })
        assertTrue(w.any { it.kind == ReproductionAnalytics.MatingWarningKind.EWE_ALREADY_PREGNANT })
        val before = ReproductionAnalytics.matingWarnings(ewe("e2", birth = today.plusDays(5)), null, today, emptyList(), emptyList(), emptyList(), emptyMap())
        assertTrue(before.any { it.kind == ReproductionAnalytics.MatingWarningKind.MATING_BEFORE_BIRTH })
    }

    @Test fun warnings_inbreedingHigh_andUnknownPedigree_andEditExclusion() {
        val pedigree = mapOf(
            "S" to PedigreeAnimal("S", null, null), "D" to PedigreeAnimal("D", null, null),
            "r1" to PedigreeAnimal("r1", "S", "D"), "e1" to PedigreeAnimal("e1", "S", "D"),
        )
        val w = ReproductionAnalytics.matingWarnings(ewe("e1"), ewe("r1").copy(sex = Sex.MALE), today, emptyList(), emptyList(), emptyList(), pedigree)
        assertTrue(w.any { it.kind == ReproductionAnalytics.MatingWarningKind.INBREEDING_RISK })
        val unknown = ReproductionAnalytics.matingWarnings(ewe("e1"), ewe("r1").copy(sex = Sex.MALE), today, emptyList(), emptyList(), emptyList(), emptyMap())
        assertTrue(unknown.any { it.kind == ReproductionAnalytics.MatingWarningKind.UNKNOWN_PEDIGREE })
        val edit = ReproductionAnalytics.matingWarnings(ewe("e1"), null, today, listOf(mating("m", "e1", today.minusDays(5))), emptyList(), emptyList(), emptyMap(), excludeMatingId = "m")
        assertTrue(edit.none { it.kind == ReproductionAnalytics.MatingWarningKind.DUPLICATE_CYCLE })
    }

    // ---- Diagnostic : candidates & cohérence ----
    @Test fun checkCandidates_excludeConsumedAndFuture_suggestLatest() {
        val ms = listOf(
            mating("old", "e1", today.minusDays(200)),
            mating("recent", "e1", today.minusDays(40)),
            mating("future", "e1", today.plusDays(5)),
        )
        val candidates = ReproductionAnalytics.candidateMatingsForCheck("e1", today, ms, listOf(kindling("k", "e1", today.minusDays(150), matingId = "old")))
        assertEquals(listOf("recent"), candidates.map { it.id })
        assertEquals("recent", ReproductionAnalytics.suggestMatingForCheck(candidates))
    }

    @Test fun checkWarnings_beforeMatingTooEarlyNoMating() {
        val m = mating("m", "e1", today.minusDays(10))
        assertTrue(ReproductionAnalytics.checkWarnings(today.minusDays(11), m).contains(ReproductionAnalytics.CheckWarningKind.BEFORE_MATING))
        assertTrue(ReproductionAnalytics.checkWarnings(today.minusDays(5), m).contains(ReproductionAnalytics.CheckWarningKind.TOO_EARLY))
        assertTrue(ReproductionAnalytics.checkWarnings(today, null).contains(ReproductionAnalytics.CheckWarningKind.NO_MATING))
        assertTrue(ReproductionAnalytics.checkWarnings(today, mating("m", "e1", today.minusDays(40))).isEmpty())
    }
}