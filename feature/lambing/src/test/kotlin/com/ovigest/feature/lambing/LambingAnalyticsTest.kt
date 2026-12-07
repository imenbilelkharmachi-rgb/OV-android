package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.BirthType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Lot 3 — filtres, indicateurs, performance par bélier, bilan de portée. */
class LambingAnalyticsTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun kindling(
        id: String,
        date: LocalDate,
        mother: String = "m1",
        father: String? = null,
        alive: Int = 1,
        still: Int = 0,
        deleted: Boolean = false,
    ) = Kindling(
        id, mother, father, null, date, KindlingEase.NORMAL, BirthType.SINGLE,
        alive, still, 0, null, e, e, if (deleted) e else null,
    )

    private fun lamb(
        id: String,
        kindlingId: String,
        outcome: LambOutcome = LambOutcome.LIVE,
        birthWeight: Double? = null,
        weaning: LocalDate? = null,
        weaningWeight: Double? = null,
        death: LocalDate? = null,
        deleted: Boolean = false,
    ) = LambBirth(
        id = id, kindlingId = kindlingId, outcome = outcome, birthWeightKg = birthWeight,
        weaningDate = weaning, weaningWeightKg = weaningWeight, deathDate = death,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    // ---- Périodes ----
    @Test fun range_allIsNull_othersAreInclusive() {
        assertNull(LambingAnalytics.range(LambingPeriod.ALL, today))
        assertEquals(today.withDayOfMonth(1), LambingAnalytics.range(LambingPeriod.MONTH, today)?.from)
        assertEquals(today.minusDays(29), LambingAnalytics.range(LambingPeriod.DAYS30, today)?.from)
        assertEquals(today.withDayOfYear(1), LambingAnalytics.range(LambingPeriod.YEAR, today)?.from)
    }

    // ---- Filtres ----
    @Test fun filter_periodMotherFatherAndDeleted() {
        val kindlings = listOf(
            kindling("k1", today, mother = "m1", father = "r1"),
            kindling("k2", today.minusDays(400), mother = "m1", father = "r1"),
            kindling("k3", today, mother = "m2", father = "r2"),
            kindling("k4", today, deleted = true),
        )
        val all = LambingAnalytics.applyFilter(kindlings, emptyMap(), LambingFilter(), today)
        assertEquals(listOf("k1", "k3", "k2"), all.map { it.id })

        val year = LambingAnalytics.applyFilter(kindlings, emptyMap(), LambingFilter(period = LambingPeriod.YEAR), today)
        assertEquals(listOf("k1", "k3"), year.map { it.id })

        val sire = LambingAnalytics.applyFilter(kindlings, emptyMap(), LambingFilter(fatherId = "r2"), today)
        assertEquals(listOf("k3"), sire.map { it.id })

        val dam = LambingAnalytics.applyFilter(kindlings, emptyMap(), LambingFilter(motherId = "m1"), today)
        assertEquals(listOf("k1", "k2"), dam.map { it.id })
    }

    @Test fun filter_issue() {
        val kindlings = listOf(
            kindling("live", today, alive = 2),
            kindling("still", today, alive = 1, still = 1),
            kindling("death", today, alive = 1),
        )
        val lambs = mapOf(
            "live" to listOf(lamb("l1", "live"), lamb("l2", "live")),
            "still" to listOf(lamb("l3", "still")),
            "death" to listOf(lamb("l4", "death", death = today.plusDays(3))),
        )
        assertEquals(
            listOf("live"),
            LambingAnalytics.applyFilter(kindlings, lambs, LambingFilter(issue = LambingIssueFilter.ALL_LIVE), today).map { it.id },
        )
        assertEquals(
            listOf("still"),
            LambingAnalytics.applyFilter(kindlings, lambs, LambingFilter(issue = LambingIssueFilter.HAS_STILLBORN), today).map { it.id },
        )
        assertEquals(
            listOf("death"),
            LambingAnalytics.applyFilter(kindlings, lambs, LambingFilter(issue = LambingIssueFilter.HAS_NEONATAL_DEATH), today).map { it.id },
        )
    }

    // ---- Indicateurs ----
    @Test fun kpis_exact_andHonestNulls() {
        val kindlings = listOf(
            kindling("k1", today, alive = 2),
            kindling("k2", today, alive = 1, still = 1),
        )
        val lambs = mapOf(
            "k1" to listOf(
                lamb("l1", "k1", death = today.plusDays(3)),
                lamb("l2", "k1", weaning = today.plusDays(60), weaningWeight = 16.0),
            ),
            "k2" to listOf(lamb("l3", "k2", death = today.plusDays(20))),
        )
        val kpis = LambingAnalytics.summarize(kindlings, lambs)
        assertEquals(2, kpis.kindlingCount)
        assertEquals(3, kpis.bornAlive)
        assertEquals(1, kpis.stillborn)
        assertEquals(1.5, kpis.prolificacy!!, 1e-9)
        assertEquals(1, kpis.neonatalDeaths)
        assertEquals(33.3333333, kpis.neonatalMortalityPercent!!, 1e-6)
        assertEquals(1, kpis.weanedCount)
        assertEquals(60.0, kpis.meanWeaningAgeDays!!, 1e-9)
    }

    @Test fun kpis_empty_nullPercentages() {
        val kpis = LambingAnalytics.summarize(emptyList(), emptyMap())
        assertEquals(0, kpis.kindlingCount)
        assertNull(kpis.prolificacy)
        assertNull(kpis.neonatalMortalityPercent)
        assertNull(kpis.meanWeaningAgeDays)
    }

    @Test fun neonatalWindow_isZeroToSevenDays() {
        val birth = today
        assertTrue(LambingAnalytics.isNeonatalDeath(lamb("a", "k", death = birth), birth))
        assertTrue(LambingAnalytics.isNeonatalDeath(lamb("b", "k", death = birth.plusDays(7)), birth))
        assertTrue(!LambingAnalytics.isNeonatalDeath(lamb("c", "k", death = birth.plusDays(8)), birth))
        assertTrue(!LambingAnalytics.isNeonatalDeath(lamb("d", "k", death = birth.minusDays(1)), birth))
        assertTrue(!LambingAnalytics.isNeonatalDeath(lamb("e", "k", outcome = LambOutcome.STILLBORN, death = birth), birth))
        assertTrue(!LambingAnalytics.isNeonatalDeath(lamb("f", "k"), birth))
    }

    // ---- Béliers ----
    @Test fun sirePerformance_groupedAndRanked_unknownSireExcluded() {
        val kindlings = listOf(
            kindling("k1", today, father = "r1", alive = 2),
            kindling("k2", today, mother = "m2", father = "r1", alive = 1),
            kindling("k3", today, mother = "m3", father = "r2", alive = 1),
            kindling("k4", today, mother = "m4", father = null, alive = 5),
        )
        val lambs = mapOf(
            "k1" to listOf(lamb("l1", "k1"), lamb("l2", "k1", death = today.plusDays(2))),
        )
        val sires = LambingAnalytics.sirePerformance(kindlings, lambs)
        assertEquals(listOf("r1", "r2"), sires.map { it.sireId })
        assertEquals(2, sires.first().kindlingCount)
        assertEquals(3, sires.first().bornAlive)
        assertEquals(1.5, sires.first().prolificacy!!, 1e-9)
        assertEquals(1, sires.first().neonatalDeaths)
        assertEquals(33.3333333, sires.first().neonatalMortalityPercent!!, 1e-6)
    }

    @Test fun sirePerformance_limitApplied() {
        val kindlings = (1..8).map { kindling("k$it", today, mother = "m$it", father = "r$it", alive = it) }
        assertEquals(5, LambingAnalytics.sirePerformance(kindlings, emptyMap()).size)
        assertEquals(2, LambingAnalytics.sirePerformance(kindlings, emptyMap(), limit = 2).size)
    }

    // ---- Portée ----
    @Test fun litterStats_meansAndCounts() {
        val k = kindling("k1", today, alive = 2)
        val lambs = listOf(
            lamb("l1", "k1", birthWeight = 3.0, weaning = today.plusDays(60), weaningWeight = 15.0),
            lamb("l2", "k1", birthWeight = 4.0, death = today.plusDays(2)),
            lamb("l3", "k1", outcome = LambOutcome.STILLBORN, birthWeight = 2.0),
            lamb("l4", "other", birthWeight = 9.0),
        )
        val stats = LambingAnalytics.litterStats(k, lambs)
        assertEquals(2, stats.liveCount)
        assertEquals(1, stats.weanedCount)
        assertEquals(1, stats.neonatalDeaths)
        assertEquals(50.0, stats.neonatalMortalityPercent!!, 1e-9)
        assertEquals(3.0, stats.meanBirthWeightKg!!, 1e-9) // (3+4+2)/3, portée uniquement
        assertEquals(15.0, stats.meanWeaningWeightKg!!, 1e-9)
        assertEquals(60.0, stats.meanWeaningAgeDays!!, 1e-9)
    }

    @Test fun litterStats_empty_isNullMeans() {
        val stats = LambingAnalytics.litterStats(kindling("k", today), emptyList())
        assertEquals(0, stats.liveCount)
        assertNull(stats.meanBirthWeightKg)
        assertNull(stats.meanWeaningWeightKg)
        assertNull(stats.neonatalMortalityPercent)
    }
}