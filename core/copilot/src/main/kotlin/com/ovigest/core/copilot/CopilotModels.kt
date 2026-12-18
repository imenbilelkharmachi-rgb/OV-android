package com.ovigest.core.copilot

import com.ovigest.core.decision.ActionSequence
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation
import kotlinx.serialization.Serializable

/**
 * LOT COPILOT TRANSVERSAL — modèles publics du copilot.
 *
 * Persistance : DataStore JSON UNIQUEMENT (CopilotPreferences) — aucune table Room,
 * aucun contrat de synchronisation modifié, aucune migration. Les décisions sont
 * locales à l'appareil (comme les préférences), les données métier restent dans Room.
 * Les dates sont stockées en epochDay / epochMillis (pas de sérialiseur java.time).
 */

enum class CopilotDecisionStatus { VALIDATED, PLANNED, POSTPONED, DONE, IGNORED }

/** Actions journalisées (historique des décisions de l'éleveur). */
enum class CopilotHistoryAction { VALIDATED, PLANNED, POSTPONED, DONE, IGNORED, REACTIVATED }

/**
 * Décision persistée sur une recommandation. [trackingKey] = identité stable
 * (kind + horizon + lot + effectif, cf. SequencePlanner) : la décision survit au
 * glissement des échéances. Les champs descriptifs (kind, effectif, paramètres)
 * permettent l'affichage de l'historique et des rappels SANS nouvelle analyse,
 * et la retraduction à chaud (les libellés ne sont JAMAIS figés en texte).
 */
@Serializable
data class CopilotDecision(
    val trackingKey: String,
    val kindName: String,
    val horizonName: String,
    val priorityName: String,
    val domainName: String,
    val evidenceName: String,
    val status: CopilotDecisionStatus,
    val updatedAtEpochMillis: Long,
    val dueDateEpochDay: Long? = null,
    val snoozeUntilEpochDay: Long? = null,
    val reason: String? = null,
    val planId: String? = null,
    val occurrenceId: String? = null,
    val animalIds: List<String> = emptyList(),
    val lotId: String? = null,
    val params: Map<String, String> = emptyMap(),
)

@Serializable
data class CopilotHistoryEntry(
    val atEpochMillis: Long,
    val trackingKey: String,
    val kindName: String,
    val action: CopilotHistoryAction,
    val reason: String? = null,
    val dueDateEpochDay: Long? = null,
    val params: Map<String, String> = emptyMap(),
)

/** État persisté complet du copilot (un seul document JSON dans DataStore). */
@Serializable
data class CopilotPersistedState(
    val autoPopupEnabled: Boolean = true,
    val reminderEnabled: Boolean = true,
    val reminderHour: Int = 7,
    /** Premier passage : l'existant devient la référence SANS popup (pas de spam initial). */
    val baselineInitialized: Boolean = false,
    val lastPopupDismissAtEpochMillis: Long = 0L,
    /** Clés déjà présentées (ordre d'insertion, plafonné) — anti-répétition inter-redémarrages. */
    val seenKeys: List<String> = emptyList(),
    val decisions: Map<String, CopilotDecision> = emptyMap(),
    /** Historique plafonné (plus récent en tête). */
    val history: List<CopilotHistoryEntry> = emptyList(),
) {
    companion object {
        const val MAX_SEEN = 1000
        const val MAX_HISTORY = 300
        const val MAX_DECISIONS = 400
    }
}

/** Recommandation enrichie de son suivi (état de décision, nouveauté, suppression). */
data class CopilotItem(
    val recommendation: Recommendation,
    val trackingKey: String,
    val decision: CopilotDecision?,
    val isNew: Boolean,
    /** Masquée des actions/propositions (ignorée, réalisée, ou reportée non échue). */
    val suppressed: Boolean,
)

/** Conséquences TRANSVERSALES du dernier changement de données (diff inter-analyses). */
data class CopilotImpact(
    val newKeys: Set<String>,
    val resolvedKeys: Set<String>,
    val newByDomain: Map<DecisionDomain, Int>,
    val aliveDelta: Int?,
    val margin90Delta: Double?,
    val feedAutonomyDelta: Double?,
    val commercialReady30Delta: Int?,
)

/** Demande d'ouverture automatique de la popup (nouvelles recommandations pertinentes). */
data class CopilotPopupRequest(val keys: Set<String>, val hasCritical: Boolean)

/** Instantané complet consommé par l'UI (popup, badge, séquence, suivi). */
data class CopilotDigest(
    val report: DecisionReport? = null,
    val items: List<CopilotItem> = emptyList(),
    val sequence: ActionSequence? = null,
    val impact: CopilotImpact? = null,
    val history: List<CopilotHistoryEntry> = emptyList(),
    val decisions: Map<String, CopilotDecision> = emptyMap(),
    val badgeCount: Int = 0,
    val overdueTracked: Int = 0,
    val dueSoonTracked: Int = 0,
    val autoPopupEnabled: Boolean = true,
    val reminderEnabled: Boolean = true,
    val reminderHour: Int = 7,
) {
    val loading: Boolean get() = report == null
}

/** Réglages des rappels quotidiens du copilot (collectés par OvigestApplication). */
data class CopilotReminderSettings(val enabled: Boolean, val hour: Int)

/** Élément de rappel (échéance proche ou dépassée d'une action SUIVIE). */
data class CopilotReminderItem(val decision: CopilotDecision, val overdue: Boolean)