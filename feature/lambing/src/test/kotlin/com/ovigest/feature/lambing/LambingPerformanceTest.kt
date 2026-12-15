package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.zootech.DateRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT L5 — tests JVM du noyau pur LambingPerformance (pattern LambingAnalyticsTest).
 * Aucune donnée inventée : dénominateurs nuls → null, cohortes honnêtes, suppressions exclues.
 */
class LambingPerformanceTest {

    private val epoch: Instant = Instant.parse("2026-01-01T00:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 6, 1)

    private fun kindling(
        id: String,
        mother: String,
        date: LocalDate,
        bornAlive: Int,
        stillborn: Int = 0,
        ease: KindlingEase = KindlingEase.NORMAL,
        deleted: Boolean = false,
    ) = Kindling(
        id = id, motherId = mother, kindlingDate = date, ease = ease,
        bornAliveCount = bornAlive, stillbornCount = stillborn,
        createdAt = epoch, updatedAt = epoch, deletedAt = if (deleted) epoch else null,
    )

    private fun lamb(
        id: String,
        kindlingId: String,
        weaning: LocalDate? = null,
        weanKg: Double? = null,
        death: LocalDate? = null,
        cause: String? = null,
        outcome: LambOutcome = LambOutcome.LIVE,
        birthKg: Double? = null,
        deleted: Boolean = false,
    ) = LambBirth(
        id = id, kindlingId = kindlingId, animalId = "a-$id", sex = Sex.UNKNOWN,
        outcome = outcome, birthWeightKg = birthKg, weightKind = WeightKind.MEASURED,
        vitality = null, colostrumReceived = null, adoption = false, fosterMotherId = null,
        artificialRearing = false, weaningDate = weaning, weaningWeightKg = weanKg,
        deathDate = death, deathCause = cause, notes = null,
        createdAt = epoch, updatedAt = epoch, deletedAt = if (deleted) epoch else null,
    )

    private fun group(lambs: List<LambBirth>): Map<String, List<LambBirth>> =
        lambs.filter { it.deletedAt == null }.groupBy { it.kindlingId }

    private fun mothers(
        kindlings: List<Kindling>,
        lambs: List<LambBirth>,
        alive: Set<String> = setOf("m1", "m2", "m3"),
        sort: MotherSort = MotherSort.WEANED,
        range: DateRange? = null,
        targetAge: Int = LambingPerformance.DEFAULT_WEANING_AGE_DAYS,
    ) = LambingPerformance.mothers(kindlings, group(lambs), alive, today, targetAge, range, sort)

    // ==================== Performance maternelle ====================

    @Test
    fun mothers_totalsAndProlificacy() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 2)
        val lambs = listOf(
            lamb("l1", "k1", weaning = LocalDate.of(2026, 4, 1), weanKg = 12.0),
            lamb("l2", "k1", weaning = LocalDate.of(2026, 4, 1), weanKg = 13.0),
        )
        val m = mothers(listOf(k), lambs).single()
        assertEquals(2, m.weanedCount)
        assertEquals(25.0, m.totalWeanedKg!!, 1e-9)
        assertEquals(25.0, m.weanedKgPerKindling!!, 1e-9)
        assertEquals(2.0, m.prolificacy!!, 1e-9)
        assertEquals(100.0, m.weaningRatePercent!!, 1e-9)
        assertEquals(90.0, m.meanWeaningAgeDays!!, 1e-9)
        assertFalse(m.review)
    }

    @Test
    fun mothers_unweighedWeaning_kgNull() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 1)
        val m = mothers(listOf(k), listOf(lamb("l1", "k1", weaning = LocalDate.of(2026, 4, 1)))).single()
        assertEquals(1, m.weanedCount)
        assertNull(m.totalWeanedKg)
        assertNull(m.weanedKgPerKindling)
    }

    @Test
    fun mothers_weaningRate_onlyMatureCohort() {
        val old = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 2)
        val recent = kindling("k2", "m1", LocalDate.of(2026, 5, 20), bornAlive = 2)
        val lambs = listOf(
            lamb("l1", "k1", weaning = LocalDate.of(2026, 4, 1)),
            lamb("l2", "k1"),
            lamb("l3", "k2"),
            lamb("l4", "k2"),
        )
        val m = mothers(listOf(old, recent), lambs).single()
        assertEquals(1, m.matureKindlingCount)
        assertEquals(50.0, m.weaningRatePercent!!, 1e-9)
    }

    @Test
    fun mothers_reviewFlag_thresholdsAndAlive() {
        // Prolificité 0,5 < 1,0 sur 2 agnelages → à examiner (vivante).
        val k1 = kindling("k1", "m1", LocalDate.of(2025, 1, 1), bornAlive = 1)
        val k2 = kindling("k2", "m1", LocalDate.of(2025, 9, 1), bornAlive = 0)
        assertTrue(mothers(listOf(k1, k2), emptyList()).single().review)
        // Même profil mais brebis sortie du troupeau → jamais de signal.
        assertFalse(mothers(listOf(k1, k2), emptyList(), alive = emptySet()).single().review)
        // Un seul agnelage → pas de signal (historique insuffisant).
        assertFalse(mothers(listOf(k1), emptyList()).single().review)
    }

    @Test
    fun mothers_sort_nullsLast() {
        val kA = kindling("kA", "m1", LocalDate.of(2026, 1, 1), bornAlive = 2)
        val kB = kindling("kB", "m2", LocalDate.of(2026, 1, 1), bornAlive = 1)
        val lambs = listOf(
            lamb("l1", "kA", weaning = LocalDate.of(2026, 4, 1)),
            lamb("l2", "kA", weaning = LocalDate.of(2026, 4, 1)),
            lamb("l3", "kB", weaning = LocalDate.of(2026, 4, 1), weanKg = 30.0),
        )
        val byWeaned = mothers(listOf(kA, kB), lambs, sort = MotherSort.WEANED)
        assertEquals("m1", byWeaned.first().motherId)
        val byKg = mothers(listOf(kA, kB), lambs, sort = MotherSort.WEANED_KG)
        assertEquals("m2", byKg.first().motherId)
        assertNull(byKg.last().totalWeanedKg)
    }

    @Test
    fun mothers_rangeFilter_andDeletedExcluded() {
        val inRange = kindling("k1", "m1", LocalDate.of(2026, 6, 5), bornAlive = 1)
        val out = kindling("k2", "m1", LocalDate.of(2026, 5, 1), bornAlive = 5)
        val deleted = kindling("k3", "m2", LocalDate.of(2026, 6, 6), bornAlive = 9, deleted = true)
        val range = DateRange(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15))
        val result = mothers(listOf(inRange, out, deleted), emptyList(), range = range)
        assertEquals(1, result.size)
        assertEquals(1, result.single().kindlingCount)
        assertEquals(1, result.single().bornAlive)
    }

    @Test
    fun mothers_meanLambingInterval() {
        val k1 = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 1)
        val k2 = kindling("k2", "m1", LocalDate.of(2026, 8, 29), bornAlive = 1)
        val m = mothers(listOf(k1, k2), emptyList()).single()
        assertEquals(240.0, m.meanLambingIntervalDays!!, 1e-9)
    }

    @Test
    fun mothers_neonatalMortality_zeroDenominatorNull() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 0, stillborn = 1)
        val m = mothers(listOf(k), emptyList()).single()
        assertNull(m.neonatalMortalityPercent)
        assertNull(m.prolificacy?.takeIf { false }) // prolificité 0/1 = 0.0, calculable
        assertEquals(0.0, m.prolificacy!!, 1e-9)
    }

    // ==================== Échéancier de sevrage ====================

    @Test
    fun weaningPlan_statuses() {
        val kOver = kindling("k1", "m1", LocalDate.of(2026, 3, 1), bornAlive = 1)   // 92 j
        val kSoon = kindling("k2", "m1", LocalDate.of(2026, 3, 10), bornAlive = 1)  // 83 j → cible dans 7 j
        val kGrow = kindling("k3", "m1", LocalDate.of(2026, 5, 1), bornAlive = 1)   // 31 j
        val lambs = listOf(lamb("l1", "k1"), lamb("l2", "k2"), lamb("l3", "k3"))
        val plan = LambingPerformance.weaningPlan(
            listOf(kOver, kSoon, kGrow), group(lambs), today,
            LambingPerformance.DEFAULT_WEANING_AGE_DAYS,
        )
        assertEquals(listOf("k1", "k2", "k3"), plan.map { it.kindlingId })
        assertEquals(WeaningStatus.OVERDUE, plan[0].rows.single().status)
        assertEquals(WeaningStatus.DUE_SOON, plan[1].rows.single().status)
        assertEquals(WeaningStatus.GROWING, plan[2].rows.single().status)
        val counts = LambingPerformance.weaningCounts(plan)
        assertEquals(1, counts.overdue)
        assertEquals(1, counts.dueSoon)
        assertEquals(1, counts.growing)
        assertEquals(3, counts.total)
    }

    @Test
    fun weaningPlan_excludesWeanedDeadDeletedNonLive() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 3, 1), bornAlive = 4)
        val lambs = listOf(
            lamb("l1", "k1", weaning = LocalDate.of(2026, 5, 30)),
            lamb("l2", "k1", death = LocalDate.of(2026, 3, 5)),
            lamb("l3", "k1", outcome = LambOutcome.STILLBORN),
            lamb("l4", "k1", deleted = true),
            lamb("l5", "k1"),
        )
        val plan = LambingPerformance.weaningPlan(listOf(k), group(lambs), today, 90)
        assertEquals(listOf("l5"), plan.single().rows.map { it.lambId })
    }

    @Test
    fun weaningPlan_indicativeWeight_andCustomTarget() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 4, 2), bornAlive = 1) // 60 j aujourd'hui
        val lambs = listOf(lamb("l1", "k1", birthKg = 4.0))
        val plan90 = LambingPerformance.weaningPlan(listOf(k), group(lambs), today, 90)
        val row = plan90.single().rows.single()
        assertEquals(11.2, row.indicativeTargetWeightKg!!, 1e-9)
        assertEquals(WeaningStatus.GROWING, row.status)
        val plan60 = LambingPerformance.weaningPlan(listOf(k), group(lambs), today, 60)
        assertEquals(WeaningStatus.OVERDUE, plan60.single().rows.single().status)
    }

    // ==================== Analyse des pertes ====================

    @Test
    fun losses_causePareto_normalizationAndUnknownLast() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 3)
        val lambs = listOf(
            lamb("l1", "k1", death = LocalDate.of(2026, 1, 4), cause = "Entérite"),
            lamb("l2", "k1", death = LocalDate.of(2026, 1, 20), cause = "entérite  "),
            lamb("l3", "k1", death = LocalDate.of(2026, 1, 3), cause = null),
        )
        val summary = LambingPerformance.losses(listOf(k), group(lambs), null)
        assertEquals(2, summary.neonatalDeaths)
        assertEquals(1, summary.lateDeaths)
        assertEquals(3, summary.totalDeaths)
        assertEquals(1, summary.unknownCauseDeaths)
        assertEquals(2, summary.causes.size)
        assertEquals("Entérite", summary.causes[0].label)
        assertEquals(2, summary.causes[0].count)
        assertEquals(1, summary.causes[0].neonatalCount)
        assertEquals("", summary.causes[1].label) // « non renseignée » toujours en dernier
        assertEquals(200.0 / 3.0, summary.neonatalMortalityPercent!!, 1e-9)
    }

    @Test
    fun losses_negativeIntervalExcluded_andDeletedExcluded() {
        val k = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 2)
        val lambs = listOf(
            lamb("l1", "k1", death = LocalDate.of(2025, 12, 30)), // avant naissance : ignoré
            lamb("l2", "k1", death = LocalDate.of(2026, 1, 2), deleted = true),
        )
        val summary = LambingPerformance.losses(listOf(k), group(lambs), null)
        assertEquals(0, summary.totalDeaths)
        assertNull(summary.neonatalMortalityPercent?.takeIf { summary.bornAlive == 0 })
        assertEquals(0.0, summary.neonatalMortalityPercent!!, 1e-9) // 0/2 = 0 %, calculable
        assertTrue(summary.causes.isEmpty())
    }

    @Test
    fun losses_byEase() {
        val normal = kindling("k1", "m1", LocalDate.of(2026, 1, 1), bornAlive = 2)
        val dystocia = kindling("k2", "m2", LocalDate.of(2026, 1, 2), bornAlive = 2, ease = KindlingEase.DYSTOCIA)
        val lambs = listOf(
            lamb("l1", "k2", death = LocalDate.of(2026, 1, 5)),
            lamb("l2", "k2"),
        )
        val summary = LambingPerformance.losses(listOf(normal, dystocia), group(lambs), null)
        assertEquals(2, summary.byEase.size)
        val d = summary.byEase.first { it.ease == KindlingEase.DYSTOCIA }
        assertEquals(1, d.neonatalDeaths)
        assertEquals(50.0, d.neonatalMortalityPercent!!, 1e-9)
        val n = summary.byEase.first { it.ease == KindlingEase.NORMAL }
        assertEquals(0.0, n.neonatalMortalityPercent!!, 1e-9)
    }

    @Test
    fun losses_emptySelection_allNull() {
        val summary = LambingPerformance.losses(emptyList(), emptyMap(), null)
        assertEquals(0, summary.bornAlive)
        assertEquals(0, summary.totalDeaths)
        assertNull(summary.neonatalMortalityPercent)
        assertTrue(summary.causes.isEmpty())
        assertTrue(summary.byEase.isEmpty())
    }

    @Test
    fun losses_rangeFilter() {
        val inRange = kindling("k1", "m1", LocalDate.of(2026, 6, 5), bornAlive = 1)
        val out = kindling("k2", "m1", LocalDate.of(2026, 5, 1), bornAlive = 5)
        val lambs = listOf(lamb("l1", "k2", death = LocalDate.of(2026, 5, 3)))
        val range = DateRange(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15))
        val summary = LambingPerformance.losses(listOf(inRange, out), group(lambs), range)
        assertEquals(1, summary.bornAlive)
        assertEquals(0, summary.totalDeaths)
    }
}