package com.ovigest.feature.growth

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT G1/G2 — exactitude du noyau : objectifs, lot, IC. :feature:growth:testDebugUnitTest */
class GrowthAnalyticsTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 12, 1)

    private fun animal(
        id: String, breed: String? = "B1", sex: Sex = Sex.FEMALE,
        life: LifeStatus = LifeStatus.ALIVE, deleted: Boolean = false,
    ) = Animal(
        id = id, internalCode = id, breedId = breed, sex = sex, lifeStatus = life,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun weighing(id: String, animal: String, date: LocalDate, kg: Double, deleted: Boolean = false) =
        Weighing(id, animal, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, if (deleted) e else null)

    private fun target(id: String, breed: String?, sex: Sex?, age: Int, kg: Double, deleted: Boolean = false) =
        GrowthTarget(id, breed, sex, age, kg, null, e, e, if (deleted) e else null)

    // ---- Appariement des objectifs (sémantique SQL du DAO) ----
    @Test fun applicableTargets_nullIsWildcard_exactMatch_deletedExcluded() {
        val targets = listOf(
            target("all", null, null, 90, 20.0),
            target("breed", "B1", null, 90, 22.0),
            target("other", "B2", null, 90, 25.0),
            target("sex", "B1", Sex.MALE, 90, 24.0),
            target("del", null, null, 90, 30.0, deleted = true),
        )
        val forEwe = GrowthAnalytics.applicableTargets(targets, "B1", Sex.FEMALE)
        assertEquals(listOf("all", "breed"), forEwe.map { it.id })
        val forUnknownBreed = GrowthAnalytics.applicableTargets(targets, null, Sex.FEMALE)
        assertEquals(listOf("all"), forUnknownBreed.map { it.id })
    }

    @Test fun commercialTarget_isHighestAgeTarget() {
        val targets = listOf(target("t30", null, null, 30, 12.0), target("t120", null, null, 120, 42.0), target("t90", null, null, 90, 30.0))
        assertEquals(42.0, GrowthAnalytics.commercialTargetKg(targets)!!, 1e-9)
        assertNull(GrowthAnalytics.commercialTargetKg(emptyList()))
    }

    // ---- Progression objectif ----
    @Test fun targetProgress_interpolatesMidpoint_andFlagsAbove10Percent() {
        val targets = listOf(target("a", null, null, 60, 20.0), target("b", null, null, 120, 40.0))
        val onTrack = GrowthAnalytics.targetProgress(90, 30.0, targets)!!
        assertEquals(30.0, onTrack.expectedWeightKg, 1e-9)
        assertEquals(0.0, onTrack.deviationPercent, 1e-9)
        assertFalse(onTrack.alert)
        val late = GrowthAnalytics.targetProgress(90, 25.0, targets)!!
        assertEquals(-16.6666667, late.deviationPercent, 1e-6)
        assertTrue(late.alert)
    }

    @Test fun targetProgress_outOfRange_orNoBirthAge_isNull() {
        val targets = listOf(target("a", null, null, 60, 20.0), target("b", null, null, 120, 40.0))
        assertNull(GrowthAnalytics.targetProgress(30, 10.0, targets))   // avant le premier objectif
        assertNull(GrowthAnalytics.targetProgress(150, 45.0, targets))  // au-delà du dernier
        assertNull(GrowthAnalytics.targetProgress(null, 30.0, targets)) // âge inconnu
        assertNull(GrowthAnalytics.targetProgress(90, null, targets))   // jamais pesé
        assertNull(GrowthAnalytics.targetProgress(90, 30.0, emptyList()))
    }

    @Test fun targetProgress_exactAge_singleTarget() {
        val targets = listOf(target("a", null, null, 90, 25.0))
        val exact = GrowthAnalytics.targetProgress(90, 25.0, targets)!!
        assertEquals(25.0, exact.expectedWeightKg, 1e-9)
        assertNull(GrowthAnalytics.targetProgress(80, 24.0, targets))
    }

    // ---- GMQ requis & médiane ----
    @Test fun requiredGmq_nominal_reached_andGuards() {
        assertEquals(0.25, GrowthAnalytics.requiredGmqKgPerDay(30.0, 45.0, 60)!!, 1e-9)
        assertEquals(0.0, GrowthAnalytics.requiredGmqKgPerDay(46.0, 45.0, 60)!!, 1e-9)
        assertNull(GrowthAnalytics.requiredGmqKgPerDay(30.0, 45.0, 0))
        assertNull(GrowthAnalytics.requiredGmqKgPerDay(30.0, 45.0, -5))
        assertNull(GrowthAnalytics.requiredGmqKgPerDay(null, 45.0, 60))
    }

    @Test fun median_oddEvenEmpty() {
        assertEquals(29.0, GrowthAnalytics.median(listOf(18.0, 28.0, 30.0, 32.0))!!, 1e-9)
        assertEquals(28.0, GrowthAnalytics.median(listOf(18.0, 28.0, 30.0))!!, 1e-9)
        assertNull(GrowthAnalytics.median(emptyList()))
    }

    // ---- Synthèse de lot ----
    private fun lotFixture(): Pair<List<Animal>, List<Weighing>> {
        val animals = listOf(animal("a1"), animal("a2"), animal("a3"), animal("a4"), animal("a5"))
        val d0 = today.minusDays(20)
        val weighings = listOf(
            weighing("w11", "a1", d0, 14.0), weighing("w12", "a1", today, 18.0), // GMQ 0.2
            weighing("w21", "a2", d0, 24.0), weighing("w22", "a2", today, 28.0), // GMQ 0.2
            weighing("w31", "a3", d0, 26.0), weighing("w32", "a3", today, 30.0), // GMQ 0.2
            weighing("w41", "a4", d0, 28.0), weighing("w42", "a4", today, 32.0), // GMQ 0.2
            // a5 : jamais pesé → stale
        )
        return animals to weighings
    }

    @Test fun lotSummary_laggardsHomogeneityStaleAndGmq() {
        val (animals, weighings) = lotFixture()
        val summary = GrowthAnalytics.lotSummary(animals, weighings, emptyList(), today)
        assertEquals(5, summary.animalCount)
        assertEquals(4, summary.weighedCount)
        assertEquals(29.0, summary.medianLatestWeightKg!!, 1e-9)
        assertEquals(0.2, summary.meanGmqKgPerDay!!, 1e-9)
        assertEquals(4, summary.gmqSample)
        assertEquals(listOf("a1"), summary.laggards.map { it.animalId }) // 18 < 0.8 × 29 = 23.2
        assertEquals(75.0, summary.inBandPercent!!, 1e-9)               // 28, 30, 32 dans ±20 % de 29
        assertEquals(listOf("a5"), summary.stale.map { it.animalId })
        assertTrue(summary.defaultTargetUsed)
        assertEquals(45.0, summary.rows.first().targetWeightKg, 1e-9)
    }

    @Test fun lotSummary_readyWithUserTarget_andSmallSampleGuard() {
        val (animals, weighings) = lotFixture()
        val targets = listOf(target("t", null, null, 120, 30.0))
        val summary = GrowthAnalytics.lotSummary(animals, weighings, targets, today)
        assertEquals(listOf("a4", "a3"), summary.ready.map { it.animalId }) // 32 et 30 ≥ 30
        assertFalse(summary.defaultTargetUsed)
        // Échantillon réduit : pas de retardataires ni d'homogénéité inventés.
        val small = GrowthAnalytics.lotSummary(animals.take(2), weighings, emptyList(), today)
        assertTrue(small.laggards.isEmpty())
        assertNull(small.inBandPercent)
    }

    @Test fun lotSummary_staleBeyond30Days_andDeletedExcluded() {
        val animals = listOf(animal("a1"), animal("dead", life = LifeStatus.DEAD), animal("del", deleted = true))
        val weighings = listOf(weighing("w", "a1", today.minusDays(31), 20.0))
        val summary = GrowthAnalytics.lotSummary(animals, weighings, emptyList(), today)
        assertEquals(1, summary.animalCount)
        assertEquals(listOf("a1"), summary.stale.map { it.animalId })
    }

    // ---- IC par lot ----
    private fun feedstuff(id: String, dm: Double) =
        Feedstuff(id, id, FeedCategory.ENERGY, dm, 13.0, 11.0, createdAt = e, updatedAt = e)

    private fun stock(id: String, feed: String) =
        FeedStock(id, feed, null, 100.0, null, null, e, e, null)

    private fun distribution(id: String, stockId: String?, date: LocalDate, kg: Double) =
        FeedDistribution(id, null, stockId, "lot1", null, date, kg, null, e, e, null)

    @Test fun lotFcr_nominal_withCoverage_andGuards() {
        val d0 = today.minusDays(20)
        val weighings = listOf(
            weighing("w11", "a1", d0, 20.0), weighing("w12", "a1", today, 30.0), // +10
            weighing("w21", "a2", d0, 30.0), weighing("w22", "a2", today, 34.0), // +4
        )
        val distributions = listOf(
            distribution("d1", "s1", today.minusDays(10), 70.0), // 70 × 89 % = 62.3 MS
            distribution("d2", null, today.minusDays(5), 10.0),  // non traçable
            distribution("d3", "s1", today.minusDays(40), 99.0), // hors fenêtre
        )
        val fcr = GrowthAnalytics.lotFeedConversion(
            weighings, distributions, listOf(stock("s1", "f1")), listOf(feedstuff("f1", 89.0)),
        )!!
        assertEquals(62.3, fcr.dryMatterKg, 1e-9)
        assertEquals(14.0, fcr.gainKg!!, 1e-9)
        assertEquals(62.3 / 14.0, fcr.ratio!!, 1e-9)
        assertEquals(1, fcr.tracedDistributions)
        assertEquals(2, fcr.totalDistributions)
        assertEquals(2, fcr.animalSample)
        assertEquals(d0, fcr.from)
        assertEquals(today, fcr.to)
    }

    @Test fun lotFcr_negativeGain_ratioNull_butLossReported() {
        val d0 = today.minusDays(20)
        val weighings = listOf(weighing("w1", "a1", d0, 30.0), weighing("w2", "a1", today, 28.0))
        val fcr = GrowthAnalytics.lotFeedConversion(
            weighings, listOf(distribution("d", "s1", today.minusDays(5), 50.0)),
            listOf(stock("s1", "f1")), listOf(feedstuff("f1", 89.0)),
        )!!
        assertEquals(-2.0, fcr.gainKg!!, 1e-9)
        assertNull(fcr.ratio)
    }

    @Test fun lotFcr_insufficientWeighings_orNoDistribution_isNull() {
        val single = listOf(weighing("w", "a1", today, 30.0))
        assertNull(GrowthAnalytics.lotFeedConversion(single, emptyList(), emptyList(), emptyList()))
        val two = listOf(weighing("w1", "a1", today.minusDays(20), 20.0), weighing("w2", "a1", today, 30.0))
        assertNull(GrowthAnalytics.lotFeedConversion(two, emptyList(), emptyList(), emptyList()))
    }
}