package com.ovigest.feature.taskassistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.repository.TaskFarmSignals
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * LOT ASSISTANT — ViewModel aligné sur les contrats RÉELS du domaine.
 *  - Exécution : startOccurrence / setOccurrenceStatus / setStepDone / completeOccurrence
 *    (aucune méthode updateOccurrence n'existe dans TaskAssistantRepository).
 *  - Dépense : TaskFarmSignals.recordExpense(amount, label, date: LocalDate) -> AppResult<String> ;
 *    le libellé est résolu côté UI (titre localisé de la tâche), la date = aujourd'hui (clock),
 *    jamais une date future (validateTransaction refuse date_future / amount <= 0).
 *  - Suggestions : TaskSuggestionEngine.suggest(today, animals, campaigns, stocks, weighings).
 *  - AppResult.Success expose `data` (jamais `value`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskAssistantViewModel @Inject constructor(
    private val repository: TaskAssistantRepository,
    private val signals: TaskFarmSignals,
    private val clock: AppClock,
) : ViewModel() {

    data class UiState(
        val today: LocalDate = LocalDate.now(),
        val from: LocalDate = LocalDate.now(),
        val to: LocalDate = LocalDate.now().plusDays(30),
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
    )

    private val local = MutableStateFlow(UiState())
    private val range = MutableStateFlow(LocalDate.now() to LocalDate.now().plusDays(30))

    val state: StateFlow<UiState> = combine(
        local,
        range,
        repository.observePlans(),
        repository.observeTemplates(),
        repository.observeWorkers(),
    ) { base, (from, to), plans, templates, workers ->
        base.copy(from = from, to = to, plans = plans, templates = templates, workers = workers, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            // flatMapLatest : l'agenda suit réellement les changements de période (range).
            range.flatMapLatest { (from, to) -> repository.observeOccurrences(from, to) }
                .collect { occ -> local.update { it.copy(occurrences = occ) } }
        }
        viewModelScope.launch { refreshSuggestions() }
    }

    fun setRange(from: LocalDate, to: LocalDate) { range.value = from to to }
    fun consumeError() = local.update { it.copy(errorKey = null) }
    fun consumeMessage() = local.update { it.copy(messageKey = null) }

    // ---- Planification ----
    fun planFromCatalog(entry: TaskCatalog.Entry) = launchResult {
        repository.savePlan(newPlan(entry.domain, entry.recurrence, state.value.from, catalogKey = entry.key, templateId = null))
    }

    fun planFromTemplate(template: TaskTemplate) = launchResult {
        repository.savePlan(newPlan(template.domain, template.recurrence, state.value.from, catalogKey = null, templateId = template.id))
    }

    fun planFromSuggestion(suggestion: TaskSuggestion) = launchResult {
        repository.savePlan(
            newPlan(
                domain = suggestion.domain,
                recurrence = TaskRecurrence.Once(suggestion.date.toEpochDay()),
                startDate = suggestion.date,
                catalogKey = suggestion.catalogKey,
                templateId = null,
            ),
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
            TaskWorker(id = newUuid(), name = name.trim(), role = role, phone = phone, notes = notes, active = true, createdAt = now, updatedAt = now, deletedAt = null),
        )
    }
    fun deleteWorker(id: String) = launchResult { repository.deleteWorker(id) }

    // ---- Exécution ----
    /**
     * Termine l'occurrence. Si une dépense est demandée (coût strictement positif), elle est
     * enregistrée D'ABORD via le port financier ; un échec annule la complétion (jamais silencieux).
     * [expenseLabel] = titre localisé de la tâche, résolu par l'écran (aucune ressource dans le VM).
     */
    fun completeOccurrence(
        occ: TaskOccurrence,
        cost: Double?,
        recordExpense: Boolean,
        expenseLabel: String,
    ) = launchResult {
        var expenseId: String? = null
        if (recordExpense && cost != null && cost > 0.0) {
            val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            when (val r = signals.recordExpense(cost, expenseLabel.trim(), today)) {
                is AppResult.Success -> expenseId = r.data
                is AppResult.Failure -> return@launchResult r
            }
        }
        repository.completeOccurrence(occ.id, cost, expenseId)
    }

    fun skipOccurrence(occ: TaskOccurrence) = launchResult {
        repository.setOccurrenceStatus(occ.id, TaskStatus.SKIPPED)
    }

    fun reopenOccurrence(occ: TaskOccurrence) = launchResult {
        repository.setOccurrenceStatus(occ.id, TaskStatus.PLANNED)
    }

    fun setOccurrenceStepDone(occ: TaskOccurrence, stepId: String, done: Boolean) = launchResult {
        repository.setStepDone(occ.id, stepId, done)
    }

    // ---- Suggestions (moteur pur, signaux lecture seule) ----
    private suspend fun refreshSuggestions() {
        val animals = signals.animals().first()
        val campaigns = signals.campaigns().first()
        val stocks = signals.stocks().first()
        val weighings = signals.weighings().first()
        val result = TaskSuggestionEngine.suggest(state.value.today, animals, campaigns, stocks, weighings)
        local.update { it.copy(suggestions = result) }
    }

    private fun newPlan(
        domain: TaskDomain,
        recurrence: TaskRecurrence,
        startDate: LocalDate,
        catalogKey: String?,
        templateId: String?,
    ): TaskPlan {
        val now = clock.now()
        return TaskPlan(
            id = newUuid(), catalogKey = catalogKey, templateId = templateId, titleOverride = null,
            domain = domain, recurrence = recurrence, startDate = startDate, graceDays = 0,
            reminderEnabled = true, assigneeId = null, lotId = null, active = true, notes = null,
            createdAt = now, updatedAt = now, deletedAt = null,
        )
    }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            when (val r = block()) {
                is AppResult.Success -> local.update { it.copy(busy = false, messageKey = "ta_saved") }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = r.error.messageKey) }
            }
        }
    }
}