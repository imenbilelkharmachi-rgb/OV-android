package com.ovigest.core.copilot

import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.HerdKpis
import com.ovigest.core.decision.Recommendation
import com.ovigest.core.decision.trackingKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** LOT COPILOT TRANSVERSAL — politique de déclenchement (pure, déterministe). */
class CopilotTriggerPolicyTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 18)

    private fun rec(
        kind: ActionKind = ActionKind.VACCINE_OVERDUE,
        priority: DecisionPriority = DecisionPriority.HIGH,
        horizon: DecisionHorizon = DecisionHorizon.IMMEDIATE,
        planned: Boolean = false,
        animals: List<String> = listOf("a1"),
    ) = Recommendation(
        kind = kind, horizon = horizon, priority = priority, domain = DecisionDomain.HEALTH,
        animalIds = animals, evidence = EvidenceLevel.ESTABLISHED, sourceIds = emptyList(),
        alreadyPlanned = planned,
    )

    private fun kpis(alive: Int = 10, margin: Double? = null) = HerdKpis(
        aliveCount = alive, fertilityPercent = null, prolificacy = null, neonatalMortalityPercent = null,
        meanInbreedingPercent = null, pedigreeCompletenessPercent = null, agedEwePercent = null,
        margin90 = margin, feedSharePercent90 = null, commercialReady30 = 0, commercialReady60 = 0,
        keepCount = 0, watchCount = 0, cullCount = 0, meanCoveragePercent = null,
    )

    private fun report(recs: List<Recommendation>, alive: Int = 10, margin: Double? = null) = DecisionReport(
        today = today, evaluations = emptyList(), recommendations = recs,
        kpis = kpis(alive, margin), herdGapKeys = emptyList(), currency = "TND",
    )

    @Test
    fun relevanceRules() {
        assertTrue(CopilotTriggerPolicy.isRelevant(rec()))
        assertTrue(CopilotTriggerPolicy.isRelevant(rec(priority = DecisionPriority.CRITICAL)))
        assertTrue(CopilotTriggerPolicy.isRelevant(rec(priority = DecisionPriority.LOW, horizon = DecisionHorizon.IMMEDIATE)))
        assertFalse(CopilotTriggerPolicy.isRelevant(rec(priority = DecisionPriority.MEDIUM, horizon = DecisionHorizon.MEDIUM_TERM)))
        assertFalse(CopilotTriggerPolicy.isRelevant(rec(planned = true)))
    }

    @Test
    fun suppressionRules() {
        val base = CopilotDecision(
            trackingKey = "k", kindName = "VACCINE_OVERDUE", horizonName = "IMMEDIATE",
            priorityName = "HIGH", domainName = "HEALTH", evidenceName = "ESTABLISHED",
            status = CopilotDecisionStatus.IGNORED, updatedAtEpochMillis = 0L,
        )
        assertTrue(CopilotTriggerPolicy.isSuppressed(base, today))
        assertTrue(CopilotTriggerPolicy.isSuppressed(base.copy(status = CopilotDecisionStatus.DONE), today))
        assertTrue(CopilotTriggerPolicy.isSuppressed(base.copy(status = CopilotDecisionStatus.POSTPONED, snoozeUntilEpochDay = today.plusDays(3).toEpochDay()), today))
        assertFalse(CopilotTriggerPolicy.isSuppressed(base.copy(status = CopilotDecisionStatus.POSTPONED, snoozeUntilEpochDay = today.toEpochDay()), today))
        assertFalse(CopilotTriggerPolicy.isSuppressed(base.copy(status = CopilotDecisionStatus.PLANNED), today))
        assertFalse(CopilotTriggerPolicy.isSuppressed(null, today))
    }

    @Test
    fun seenAndDecidedKeysAreNeverNew() {
        val r = rec()
        val key = r.trackingKey
        assertFalse(CopilotTriggerPolicy.isNew(r, key, CopilotPersistedState(seenKeys = listOf(key))))
        val decided = CopilotPersistedState(
            decisions = mapOf(
                key to CopilotDecision(
                    trackingKey = key, kindName = r.kind.name, horizonName = r.horizon.name,
                    priorityName = r.priority.name, domainName = r.domain.name, evidenceName = r.evidence.name,
                    status = CopilotDecisionStatus.VALIDATED, updatedAtEpochMillis = 0L,
                ),
            ),
        )
        assertFalse(CopilotTriggerPolicy.isNew(r, key, decided))
        assertTrue(CopilotTriggerPolicy.isNew(r, key, CopilotPersistedState()))
    }

    @Test
    fun cooldownBlocksNonCriticalButNotCritical() {
        val now = 1_000_000L
        val recent = CopilotPersistedState(lastPopupDismissAtEpochMillis = now - 1_000L)
        assertFalse(CopilotTriggerPolicy.shouldAutoPopup(recent, hasCritical = false, nowMillis = now))
        assertTrue(CopilotTriggerPolicy.shouldAutoPopup(recent, hasCritical = true, nowMillis = now))
        val old = CopilotPersistedState(lastPopupDismissAtEpochMillis = now - CopilotTriggerPolicy.COOLDOWN_MILLIS - 1)
        assertTrue(CopilotTriggerPolicy.shouldAutoPopup(old, hasCritical = false, nowMillis = now))
        assertFalse(CopilotTriggerPolicy.shouldAutoPopup(recent.copy(autoPopupEnabled = false), hasCritical = true, nowMillis = now))
    }

    @Test
    fun impactDiffAndDeltas() {
        val a = rec(kind = ActionKind.VACCINE_OVERDUE)
        val b = rec(kind = ActionKind.WEIGHT_LOSS)
        val previous = report(listOf(a), alive = 10, margin = 100.0)
        val current = report(listOf(b), alive = 12, margin = 150.0)
        val impact = CopilotTriggerPolicy.impact(previous, current)
        assertEquals(setOf(b.trackingKey), impact.newKeys)
        assertEquals(setOf(a.trackingKey), impact.resolvedKeys)
        assertEquals(2, impact.aliveDelta)
        assertEquals(50.0, impact.margin90Delta!!, 0.0001)
        assertEquals(1, impact.newByDomain[DecisionDomain.HEALTH])
    }

    @Test
    fun impactDeltaNullWhenDataMissing() {
        val previous = report(emptyList(), margin = null)
        val current = report(emptyList(), margin = 10.0)
        val impact = CopilotTriggerPolicy.impact(previous, current)
        assertEquals(null, impact.margin90Delta)
    }
}