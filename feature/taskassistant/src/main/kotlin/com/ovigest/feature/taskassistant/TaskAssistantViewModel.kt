package com.ovigest.feature.taskassistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.datastore.TaskAssistantPreferences
import com.ovigest.core.datastore.TaskReminderSettings
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskKindlingRef
import com.ovigest.core.domain.model.TaskMaintenanceRef
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskQuarantineRef
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskVaccinationRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWithdrawalRef
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import com.ovigest.core.domain.task.TaskRecurrenceEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * LOT ASSISTANT+ — ViewModel aligné sur les contrats RÉELS du domaine.
 *
 *  - MATÉRIALISATION RÉACTIVE : horizon re-matérialisé à chaque changement de plans ou de
 *    campagnes, avec les ancres zootechniques RÉELLES (anchorsFrom). Idempotent (index unique).
 *  - AGENDA LARGE : fenêtre [jour sélectionné - 60 j ; + 90 j] → le retard est visible/exécutable.
 *  - SUGGESTIONS RÉACTIVES : combine des signaux réels (plus de lecture unique figée).
 *  - DEVISE RÉELLE lue depuis SettingsRepository.
 *  - RAPPELS : façade TaskAssistantPreferences (même DataStore que les Réglages) ; le collecteur
 *    de OvigestApplication reste l'UNIQUE point de planification WorkManager.
 *  - EXÉCUTION : observeOccurrence(id) exposé → indépendant de la fenêtre de l'agenda.
 *  - DÉPENSE : coût positif EXIGÉ si enregistrement demandé ; échec financier = complétion annulée.
 *
 * LOT TA-INTELLIGENCE : cinq signaux santé/reproduction/infra supplémentaires, déduplication
 * des suggestions depuis l'agenda chargé, contexte factuel reporté dans les notes du plan créé.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskAssistantViewModel @Inject constructor(
    private val repository: TaskAssistantRepository,
    private val signals: TaskFarmSignals,
    private val settingsRepository: SettingsRepository,
    private val taskAssistantPreferences: TaskAssistantPreferences,
    private val clock: AppClock,
) : ViewModel() {

    data class UiState(
        val today: LocalDate = LocalDate.now(),
        val selectedDay: LocalDate = LocalDate.now(),
        val loading: Boolean = true,
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val currencyCode: String = "TND",
        val workers: List<TaskWorker> = emptyList(),
        val templates: List<TaskTemplate> = emptyList(),
        val plans: List<TaskPlan> = emptyList(),
        val occurrences: List<TaskOccurrence> = emptyList(),
        val catalog: List<TaskCatalog.Entry> = TaskCatalog.entries,
        val suggestions: List<TaskSuggestion> = emptyList(),
        val reminders: TaskReminderSettings = TaskReminderSettings(),
        val anchors: TaskAnchorContext = TaskAnchorContext(),
    )

    private val local = MutableStateFlow(UiState())
    private val selectedDay = MutableStateFlow(today())

    private val range = selectedDay
        .map { it.minusDays(OVERDUE_WINDOW) to it.plusDays(HORIZON.toLong()) }
        .distinctUntilChanged()

    private val legacySignalsFlow = combine(
        signals.animals(),
        signals.campaigns(),
        signals.stocks(),
        signals.weighings(),
    ) { animals, campaigns, stocks, weighings ->
        LegacySignals(animals, campaigns, stocks, weighings)
    }

    private val healthSignalsFlow = combine(
        signals.vaccinations(),
        signals.withdrawals(),
        signals.quarantines(),
        signals.kindlings(),
        signals.maintenance(),
    ) { vaccinations, withdrawals, quarantines, kindlings, maintenance ->
        HealthSignals(vaccinations, withdrawals, quarantines, kindlings, maintenance)
    }

    private val signalsFlow = combine(legacySignalsFlow, healthSignalsFlow) { legacy, health ->
        SignalSnapshot(
            animals = legacy.animals,
            campaigns = legacy.campaigns,
            stocks = legacy.stocks,
            weighings = legacy.weighings,
            vaccinations = health.vaccinations,
            withdrawals = health.withdrawals,
            quarantines = health.quarantines,
            kindlings = health.kindlings,
            maintenance = health.maintenance,
        )
    }

    private val baseFlow = combine(
        local,
        repository.observePlans(),
        repository.observeTemplates(),
        repository.observeWorkers(),
    ) { base, plans, templates, workers ->
        base.copy(plans = plans, templates = templates, workers = workers, loading = false)
    }

    val state: StateFlow<UiState> = combine(
        baseFlow,
        signalsFlow,
        settingsRepository.observePreferences().map { it.currencyCode }.distinctUntilChanged(),
        taskAssistantPreferences.settings,
        selectedDay,
    ) { base, snap, currency, reminders, day ->
        val now = today()
        // LOT TA-INTELLIGENCE — déduplication depuis l'agenda RÉELLEMENT chargé :
        //  - ids exacts : plans actifs à occurrence ouverte créés depuis une suggestion (marqueur) ;
        //  - routines : clés de catalogue à occurrence ouverte PROCHE (<= 14 j) → masquent les
        //    suggestions génériques équivalentes (pesée, préparation d'agnelage de campagne).
        val openPlanIds = base.occurrences.asSequence().filter { it.isOpen }.map { it.planId }.toSet()
        val nearOpenPlanIds = base.occurrences.asSequence()
            .filter { it.isOpen && !it.dueDate.isAfter(now.plusDays(ROUTINE_COVER_DAYS)) }
            .map { it.planId }.toSet()
        val activePlans = base.plans.filter { it.active }
        val coveredSuggestionIds = activePlans.asSequence()
            .filter { it.id in openPlanIds }
            .mapNotNull { TaskSuggestionEngine.suggestionIdFrom(it.notes) }
            .toSet()
        val coveredRoutineKeys = activePlans.asSequence()
            .filter { it.id in nearOpenPlanIds }
            .mapNotNull { it.catalogKey }
            .toSet()
        base.copy(
            today = now,
            selectedDay = day,
            currencyCode = currency,
            suggestions = TaskSuggestionEngine.suggest(
                today = now,
                animals = snap.animals,
                campaigns = snap.campaigns,
                stocks = snap.stocks,
                weighings = snap.weighings,
                vaccinations = snap.vaccinations,
                withdrawals = snap.withdrawals,
                quarantines = snap.quarantines,
                kindlings = snap.kindlings,
                maintenance = snap.maintenance,
                coveredSuggestionIds = coveredSuggestionIds,
                coveredRoutineKeys = coveredRoutineKeys,
            ),
            reminders = reminders,
            anchors = TaskRecurrenceEngine.anchorsFrom(now, snap.campaigns),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            range.flatMapLatest { (from, to) -> repository.observeOccurrences(from, to) }
                .collect { occ -> local.update { it.copy(occurrences = occ) } }
        }
        viewModelScope.launch {
            combine(repository.observePlans(), signals.campaigns()) { plans, campaigns -> plans to campaigns }
                .collect { (_, campaigns) ->
                    val now = today()
                    repository.materializeHorizon(now, HORIZON, TaskRecurrenceEngine.anchorsFrom(now, campaigns))
                }
        }
    }

    fun selectDay(day: LocalDate) { selectedDay.value = day }
    fun consumeError() = local.update { it.copy(errorKey = null) }
    fun consumeMessage() = local.update { it.copy(messageKey = null) }

    /** Occurrence isolée (écran d'exécution) : indépendante de la fenêtre de l'agenda. */
    fun occurrence(id: String): Flow<TaskOccurrence?> = repository.observeOccurrence(id)

    // ---- Planification ----
    fun planFromCatalog(entry: TaskCatalog.Entry) = launchResult {
        val start = state.value.selectedDay
        val recurrence = if (entry.recurrence is TaskRecurrence.Once) {
            TaskRecurrence.Once(start.toEpochDay())
        } else entry.recurrence
        repository.savePlan(newPlan(entry.domain, recurrence, start, entry.key, null, entry.graceDays))
    }

    fun planFromTemplate(template: TaskTemplate) = launchResult {
        val start = state.value.selectedDay
        val recurrence = if (template.recurrence is TaskRecurrence.Once) {
            TaskRecurrence.Once(start.toEpochDay())
        } else template.recurrence
        repository.savePlan(newPlan(template.domain, recurrence, start, null, template.id, template.graceDays))
    }

    fun planFromSuggestion(suggestion: TaskSuggestion) = launchResult {
        // Contexte factuel (codes, noms, dates) + marqueur interne de déduplication en dernière ligne.
        val notes = buildString {
            suggestion.planNotes?.let { append(it) }
            if (isNotEmpty()) append('\n')
            append(TaskSuggestionEngine.markerFor(suggestion.id))
        }
        repository.savePlan(
            newPlan(
                domain = suggestion.domain,
                recurrence = TaskRecurrence.Once(suggestion.date.toEpochDay()),
                startDate = suggestion.date,
                catalogKey = suggestion.catalogKey,
                templateId = null,
                graceDays = TaskCatalog.byKey(suggestion.catalogKey)?.graceDays ?: 0,
            ).copy(notes = notes),
        )
    }

    fun savePlan(plan: TaskPlan) = launchResult { repository.savePlan(plan) }
    fun deletePlan(id: String) = launchResult { repository.deletePlan(id) }
    fun saveTemplate(template: TaskTemplate) = launchResult { repository.saveTemplate(template) }
    fun deleteTemplate(id: String) = launchResult { repository.deleteTemplate(id) }

    // ---- Personnel ----
    fun saveWorker(name: String, role: WorkerRole, phone: String?, notes: String?) = launchResult {
        val now = clock.now()
        repository.saveWorker(
            TaskWorker(newUuid(), name.trim(), role, phone, true, notes, now, now, null),
        )
    }
    fun deleteWorker(id: String) = launchResult { repository.deleteWorker(id) }

    // ---- Exécution ----
    fun startOccurrence(occ: TaskOccurrence) = launchResult { repository.startOccurrence(occ.id) }

    fun setOccurrenceAssignee(occ: TaskOccurrence, workerId: String?) = launchResult {
        repository.setOccurrenceAssignee(occ.id, workerId)
    }

    fun setOccurrenceNotes(occ: TaskOccurrence, notes: String?) = launchResult {
        repository.setOccurrenceNotes(occ.id, notes)
    }

    fun completeOccurrence(
        occ: TaskOccurrence,
        cost: Double?,
        recordExpense: Boolean,
        expenseLabel: String,
    ) = launchResult("ta_msg_done") {
        if (recordExpense && (cost == null || cost <= 0.0)) {
            return@launchResult AppResult.Failure(appError("ta_cost_required", "ta_err_cost"))
        }
        var expenseId: String? = null
        if (recordExpense && cost != null && cost > 0.0) {
            when (val r = signals.recordExpense(cost, expenseLabel.trim(), today())) {
                is AppResult.Success -> expenseId = r.data
                is AppResult.Failure -> return@launchResult r
            }
        }
        repository.completeOccurrence(occ.id, cost, expenseId)
    }

    fun skipOccurrence(occ: TaskOccurrence) = launchResult("ta_msg_skipped") {
        repository.setOccurrenceStatus(occ.id, TaskStatus.SKIPPED)
    }

    fun reopenOccurrence(occ: TaskOccurrence) = launchResult("ta_msg_reopened") {
        repository.setOccurrenceStatus(occ.id, TaskStatus.PLANNED)
    }

    fun setOccurrenceStepDone(occ: TaskOccurrence, stepId: String, done: Boolean) = launchResult {
        repository.setStepDone(occ.id, stepId, done)
    }

    // ---- Rappels ----
    fun setRemindersEnabled(enabled: Boolean) = launchResult { taskAssistantPreferences.setEnabled(enabled) }
    fun setReminderHour(hour: Int) = launchResult { taskAssistantPreferences.setHour(hour) }

    private fun today(): LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

    private fun newPlan(
        domain: TaskDomain,
        recurrence: TaskRecurrence,
        startDate: LocalDate,
        catalogKey: String?,
        templateId: String?,
        graceDays: Int,
    ): TaskPlan {
        val now = clock.now()
        return TaskPlan(
            id = newUuid(), catalogKey = catalogKey, templateId = templateId, titleOverride = null,
            domain = domain, recurrence = recurrence, startDate = startDate, graceDays = graceDays,
            reminderEnabled = true, assigneeId = null, lotId = null, active = true, notes = null,
            createdAt = now, updatedAt = now, deletedAt = null,
        )
    }

    private fun launchResult(messageKey: String = "ta_saved", block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            when (val r = block()) {
                is AppResult.Success -> local.update { it.copy(busy = false, messageKey = messageKey) }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = r.error.messageKey) }
            }
        }
    }

    private data class LegacySignals(
        val animals: List<TaskAnimalRef>,
        val campaigns: List<TaskCampaignRef>,
        val stocks: List<TaskStockRef>,
        val weighings: List<TaskWeighingRef>,
    )

    private data class HealthSignals(
        val vaccinations: List<TaskVaccinationRef>,
        val withdrawals: List<TaskWithdrawalRef>,
        val quarantines: List<TaskQuarantineRef>,
        val kindlings: List<TaskKindlingRef>,
        val maintenance: List<TaskMaintenanceRef>,
    )

    private data class SignalSnapshot(
        val animals: List<TaskAnimalRef>,
        val campaigns: List<TaskCampaignRef>,
        val stocks: List<TaskStockRef>,
        val weighings: List<TaskWeighingRef>,
        val vaccinations: List<TaskVaccinationRef>,
        val withdrawals: List<TaskWithdrawalRef>,
        val quarantines: List<TaskQuarantineRef>,
        val kindlings: List<TaskKindlingRef>,
        val maintenance: List<TaskMaintenanceRef>,
    )

    companion object {
        const val HORIZON = 90
        const val OVERDUE_WINDOW = 60L

        /** LOT TA-INTELLIGENCE : une routine couvre une suggestion générique si son occurrence ouverte est à <= 14 j. */
        const val ROUTINE_COVER_DAYS = 14L
    }
}