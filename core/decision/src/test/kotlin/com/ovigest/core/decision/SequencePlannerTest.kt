package com.ovigest.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * LOT COPILOT TRANSVERSAL — tests JVM purs de l'ordonnancement (déterministes).
 * Couvre : dates de base, prérequis + propagation, reports/réalisées/ignorées,
 * bucket « à planifier » sans date inventée, charges, stabilité du trackingKey.
 */
class SequencePlannerTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 18)

    private fun rec(
        kind: ActionKind,
        horizon: DecisionHorizon = DecisionHorizon.SHORT_TERM,
        priority: DecisionPriority = DecisionPriority.MEDIUM,
        animals: List<String> = emptyList(),
        lot: String? = null,
        due: LocalDate? = null,
    ) = Recommendation(
        kind = kind, horizon = horizon, priority = priority, domain = DecisionDomain.HEALTH,
        animalIds = animals, lotId = lot, dueDate = due,
        evidence = EvidenceLevel.ESTABLISHED, sourceIds = emptyList(),
    )

    private fun kpis() = HerdKpis(
        aliveCount = 10, fertilityPercent = null, prolificacy = null, neonatalMortalityPercent = null,
        meanInbreedingPercent = null, pedigreeCompletenessPercent = null, agedEwePercent = null,
        margin90 = null, feedSharePercent90 = null, commercialReady30 = 0, commercialReady60 = 0,
        keepCount = 0, watchCount = 0, cullCount = 0, meanCoveragePercent = null,
    )

    private fun report(recs: List<Recommendation>) = DecisionReport(
        today = today, evaluations = emptyList(), recommendations = recs,
        kpis = kpis(), herdGapKeys = emptyList(), currency = "TND",
    )

    @Test
    fun shortTermWithoutDueDateIsScheduledToday() {
        val seq = SequencePlanner.plan(report(listOf(rec(ActionKind.PARASITE_WATCH))))
        assertEquals(today, seq.days.single().date)
        assertTrue(seq.unscheduled.isEmpty())
    }

    @Test
    fun mediumTermWithoutDueDateStaysUnscheduled() {
        val seq = SequencePlanner.plan(report(listOf(rec(ActionKind.FERTILITY_REVIEW, horizon = DecisionHorizon.MEDIUM_TERM))))
        assertTrue(seq.days.isEmpty())
        assertEquals(1, seq.unscheduled.size)
    }

    @Test
    fun prerequisiteShiftsDependentAction() {
        val check = rec(ActionKind.PREGNANCY_CHECK_DUE, animals = listOf("e1"), due = today.plusDays(10))
        val kindling = rec(ActionKind.KINDLING_ESTIMATED, animals = listOf("e1"), due = today.plusDays(5))
        val seq = SequencePlanner.plan(report(listOf(check, kindling)))
        val node = seq.days.flatMap { it.nodes }.single { it.recommendation.kind == ActionKind.KINDLING_ESTIMATED }
        assertTrue(node.shifted)
        assertEquals(today.plusDays(10), node.effectiveDate)
        assertEquals(1, node.waitingOn.size)
        assertEquals(1, seq.shiftedCount)
    }

    @Test
    fun donePrerequisiteDoesNotShift() {
        val check = rec(ActionKind.PREGNANCY_CHECK_DUE, animals = listOf("e1"), due = today.plusDays(10))
        val kindling = rec(ActionKind.KINDLING_ESTIMATED, animals = listOf("e1"), due = today.plusDays(5))
        val seq = SequencePlanner.plan(
            report(listOf(check, kindling)),
            mapOf(check.trackingKey to SequenceOverride(done = true)),
        )
        val node = seq.days.flatMap { it.nodes }.single { it.recommendation.kind == ActionKind.KINDLING_ESTIMATED }
        assertFalse(node.shifted)
        assertEquals(today.plusDays(5), node.effectiveDate)
        assertTrue(node.waitingOn.isEmpty())
    }

    @Test
    fun noOverlapMeansNoEdge() {
        val check = rec(ActionKind.PREGNANCY_CHECK_DUE, animals = listOf("e2"), due = today.plusDays(10))
        val kindling = rec(ActionKind.KINDLING_ESTIMATED, animals = listOf("e1"), due = today.plusDays(5))
        val seq = SequencePlanner.plan(report(listOf(check, kindling)))
        val node = seq.days.flatMap { it.nodes }.single { it.recommendation.kind == ActionKind.KINDLING_ESTIMATED }
        assertFalse(node.shifted)
        assertTrue(node.dependsOn.isEmpty())
    }

    @Test
    fun excludedOverrideRemovesNode() {
        val r = rec(ActionKind.PARASITE_WATCH)
        val seq = SequencePlanner.plan(report(listOf(r)), mapOf(r.trackingKey to SequenceOverride(excluded = true)))
        assertTrue(seq.days.isEmpty())
        assertTrue(seq.unscheduled.isEmpty())
        assertEquals(0, seq.totalMinutes)
    }

    @Test
    fun postponedOverrideReschedules() {
        val r = rec(ActionKind.VACCINE_DUE, due = today)
        val until = today.plusDays(14)
        val seq = SequencePlanner.plan(report(listOf(r)), mapOf(r.trackingKey to SequenceOverride(scheduledDate = until)))
        val node = seq.days.single().nodes.single()
        assertTrue(node.postponed)
        assertEquals(until, node.effectiveDate)
    }

    @Test
    fun overdueFlagAndPriorityKeys() {
        val r = rec(ActionKind.VACCINE_OVERDUE, horizon = DecisionHorizon.IMMEDIATE, priority = DecisionPriority.HIGH, due = today.minusDays(2))
        val seq = SequencePlanner.plan(report(listOf(r)))
        val node = seq.days.single().nodes.single()
        assertTrue(node.overdue)
        assertTrue(node.trackingKey in seq.priorityKeys)
    }

    @Test
    fun doneNodesExcludedFromWorkload() {
        val r = rec(ActionKind.WEIGHING_STALE)
        val minutes = ActionCatalog.estimatedMinutesFor(r.kind)
        val seq = SequencePlanner.plan(report(listOf(r)), mapOf(r.trackingKey to SequenceOverride(done = true)))
        assertEquals(0, seq.totalMinutes)
        assertEquals(0, seq.days.single().totalMinutes)
        assertTrue(minutes > 0)
    }

    @Test
    fun trackingKeyStableAcrossDueDateDrift() {
        val a = rec(ActionKind.VACCINE_DUE, animals = listOf("x", "y"), due = today)
        val b = rec(ActionKind.VACCINE_DUE, animals = listOf("y", "x"), due = today.plusDays(3))
        assertEquals(a.trackingKey, b.trackingKey)
    }

    @Test
    fun globalFeedPricePrerequisiteAppliesToOrder() {
        val prices = rec(ActionKind.DATA_FEED_PRICES, horizon = DecisionHorizon.MEDIUM_TERM)
        val order = rec(ActionKind.STOCK_ORDER, lot = "feed1", due = today.plusDays(2))
        val seq = SequencePlanner.plan(report(listOf(prices, order)))
        val node = seq.days.flatMap { it.nodes }.single { it.recommendation.kind == ActionKind.STOCK_ORDER }
        // Le prérequis sans date ne contraint pas la date (aucune date inventée),
        // mais la dépendance est affichée (attente).
        assertEquals(1, node.dependsOn.size)
        assertEquals(1, node.waitingOn.size)
        assertFalse(node.shifted)
    }
}