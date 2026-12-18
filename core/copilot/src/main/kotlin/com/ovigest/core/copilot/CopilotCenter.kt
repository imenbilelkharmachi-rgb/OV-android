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
import com.ovigest.core.domain.model.TaskStatus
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
 *
 * CORRECTIFS AUDIT 80bf0c2 :
 *  - A1 : le repository réel ne tombstone les occurrences ouvertes qu'à la
 *    suppression/DÉSACTIVATION d'un plan (TaskRepositoryImpl.savePlan), JAMAIS sur
 *    simple re-planification. postpone() marque donc EXPLICITEMENT l'ancien créneau
 *    ouvert SKIPPED (traçabilité changelog conservée) avant de re-dater : plus aucun
 *    doublon ni rappel fantôme à l'ancienne date dans l'Assistant.
 *  - A2 : un plan RÉCURRENT (routine de l'éleveur liée par catalogKey) n'est JAMAIS
 *    converti en ponctuel par un report : seule la décision copilot porte le report.
 *  - A3 : une action EN RETARD validée est planifiée AUJOURD'HUI (« dès que possible ») :
 *    Once(datePassée) au-delà de la tolérance catalogue n'était jamais matérialisé
 *    (from = max(start, today − graceDays), grace clampée 0..60) → action invisible.
 *    L'échéance d'ORIGINE reste dans la décision (retard affiché, rappel « en retard »).
 *  - A4 : markDone retrouve l'occurrence via planId quand le lien n'existait pas encore
 *    (échéance au-delà de l'horizon, matérialisation différée par le worker quotidien) ;
 *    reminderDigest rattache paresseusement les occurrences matérialisées après coup.
 *  - A5 : réarmement automatique des situations récurrentes — une décision DONE dont la
 *    situation a disparu du rapport est archivée (historique conservé) ; une décision
 *    IGNORED n'est archivée que sur résolution OBSERVÉE (présente → absente). Une
 *    situation qui réapparaît plus tard redevient « nouvelle » (pas de mutisme à vie).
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
                val reportChanged = p !== report
                if (reportChanged) {
                    lastImpact = if (p == null) null else CopilotTriggerPolicy.impact(p, report)
                }
                // CORRECTIF A5 — réarmement des situations récurrentes :
                //  - DONE + situation absente du rapport → archivée (rien à suivre, l'historique garde la trace) ;
                //  - IGNORED → archivée UNIQUEMENT si la résolution est observée dans CE diff
                //    (un refus posé alors que la situation est absente reste un refus debout).
                val currentKeys = report.recommendations.map { it.trackingKey }.toSet()
                val freshResolved = if (p != null && reportChanged) lastImpact?.resolvedKeys.orEmpty() else emptySet()
                val archivable = state.decisions.values
                    .filter { d ->
                        when (d.status) {
                            CopilotDecisionStatus.DONE -> d.trackingKey !in currentKeys
                            CopilotDecisionStatus.IGNORED -> d.trackingKey in freshResolved
                            else -> false
                        }
                    }
                    .map { it.trackingKey }
                    .toSet()
                var effectiveState = state
                if (archivable.isNotEmpty()) {
                    effectiveState = state.copy(
                        decisions = state.decisions - archivable,
                        seenKeys = state.seenKeys.filterNot { it in archivable },
                    )
                    store.update { s ->
                        s.copy(
                            decisions = s.decisions - archivable,
                            seenKeys = s.seenKeys.filterNot { it in archivable },
                        )
                    }
                }
                val d = buildDigest(report, effectiveState, lastImpact)
                previous = report
                maybeTriggerPopup(d, effectiveState)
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
     *
     * CORRECTIF A3 : une échéance PASSÉE est planifiée aujourd'hui (on n'exécute pas dans
     * le passé) ; la décision conserve l'échéance d'origine pour afficher le retard.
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
        val requested = rec.dueDate ?: today
        val date = if (requested.isBefore(today)) today else requested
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
        val occurrenceId = linkOccurrence(plan.id, date, today) ?: existing?.occurrenceId
        saveDecision(rec, CopilotDecisionStatus.PLANNED, planId = plan.id, occurrenceId = occurrenceId, historyAction = CopilotHistoryAction.PLANNED)
    }

    /**
     * Reporter à [until].
     * CORRECTIF A1 : l'ancien créneau OUVERT du plan ponctuel lié est marqué SKIPPED
     * (le repository ne le fait PAS sur re-planification) puis le plan est re-daté et
     * rematérialisé — un seul créneau ouvert, aucun rappel fantôme.
     * CORRECTIF A2 : un plan RÉCURRENT (routine existante liée par catalogKey) reste
     * INTACT ; le report ne vit que dans la décision copilot (séquence + rappels).
     */
    suspend fun postpone(rec: Recommendation, until: LocalDate): AppResult<Unit> = appResultOf {
        val key = rec.trackingKey
        val existing = store.state.first().decisions[key]
        var planId = existing?.planId
        var occurrenceId: String? = null
        val today = today()
        val pid = planId
        if (pid != null) {
            val plan = tasks.observePlans().first().firstOrNull { it.id == pid && it.deletedAt == null }
            if (plan == null) {
                planId = null
            } else if (plan.recurrence is TaskRecurrence.Once) {
                val from = minOf(today, until).minusDays(LOOKBACK_DAYS)
                val to = maxOf(today, until).plusDays(LOOKBACK_DAYS)
                tasks.observeOccurrences(from, to).first()
                    .filter { it.planId == plan.id && it.deletedAt == null && it.isOpen && it.dueDate != until }
                    .forEach { occ ->
                        when (val r = tasks.setOccurrenceStatus(occ.id, TaskStatus.SKIPPED)) {
                            is AppResult.Success -> Unit
                            is AppResult.Failure -> throw AppException(r.error)
                        }
                    }
                val updated = plan.copy(recurrence = TaskRecurrence.Once(until.toEpochDay()), startDate = until, updatedAt = clock.now())
                when (val r = tasks.savePlan(updated)) {
                    is AppResult.Success -> Unit
                    is AppResult.Failure -> throw AppException(r.error)
                }
                val anchors = TaskRecurrenceEngine.anchorsFrom(today, signals.campaigns().first())
                tasks.materializeHorizon(today, HORIZON_DAYS, anchors)
                occurrenceId = linkOccurrence(plan.id, until, today)
            }
            // else : routine RÉCURRENTE → jamais convertie en ponctuel (A2).
        }
        saveDecision(rec, CopilotDecisionStatus.POSTPONED, snoozeUntil = until, planId = planId, occurrenceId = occurrenceId ?: existing?.occurrenceId, historyAction = CopilotHistoryAction.POSTPONED)
    }

    /**
     * Marquer réalisée : clôture l'occurrence Assistant liée si encore ouverte (aucun doublon).
     * CORRECTIF A4 : si le lien n'existait pas (matérialisation différée), l'occurrence est
     * retrouvée via planId puis clôturée — la tâche Assistant ne reste jamais ouverte en double.
     */
    suspend fun markDone(rec: Recommendation): AppResult<Unit> = appResultOf {
        val existing = store.state.first().decisions[rec.trackingKey]
        var occId = existing?.occurrenceId
        val pid = existing?.planId
        if (occId == null && pid != null) {
            val today = today()
            occId = linkOccurrence(pid, rec.dueDate ?: today, today)
        }
        val finalOccId = occId
        if (finalOccId != null) {
            val occ = tasks.observeOccurrence(finalOccId).first()
            if (occ != null && occ.isOpen && occ.deletedAt == null) {
                when (val r = tasks.completeOccurrence(finalOccId, null, null)) {
                    is AppResult.Success -> Unit
                    is AppResult.Failure -> throw AppException(r.error)
                }
            }
        }
        saveDecision(rec, CopilotDecisionStatus.DONE, planId = existing?.planId, occurrenceId = finalOccId ?: existing?.occurrenceId, historyAction = CopilotHistoryAction.DONE)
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
     * CORRECTIF A4 : rattachement paresseux des occurrences matérialisées après coup
     * (worker quotidien) → le lien « Ouvrir la tâche » et la clôture restent justes.
     */
    suspend fun reminderDigest(): List<CopilotReminderItem> {
        val report = source.report.first()
        val state = store.state.first()
        val today = today()
        val currentKeys = report.recommendations.map { it.trackingKey }.toSet()
        val limit = today.plusDays(2).toEpochDay()
        val trackedStatuses = setOf(CopilotDecisionStatus.VALIDATED, CopilotDecisionStatus.PLANNED, CopilotDecisionStatus.POSTPONED)
        var decisions = state.decisions
        val needingLink = decisions.values.filter { it.status in trackedStatuses && it.planId != null && it.occurrenceId == null }
        if (needingLink.isNotEmpty()) {
            val open = tasks.observeOccurrences(today.minusDays(GRACE_LOOKBACK_DAYS), today.plusDays(HORIZON_DAYS.toLong())).first()
                .filter { it.deletedAt == null && it.isOpen }
            val links = needingLink.mapNotNull { d ->
                val pid = d.planId ?: return@mapNotNull null
                val occ = open.filter { it.planId == pid }.minByOrNull { it.dueDate } ?: return@mapNotNull null
                d.trackingKey to occ.id
            }.toMap()
            if (links.isNotEmpty()) {
                store.update { s ->
                    s.copy(decisions = s.decisions.mapValues { (k, d) -> links[k]?.let { d.copy(occurrenceId = it) } ?: d })
                }
                decisions = decisions.mapValues { (k, d) -> links[k]?.let { d.copy(occurrenceId = it) } ?: d }
            }
        }
        return decisions.values
            .filter { it.status in trackedStatuses }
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

    /**
     * Lien occurrence ↔ décision : créneau OUVERT à la date exacte en priorité ; un créneau
     * SKIPPED à cette date est rouvert (report revenu à une date déjà passée par SKIPPED —
     * l'index unique planId+date empêche toute recréation) ; sinon plus ancienne occurrence
     * ouverte du plan dans la fenêtre matérialisable (routine couvrante).
     */
    private suspend fun linkOccurrence(planId: String, date: LocalDate, today: LocalDate): String? {
        val atDate = tasks.observeOccurrences(date, date).first()
            .filter { it.planId == planId && it.deletedAt == null }
        atDate.firstOrNull { it.isOpen }?.let { return it.id }
        val skipped = atDate.firstOrNull { it.status == TaskStatus.SKIPPED }
        if (skipped != null) {
            when (val r = tasks.setOccurrenceStatus(skipped.id, TaskStatus.PLANNED)) {
                is AppResult.Success -> return skipped.id
                is AppResult.Failure -> throw AppException(r.error)
            }
        }
        return tasks.observeOccurrences(today.minusDays(GRACE_LOOKBACK_DAYS), today.plusDays(HORIZON_DAYS.toLong())).first()
            .filter { it.planId == planId && it.deletedAt == null && it.isOpen }
            .minByOrNull { it.dueDate }?.id
    }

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
        /** Tolérance maximale de matérialisation du repository (graceDays clampée 0..60). */
        const val GRACE_LOOKBACK_DAYS = 60L
        /** Fenêtre large de recherche des créneaux ouverts d'un plan ponctuel (report). */
        const val LOOKBACK_DAYS = 400L
    }
}