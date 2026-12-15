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
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.PedigreeAnimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT R4 — audit béliers (attribution, terme, garde-fous), bilan de campagne, vagues, post-partum. */
class ReproductionPerformanceTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)
    private val range = DateRange(today.minusDays(364), today)

    private fun mating(
        id: String, ewe: String, date: LocalDate, ram: String? = "r1",
        campaign: String? = null, deleted: Boolean = false,
    ) = Mating(id, campaign, ewe, ram, MatingMethod.CONTROLLED, date, null, null, e, e, if (deleted) e else null)

    private fun check(
        id: String, ewe: String, date: LocalDate, result: PregnancyResult,
        matingId: String? = null, deleted: Boolean = false,
    ) = PregnancyCheck(id, ewe, matingId, date, result, null, null, null, e, e, if (deleted) e else null)

    private fun kindling(
        id: String, mother: String, date: LocalDate, alive: Int = 1, still: Int = 0,
        matingId: String? = null, fatherId: String? = null, deleted: Boolean = false,
    ) = Kindling(id, mother, fatherId, matingId, date, KindlingEase.NORMAL, BirthType.SINGLE, alive, still, 0, null, e, e, if (deleted) e else null)

    private fun heat(id: String, ewe: String, date: LocalDate) = HeatObservation(id, ewe, date, null, e, e, null)

    private fun ram(id: String) = Animal(id = id, internalCode = id, sex = Sex.MALE, createdAt = e, updatedAt = e)

    private fun campaign(id: String, start: LocalDate) =
        MatingCampaign(id, id, start, null, MatingMethod.FREE, null, null, e, e, null)

    private fun audit(
        matings: List<Mating>, checks: List<PregnancyCheck> = emptyList(),
        kindlings: List<Kindling> = emptyList(), heats: List<HeatObservation> = emptyList(),
        alive: Set<String> = setOf("r1", "r2"), campaignId: String? = null,
    ) = ReproductionPerformance.ramAudit(matings, checks, kindlings, heats, alive, range, today, campaignId)

    // ---- Constantes sourcées ----
    @Test fun constants_areSourced() {
        assertEquals(160L, ReproductionPerformance.TERM_DAYS)
        assertEquals(365L, ReproductionPerformance.AUDIT_WINDOW_DAYS)
        assertEquals(5, ReproductionPerformance.REVIEW_MIN_EWES)
        assertEquals(70.0, ReproductionPerformance.REVIEW_FERTILITY_PERCENT, 0.0)
        assertEquals(42L, ReproductionAnalytics.POSTPARTUM_REST_DAYS)
    }

    // ---- Audit : attribution & fertilité ----
    @Test fun audit_empty_returnsEmpty() {
        val a = audit(emptyList())
        assertTrue(a.rams.isEmpty())
        assertEquals(0, a.ambiguousKindlings)
    }

    @Test fun audit_explicitMatingLink_attributesKindling() {
        val m = mating("m1", "e1", today.minusDays(200))
        val k = kindling("k1", "e1", today.minusDays(50), alive = 2, matingId = "m1")
        val r = audit(listOf(m), kindlings = listOf(k)).rams.single()
        assertEquals(1, r.servedEwes)
        assertEquals(1, r.lambedEwes)
        assertEquals(2, r.bornAlive)
        assertEquals(100.0, r.fertilityPercent!!, 0.001)
        assertEquals(2.0, r.prolificacy!!, 0.001)
    }

    @Test fun audit_declaredFather_attributesKindling() {
        val m = mating("m1", "e1", today.minusDays(200))
        val k = kindling("k1", "e1", today.minusDays(50), fatherId = "r1")
        assertEquals(1, audit(listOf(m), kindlings = listOf(k)).rams.single().lambedEwes)
    }

    @Test fun audit_singleRamFallback_attributesKindling() {
        val m = mating("m1", "e1", today.minusDays(180))
        val k = kindling("k1", "e1", today.minusDays(30))
        val a = audit(listOf(m), kindlings = listOf(k))
        assertEquals(0, a.ambiguousKindlings)
        assertEquals(1, a.rams.single().lambedEwes)
    }

    @Test fun audit_multiRam_isAmbiguous_neverInvented() {
        val m1 = mating("m1", "e1", today.minusDays(180), ram = "r1")
        val m2 = mating("m2", "e1", today.minusDays(170), ram = "r2")
        val k = kindling("k1", "e1", today.minusDays(30))
        val a = audit(listOf(m1, m2), kindlings = listOf(k))
        assertEquals(1, a.ambiguousKindlings)
        assertTrue(a.rams.all { it.lambedEwes == 0 })
    }

    @Test fun audit_immatureCohort_fertilityNull() {
        val m = mating("m1", "e1", today.minusDays(30))
        val r = audit(listOf(m)).rams.single()
        assertEquals(0, r.matureEwes)
        assertNull(r.fertilityPercent)
        assertNull(r.prolificacy)
        assertNull(r.confirmedPercent)
    }

    @Test fun audit_confirmation_amongCheckedOnly() {
        val m1 = mating("m1", "e1", today.minusDays(60))
        val m2 = mating("m2", "e2", today.minusDays(60))
        val positive = check("c1", "e1", today.minusDays(25), PregnancyResult.DOUBLE, matingId = "m1")
        val unknown = check("c2", "e2", today.minusDays(25), PregnancyResult.UNKNOWN, matingId = "m2")
        val r = audit(listOf(m1, m2), checks = listOf(positive, unknown)).rams.single()
        assertEquals(2, r.checkedEwes)
        assertEquals(1, r.confirmedEwes)
        assertEquals(50.0, r.confirmedPercent!!, 0.001)
    }

    @Test fun audit_nonReturn_delegatesProxy() {
        val m = mating("m1", "e1", today.minusDays(40))
        val returnHeat = heat("h1", "e1", today.minusDays(20)) // +20 j → fenêtre 18–24
        val r = audit(listOf(m), heats = listOf(returnHeat)).rams.single()
        assertEquals(1, r.nonReturnSample)
        assertEquals(0.0, r.nonReturnPercent!!, 0.001)
    }

    @Test fun audit_review_requiresSampleAndAlive() {
        val matings = (1..5).map { mating("m$it", "e$it", today.minusDays(200)) }
        val oneLamb = kindling("k1", "e1", today.minusDays(50), matingId = "m1")
        val flagged = audit(matings, kindlings = listOf(oneLamb)).rams.single()
        assertTrue(flagged.review)
        assertTrue(flagged.reviewReasons.contains(ReproductionPerformance.RamReviewReason.LOW_FERTILITY))
        val dead = audit(matings, kindlings = listOf(oneLamb), alive = emptySet()).rams.single()
        assertFalse(dead.review)
        val small = audit(matings.take(4)).rams.single()
        assertFalse(small.review)
    }

    @Test fun audit_excludesDeleted_everywhere() {
        val m = mating("m1", "e1", today.minusDays(200), deleted = true)
        val k = kindling("k1", "e1", today.minusDays(50), matingId = "m1", deleted = true)
        val c = check("c1", "e1", today.minusDays(150), PregnancyResult.SINGLE, deleted = true)
        val a = audit(listOf(m), checks = listOf(c), kindlings = listOf(k))
        assertTrue(a.rams.isEmpty())
        assertEquals(0, a.ambiguousKindlings)
    }

    @Test fun audit_campaignScope_filtersByCampaignId() {
        val inCamp = mating("m1", "e1", today.minusDays(200), campaign = "camp1")
        val outCamp = mating("m2", "e2", today.minusDays(200), campaign = "camp2")
        val a = audit(listOf(inCamp, outCamp), campaignId = "camp1")
        assertEquals(1, a.rams.single().servedEwes)
    }

    @Test fun audit_kindlingOutsideGestationWindow_notAttributedByFallback() {
        val m = mating("m1", "e1", today.minusDays(300))
        val k = kindling("k1", "e1", today.minusDays(30)) // 270 j après saillie > 160
        assertEquals(0, audit(listOf(m), kindlings = listOf(k)).rams.single().lambedEwes)
    }

    // ---- Bilan de campagne & vagues ----
    @Test fun campaignReport_outcomesAndFertility() {
        val c = campaign("camp1", today.minusDays(220))
        val m1 = mating("m1", "e1", today.minusDays(210), campaign = "camp1")
        val m2 = mating("m2", "e2", today.minusDays(205), campaign = "camp1")
        val k1 = kindling("k1", "e1", today.minusDays(60), alive = 2, still = 1, matingId = "m1")
        val report = ReproductionPerformance.campaignReport(c, listOf(m1, m2), listOf(k1), emptyList())
        assertEquals(2, report.servedEwes)
        assertEquals(1, report.lambedEwes)
        assertEquals(50.0, report.fertilityPercent!!, 0.001)
        assertEquals(2, report.bornAlive)
        assertEquals(1, report.stillborn)
        assertEquals(2.0, report.prolificacy!!, 0.001)
        assertEquals(today.minusDays(60), report.firstKindling)
        assertEquals(today.minusDays(60), report.lastKindling)
    }

    @Test fun campaignReport_waves_groupedByMonday() {
        val c = campaign("camp1", today.minusDays(100))
        val m1 = mating("m1", "e1", today.minusDays(90), campaign = "camp1")
        val m2 = mating("m2", "e2", today.minusDays(90), campaign = "camp1")
        val nextMonday = today.plusDays((8 - today.dayOfWeek.value).toLong())
        val f1 = ReproductionAnalytics.KindlingForecast("e1", nextMonday, ReproductionAnalytics.ForecastSource.PREGNANCY_CHECK, "m1", "c1", true)
        val f2 = ReproductionAnalytics.KindlingForecast("e2", nextMonday.plusDays(2), ReproductionAnalytics.ForecastSource.MATING, "m2", null, false)
        val f3 = ReproductionAnalytics.KindlingForecast("e3", nextMonday.plusDays(7), ReproductionAnalytics.ForecastSource.MATING, null, null, false)
        val report = ReproductionPerformance.campaignReport(c, listOf(m1, m2), emptyList(), listOf(f1, f2, f3))
        assertEquals(2, report.waves.size) // e3 hors campagne → exclu
        assertEquals(nextMonday, report.waves.first().weekStart)
        assertEquals(2, report.waves.first().expected)
        assertEquals(1, report.waves.first().confirmed)
    }

    @Test fun campaignReport_empty_nullRatios() {
        val c = campaign("camp1", today.minusDays(30))
        val report = ReproductionPerformance.campaignReport(c, emptyList(), emptyList(), emptyList())
        assertNull(report.fertilityPercent)
        assertNull(report.prolificacy)
        assertNull(report.firstKindling)
        assertTrue(report.waves.isEmpty())
    }

    // ---- Garde-fou post-partum (R4, non bloquant) ----
    @Test fun matingWarning_postpartumRest_recentKindling() {
        val ewe = Animal(id = "e1", internalCode = "e1", sex = Sex.FEMALE, birthDate = today.minusYears(2), createdAt = e, updatedAt = e)
        val recent = kindling("k1", "e1", today.minusDays(30))
        val warnings = ReproductionAnalytics.matingWarnings(
            ewe = ewe, ram = ram("r1"), matingDate = today,
            existingMatings = emptyList(), checks = emptyList(), kindlings = listOf(recent),
            pedigree = mapOf("e1" to PedigreeAnimal("e1", null, null), "r1" to PedigreeAnimal("r1", null, null)),
        )
        assertTrue(warnings.any { it.kind == ReproductionAnalytics.MatingWarningKind.POSTPARTUM_REST })
    }

    @Test fun matingWarning_postpartumRest_oldKindlingAbsent() {
        val ewe = Animal(id = "e1", internalCode = "e1", sex = Sex.FEMALE, birthDate = today.minusYears(2), createdAt = e, updatedAt = e)
        val old = kindling("k1", "e1", today.minusDays(60))
        val warnings = ReproductionAnalytics.matingWarnings(
            ewe = ewe, ram = ram("r1"), matingDate = today,
            existingMatings = emptyList(), checks = emptyList(), kindlings = listOf(old),
            pedigree = mapOf("e1" to PedigreeAnimal("e1", null, null), "r1" to PedigreeAnimal("r1", null, null)),
        )
        assertFalse(warnings.any { it.kind == ReproductionAnalytics.MatingWarningKind.POSTPARTUM_REST })
    }
}