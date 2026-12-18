package com.ovigest.core.copilot

import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.decision.ActionCatalog
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation
import com.ovigest.core.decision.SequenceOverride
import com.ovigest.core.decision.SequencePlanner
import com.ovigest.core.decision.trackingKey
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import com.ovigest.core.domain.task.TaskRecurrenceEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT COPILOT TRANSVERSAL — orchestrateur intelligent (100 % hors ligne).
 *
 * Rôle :
 *  1. épier le rapport partagé (debounce 400 ms : les écritures CRUD multi-tables sont
 *     coalescées, aucune analyse répétitive inutile) ;
 *  2. diff post-CRUD → nouvelles recommandations pertinentes → demande de popup
 *     (baseline initiale silencieuse, seenKeys persistés, cooldown non-critique) ;
 *  3. cycle de vie : valider (→ plan Assistant SANS doublon + matérialisation idempotente),
 *     reporter (re-date le plan existant), réaliser (clôture l'occurrence liée),
 *     ignorer (motif facultatif), reconsidérer ; historique plafonné ;
 *  4. séquence optimale (SequencePlanner) réactualisée à chaque donnée/décision ;
 *  5. digest de rappels quotidiens (échéances ≤ J+2 ou dépassées des actions SUIVIES).
 *
 * Aucune écriture Room propre : les seules écritures métier passent par
 * TaskAssistantRepository (mêmes gardes, même changelog de synchronisation que l'Assistant).
 * Les décisions du copilot vivent dans DataStore (locales, comme les préférences).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class CopilotCenter @Inject constructor(
    private val source: DecisionReportSource,
    private val store: CopilotStore,
    private val tasks: TaskAssistantRepository,
    private val signals: TaskFarmSignals,
    private val clock: AppClock,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
) {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val popupEvents = MutableSharedFlow<CopilotPopupRequest>(extraBufferCapacity = 1)

    /** Demandes d'ouverture automatique (collectées par CopilotViewModel). */
    val events: SharedFlow<CopilotPopupRequest> = popupEvents.asSharedFlow()

    val reminderSettings: Flow<CopilotReminderSettings> = store.state
        .map { CopilotReminderSettings(it.reminderEnabled, it.reminderHour.coerceIn(0, 23)) }
        .distinctUntilChanged()

    /** Instantané complet pour l'UI — actif uniquement quand une UI est abonnée. */
    val digest: StateFlow<CopilotDigest> = flow {
        var previous: DecisionReport? = null
        var lastImpact: CopilotImpact? = null
        combine(source.report.debounce(DEBOUNCE_MILLIS), store.state) { r, s -> r to s }
            .collect { (report, state) ->
                val p = previous
                if (p !== report) {
                    lastImpact = if (p == null) null else CopilotTriggerPolicy.impact(p, report)
                }
                val d = buildDigest(report, state, lastImpact)
                previous = report
                maybeTriggerPopup(d, state)
                emit(d)
            }
    }.flowOn(dispatcher).stateIn(scope, SharingStarted.WhileSubscribed(5_000), CopilotDigest())

    // ==================== Décisions de l'éleveur ====================

    /**
     * Valider une recommandation. Si une routine catalogue couvre l'action : liaison à un
     * plan ACTIF existant (même catalogKey) ou création d'un plan ponctuel daté, puis
     * matérialisation idempotente → l'action apparaît dans l'Assistant SANS doublon et
     * hérite des rappels existants. Sinon : engagement suivi (VALIDATED) réalisé via les
     * raccourcis module, clôture manuelle.
     */
    suspend fun validate(rec: Recommendation): AppResult<Unit> = appResultOf {
        val key = rec.trackingKey
        val existing = store.state.first().decisions[key]
        if (existing?.status == CopilotDecisionStatus.PLANNED && existing.planId != null) return@appResultOf Unit
        val today = today()
        val catalogKey = ActionCatalog.catalogKeyFor(rec.kind)
        if (catalogKey == null) {
            saveDecision(rec, CopilotDecisionStatus.VALIDATED, historyAction = CopilotHistoryAction.VALIDATED)
            return@appResultOf Unit
        }
        val date = rec.dueDate ?: today
        val activePlan = tasks.observePlans().first()
            .firstOrNull { it.deletedAt == null && it.active && it.catalogKey == catalogKey }
        val now = clock.now()
        val plan = activePlan ?: run {
            val candidate = TaskPlan(
                id = newUuid(), catalogKey = catalogKey, templateId = null, titleOverride = null,
                domain = ActionCatalog.catalogDomainFor(catalogKey),
                recurrence = TaskRecurrence.Once(date.toEpochDay()),
                startDate = date, graceDays = ActionCatalog.catalogGraceDaysFor(catalogKey),
                reminderEnabled = true, assigneeId = null,
                // lotId = null VOLONTAIRE : Recommendation.lotId peut désigner un stock/groupe,
                // jamais un lot de cheptel — aucune référence pendante créée.
                lotId = null, active = true, notes = "copilot:$key",
                createdAt = now, updatedAt = now, deletedAt = null,
            )
            when (val r = tasks.savePlan(candidate)) {
                is AppResult.Success -> r.data
                is AppResult.Failure -> throw AppException(r.error)
            }
        }
        // Matérialisation idempotente (best effort : le worker quotidien complète sinon).
        val anchors = TaskRecurrenceEngine.anchorsFrom(today, signals.campaigns().first())
        tasks.materializeHorizon(today, HORIZON_DAYS, anchors)
        val occurrenceId = tasks.observeOccurrences(date, date).first()
            .firstOrNull { it.planId == plan.id && it.deletedAt == null }?.id ?: existing?.occurrenceId
        saveDecision(rec, CopilotDecisionStatus.PLANNED, planId = plan.id, occurrenceId = occurrenceId, historyAction = CopilotHistoryAction.PLANNED)
    }

    /** Reporter à [until] : re-date le plan Assistant lié (tombstones + rematérialisation). */
    suspend fun postpone(rec: Recommendation, until: LocalDate): AppResult<Unit> = appResultOf {
        val key = rec.trackingKey
        val existing = store.state.first().decisions[key]
        var planId = existing?.planId
        var occurrenceId: String? = null
        val today = today()
        if (planId != null) {
            val plan = tasks.observePlans().first().firstOrNull { it.id == planId && it.deletedAt == null }
            if (plan != null) {
                val updated = plan.copy(recurrence = TaskRecurrence.Once(until.toEpochDay()), startDate = until, updatedAt = clock.now())
                when (val r = tasks.savePlan(updated)) {
                    is AppResult.Success -> Unit
                    is AppResult.Failure -> throw AppException(r.error)
                }
                val anchors = TaskRecurrenceEngine.anchorsFrom(today, signals.campaigns().first())
                tasks.materializeHorizon(today, HORIZON_DAYS, anchors)
                occurrenceId = tasks.observeOccurrences(until, until).first()
                    .firstOrNull { it.planId == plan.id && it.deletedAt == null }?.id
            } else {
                planId = null
            }
        }
        saveDecision(rec, CopilotDecisionStatus.POSTPONED, snoozeUntil = until, planId = planId, occurrenceId = occurrenceId ?: existing?.occurrenceId, historyAction = CopilotHistoryAction.POSTPONED)
    }

    /** Marquer réalisée : clôture l'occurrence Assistant liée si encore ouverte (aucun doublon). */
    suspend fun markDone(rec: Recommendation): AppResult<Unit> = appResultOf {
        val existing = store.state.first().decisions[rec.trackingKey]
        val occId = existing?.occurrenceId
        if (occId != null) {
            val occ = tasks.observeOccurrence(occId).first()
            if (occ != null && occ.isOpen && occ.deletedAt == null) {
                when (val r = tasks.completeOccurrence(occId, null, null)) {
                    is AppResult.Success -> Unit
                    is AppResult.Failure -> throw AppException(r.error)
                }
            }
        }
        saveDecision(rec, CopilotDecisionStatus.DONE, planId = existing?.planId, occurrenceId = existing?.occurrenceId, historyAction = CopilotHistoryAction.DONE)
    }

    /** Ignorer avec justification facultative. Un plan Assistant déjà créé n'est JAMAIS supprimé silencieusement. */
    suspend fun ignore(rec: Recommendation, reason: String?): AppResult<Unit> = appResultOf {
        val existing = store.state.first().decisions[rec.trackingKey]
        saveDecision(rec, CopilotDecisionStatus.IGNORED, reason = reason?.trim()?.ifBlank { null }, planId = existing?.planId, occurrenceId = existing?.occurrenceId, historyAction = CopilotHistoryAction.IGNORED)
    }

    /** Reconsidérer une décision (retour à l'état « proposée »). */
    suspend fun reactivate(trackingKey: String): AppResult<Unit> = appResultOf {
        val decision = store.state.first().decisions[trackingKey] ?: return@appResultOf Unit
        val entry = CopilotHistoryEntry(
            atEpochMillis = clock.now().toEpochMilli(), trackingKey = trackingKey,
            kindName = decision.kindName, action = CopilotHistoryAction.REACTIVATED,
        )
        store.update { s ->
            s.copy(
                decisions = s.decisions - trackingKey,
                seenKeys = s.seenKeys - trackingKey,
                history = (listOf(entry) + s.history).take(CopilotPersistedState.MAX_HISTORY),
            )
        }
    }

    // ==================== Pilotage de la popup ====================

    suspend fun markPopupShown(keys: Set<String>) {
        if (keys.isEmpty()) return
        store.update { s -> s.copy(seenKeys = (s.seenKeys + keys).distinct().takeLast(CopilotPersistedState.MAX_SEEN)) }
    }

    suspend fun dismissPopup() {
        store.update { it.copy(lastPopupDismissAtEpochMillis = clock.now().toEpochMilli()) }
    }

    suspend fun setAutoPopup(enabled: Boolean) {
        store.update { it.copy(autoPopupEnabled = enabled) }
    }

    suspend fun setReminderSettings(enabled: Boolean, hour: Int) {
        store.update { it.copy(reminderEnabled = enabled, reminderHour = hour.coerceIn(0, 23)) }
    }

    // ==================== Rappels quotidiens ====================

    /**
     * Actions SUIVIES (validées/planifiées/reportées) à échéance ≤ J+2 ou dépassée.
     * Une action dont la situation a disparu du rapport ET sans plan lié est retirée
     * (anti-obsolescence) ; un engagement planifié reste notifié jusqu'à clôture.
     */
    suspend fun reminderDigest(): List<CopilotReminderItem> {
        val report = source.report.first()
        val state = store.state.first()
        val today = today()
        val currentKeys = report.recommendations.map { it.trackingKey }.toSet()
        val limit = today.plusDays(2).toEpochDay()
        return state.decisions.values
            .filter { it.status in setOf(CopilotDecisionStatus.VALIDATED, CopilotDecisionStatus.PLANNED, CopilotDecisionStatus.POSTPONED) }
            .filter { it.trackingKey in currentKeys || it.planId != null }
            .mapNotNull { d ->
                val due = effectiveDueEpochDay(d) ?: return@mapNotNull null
                if (due > limit) return@mapNotNull null
                CopilotReminderItem(d, overdue = due < today.toEpochDay())
            }
            .sortedBy { effectiveDueEpochDay(it.decision) ?: Long.MAX_VALUE }
    }

    // ==================== Interne ====================

    private fun today(): LocalDate = LocalDate.ofInstant(clock.now(), zone)

    private fun effectiveDueEpochDay(d: CopilotDecision): Long? =
        (if (d.status == CopilotDecisionStatus.POSTPONED) d.snoozeUntilEpochDay else null) ?: d.dueDateEpochDay

    private fun buildDigest(report: DecisionReport, state: CopilotPersistedState, impact: CopilotImpact?): CopilotDigest {
        val today = today()
        val items = report.recommendations.map { rec ->
            val key = rec.trackingKey
            val decision = state.decisions[key]
            CopilotItem(
                recommendation = rec, trackingKey = key, decision = decision,
                isNew = CopilotTriggerPolicy.isNew(rec, key, state),
                suppressed = CopilotTriggerPolicy.isSuppressed(decision, today),
            )
        }
        val overrides = state.decisions.mapValues { (_, d) ->
            SequenceOverride(
                scheduledDate = d.snoozeUntilEpochDay?.let { LocalDate.ofEpochDay(it) }
                    .takeIf { d.status == CopilotDecisionStatus.POSTPONED },
                done = d.status == CopilotDecisionStatus.DONE,
                excluded = d.status == CopilotDecisionStatus.IGNORED,
            )
        }
        val sequence = SequencePlanner.plan(report, overrides)
        val currentKeys = items.map { it.trackingKey }.toSet()
        val tracked = state.decisions.values
            .filter { it.status in setOf(CopilotDecisionStatus.VALIDATED, CopilotDecisionStatus.PLANNED, CopilotDecisionStatus.POSTPONED) }
            .filter { it.trackingKey in currentKeys || it.planId != null }
        val overdue = tracked.count { d -> effectiveDueEpochDay(d)?.let { it < today.toEpochDay() } == true }
        val dueSoon = tracked.count { d ->
            effectiveDueEpochDay(d)?.let { it >= today.toEpochDay() && it <= today.plusDays(2).toEpochDay() } == true
        }
        return CopilotDigest(
            report = report, items = items, sequence = sequence, impact = impact,
            history = state.history, decisions = state.decisions,
            badgeCount = items.count { it.isNew && !it.suppressed } + overdue,
            overdueTracked = overdue, dueSoonTracked = dueSoon,
            autoPopupEnabled = state.autoPopupEnabled,
            reminderEnabled = state.reminderEnabled, reminderHour = state.reminderHour,
        )
    }

    private suspend fun maybeTriggerPopup(digest: CopilotDigest, state: CopilotPersistedState) {
        if (!state.baselineInitialized) {
            val allKeys = digest.items.map { it.trackingKey }
            store.update { s ->
                s.copy(baselineInitialized = true, seenKeys = (s.seenKeys + allKeys).distinct().takeLast(CopilotPersistedState.MAX_SEEN))
            }
            return
        }
        val fresh = digest.items.filter { it.isNew && !it.suppressed }
        if (fresh.isEmpty()) return
        val hasCritical = fresh.any { it.recommendation.priority == DecisionPriority.CRITICAL }
        if (!CopilotTriggerPolicy.shouldAutoPopup(state, hasCritical, clock.now().toEpochMilli())) return
        val keys = fresh.map { it.trackingKey }.toSet()
        store.update { s -> s.copy(seenKeys = (s.seenKeys + keys).distinct().takeLast(CopilotPersistedState.MAX_SEEN)) }
        popupEvents.tryEmit(CopilotPopupRequest(keys, hasCritical))
    }

    private suspend fun saveDecision(
        rec: Recommendation,
        status: CopilotDecisionStatus,
        snoozeUntil: LocalDate? = null,
        reason: String? = null,
        planId: String? = null,
        occurrenceId: String? = null,
        historyAction: CopilotHistoryAction,
    ) {
        val now = clock.now()
        val key = rec.trackingKey
        val decision = CopilotDecision(
            trackingKey = key,
            kindName = rec.kind.name, horizonName = rec.horizon.name,
            priorityName = rec.priority.name, domainName = rec.domain.name, evidenceName = rec.evidence.name,
            status = status, updatedAtEpochMillis = now.toEpochMilli(),
            dueDateEpochDay = rec.dueDate?.toEpochDay(),
            snoozeUntilEpochDay = snoozeUntil?.toEpochDay(),
            reason = reason, planId = planId, occurrenceId = occurrenceId,
            animalIds = rec.animalIds, lotId = rec.lotId, params = rec.params,
        )
        val entry = CopilotHistoryEntry(
            atEpochMillis = now.toEpochMilli(), trackingKey = key, kindName = rec.kind.name,
            action = historyAction, reason = reason, dueDateEpochDay = rec.dueDate?.toEpochDay(), params = rec.params,
        )
        store.update { s ->
            s.copy(
                decisions = capDecisions(s.decisions + (key to decision)),
                history = (listOf(entry) + s.history).take(CopilotPersistedState.MAX_HISTORY),
                seenKeys = (s.seenKeys + key).distinct().takeLast(CopilotPersistedState.MAX_SEEN),
            )
        }
    }

    /** Plafond mémoire : on purge en priorité les décisions closes les plus anciennes. */
    private fun capDecisions(map: Map<String, CopilotDecision>): Map<String, CopilotDecision> {
        if (map.size <= CopilotPersistedState.MAX_DECISIONS) return map
        val closable = map.values
            .filter { it.status == CopilotDecisionStatus.DONE || it.status == CopilotDecisionStatus.IGNORED }
            .sortedBy { it.updatedAtEpochMillis }
        var excess = map.size - CopilotPersistedState.MAX_DECISIONS
        val toRemove = mutableSetOf<String>()
        for (d in closable) {
            if (excess <= 0) break
            toRemove += d.trackingKey
            excess--
        }
        return map.filterKeys { it !in toRemove }
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 400L
        const val HORIZON_DAYS = 90
    }
}