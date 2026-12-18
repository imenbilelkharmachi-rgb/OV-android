package com.ovigest.core.copilot

import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation
import com.ovigest.core.decision.trackingKey
import java.time.LocalDate

/**
 * LOT COPILOT TRANSVERSAL — politique de déclenchement et de pertinence (PURE, testable).
 *
 * Anti-spam :
 *  - une recommandation n'est « pertinente » que si priorité CRITICAL/HIGH ou horizon
 *    IMMEDIATE, et non déjà couverte par un plan Assistant actif (alreadyPlanned) ;
 *  - une clé déjà vue (persistée), déjà décidée, ou supprimée n'est jamais « nouvelle » ;
 *  - cooldown de 10 min entre deux popups NON critiques (une action CRITICAL passe outre) ;
 *  - la toute première analyse initialise la référence SANS popup (gérée par CopilotCenter).
 *
 * [impact] : conséquences transversales d'un changement de données — actions apparues /
 * résolues par domaine + deltas d'indicateurs clés (jamais de valeur inventée : un delta
 * n'est produit que si les DEUX valeurs existent).
 */
object CopilotTriggerPolicy {

    const val COOLDOWN_MILLIS: Long = 10L * 60L * 1000L

    fun isRelevant(rec: Recommendation): Boolean =
        !rec.alreadyPlanned && (
            rec.priority == DecisionPriority.CRITICAL ||
                rec.priority == DecisionPriority.HIGH ||
                rec.horizon == DecisionHorizon.IMMEDIATE
            )

    fun isSuppressed(decision: CopilotDecision?, today: LocalDate): Boolean {
        if (decision == null) return false
        return when (decision.status) {
            CopilotDecisionStatus.IGNORED, CopilotDecisionStatus.DONE -> true
            CopilotDecisionStatus.POSTPONED ->
                (decision.snoozeUntilEpochDay ?: Long.MAX_VALUE) > today.toEpochDay()
            CopilotDecisionStatus.VALIDATED, CopilotDecisionStatus.PLANNED -> false
        }
    }

    fun isNew(rec: Recommendation, key: String, state: CopilotPersistedState): Boolean =
        state.decisions[key] == null && key !in state.seenKeys && isRelevant(rec)

    fun shouldAutoPopup(state: CopilotPersistedState, hasCritical: Boolean, nowMillis: Long): Boolean =
        state.autoPopupEnabled &&
            (hasCritical || nowMillis - state.lastPopupDismissAtEpochMillis >= COOLDOWN_MILLIS)

    fun impact(previous: DecisionReport, current: DecisionReport): CopilotImpact {
        val prevKeys = previous.recommendations.map { it.trackingKey }.toSet()
        val curKeys = current.recommendations.map { it.trackingKey }.toSet()
        val newKeys = curKeys - prevKeys
        val resolved = prevKeys - curKeys
        val byDomain = current.recommendations
            .filter { it.trackingKey in newKeys }
            .groupingBy { it.domain }
            .eachCount()
        return CopilotImpact(
            newKeys = newKeys,
            resolvedKeys = resolved,
            newByDomain = byDomain,
            aliveDelta = current.kpis.aliveCount - previous.kpis.aliveCount,
            margin90Delta = delta(previous.kpis.margin90, current.kpis.margin90),
            feedAutonomyDelta = delta(previous.kpis.feedAutonomyDays, current.kpis.feedAutonomyDays),
            commercialReady30Delta = current.kpis.commercialReady30 - previous.kpis.commercialReady30,
        )
    }

    private fun delta(before: Double?, after: Double?): Double? =
        if (before != null && after != null) after - before else null
}