package com.ovigest.feature.infrastructure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Equipment
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.MaintenanceTask
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.InfrastructureRepository
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * État du module Infrastructure. [tasks] = tâches filtrées/triées pour l'affichage ;
 * [allTasks] = liste complète (historique par équipement, compteurs). [occupancies],
 * [equipmentSummaries] et [overview] sont calculés par InfrastructureAnalytics (pur).
 */
data class InfrastructureUiState(
    val locations: List<FarmLocation> = emptyList(),
    val equipment: List<Equipment> = emptyList(),
    val tasks: List<MaintenanceTask> = emptyList(),
    val statusFilter: MaintenanceStatus? = null,
    val currencyCode: String = "TND",
    val errorKey: String? = null,
    val allTasks: List<MaintenanceTask> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val occupancies: List<InfrastructureAnalytics.LocationOccupancy> = emptyList(),
    val equipmentSummaries: Map<String, InfrastructureAnalytics.EquipmentCostSummary> = emptyMap(),
    val overview: InfrastructureAnalytics.InfrastructureOverview = InfrastructureAnalytics.InfrastructureOverview(),
    val today: LocalDate = LocalDate.now(),
    val equipmentQuery: String = "",
    val equipmentKindFilter: EquipmentKind? = null,
    val urgencyFilter: InfrastructureAnalytics.MaintenanceUrgency? = null,
)

/**
 * Module Infrastructure : emplacements (CRUD via FlockRepository + suppression gardée),
 * équipements et maintenance planifiée (InfrastructureRepository). La complétion d'une
 * tâche peut générer une dépense dans la devise active (transactionnel).
 *
 * LOT INFRA+ : occupation des emplacements, urgence/report/annulation de maintenance,
 * planification de la prochaine intervention, coûts par équipement, recherche/filtres,
 * notes éditables. Toutes les écritures restent déléguées aux repositories (SyncWriter).
 */
@HiltViewModel
class InfrastructureViewModel @Inject constructor(
    private val repository: InfrastructureRepository,
    private val flockRepository: FlockRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val _errorKey = MutableStateFlow<String?>(null)
    private val statusFilter = MutableStateFlow<MaintenanceStatus?>(null)
    private val urgencyFilter = MutableStateFlow<InfrastructureAnalytics.MaintenanceUrgency?>(null)
    private val equipmentQuery = MutableStateFlow("")
    private val equipmentKindFilter = MutableStateFlow<EquipmentKind?>(null)

    private data class CoreData(
        val locations: List<FarmLocation>,
        val equipment: List<Equipment>,
        val tasks: List<MaintenanceTask>,
        val animals: List<Animal>,
        val lots: List<Lot>,
    )

    private data class Controls(
        val statusFilter: MaintenanceStatus?,
        val urgencyFilter: InfrastructureAnalytics.MaintenanceUrgency?,
        val equipmentQuery: String,
        val equipmentKindFilter: EquipmentKind?,
        val currencyCode: String,
    )

    val state: StateFlow<InfrastructureUiState> = combine(
        combine(
            flockRepository.observeLocations(),
            repository.observeEquipment(),
            repository.observeTasks(),
            flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
            flockRepository.observeLots(),
        ) { locations, equipment, tasks, animals, lots ->
            CoreData(locations, equipment, tasks, animals, lots)
        },
        combine(
            statusFilter,
            urgencyFilter,
            equipmentQuery,
            equipmentKindFilter,
            settingsRepository.observePreferences(),
        ) { status, urgency, query, kind, prefs ->
            Controls(status, urgency, query, kind, prefs.currencyCode)
        },
        _errorKey,
    ) { core, controls, error ->
        buildState(core, controls, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InfrastructureUiState())

    private fun buildState(core: CoreData, controls: Controls, error: String?): InfrastructureUiState {
        val today = clock.now().atZone(ZoneId.systemDefault()).toLocalDate()
        val occupancies = InfrastructureAnalytics.locationOccupancies(
            core.locations, core.lots, core.animals, core.equipment, core.tasks, today,
        )
        val overview = InfrastructureAnalytics.overview(
            occupancies, core.animals, core.lots, core.equipment, core.tasks, today,
        )
        val summaries = InfrastructureAnalytics.equipmentSummaries(core.equipment, core.tasks)
        val visibleTasks = InfrastructureAnalytics.sortTasks(
            InfrastructureAnalytics.filterTasks(core.tasks, controls.statusFilter, controls.urgencyFilter, today),
        )
        val visibleEquipment = InfrastructureAnalytics.searchEquipment(
            core.equipment, controls.equipmentQuery, controls.equipmentKindFilter,
        )
        return InfrastructureUiState(
            locations = core.locations,
            equipment = visibleEquipment,
            tasks = visibleTasks,
            statusFilter = controls.statusFilter,
            currencyCode = controls.currencyCode,
            errorKey = error,
            allTasks = core.tasks,
            lots = core.lots,
            occupancies = occupancies,
            equipmentSummaries = summaries,
            overview = overview,
            today = today,
            equipmentQuery = controls.equipmentQuery,
            equipmentKindFilter = controls.equipmentKindFilter,
            urgencyFilter = controls.urgencyFilter,
        )
    }

    fun clearError() { _errorKey.value = null }

    /** Filtre statut (exclusif avec le filtre urgence). */
    fun setStatusFilter(status: MaintenanceStatus?) {
        statusFilter.value = status
        if (status != null) urgencyFilter.value = null
    }

    /** Filtre urgence (OVERDUE / DUE_SOON), exclusif avec le filtre statut. */
    fun setUrgencyFilter(urgency: InfrastructureAnalytics.MaintenanceUrgency?) {
        urgencyFilter.value = urgency
        if (urgency != null) statusFilter.value = null
    }

    fun setEquipmentQuery(query: String) { equipmentQuery.value = query }
    fun setEquipmentKindFilter(kind: EquipmentKind?) { equipmentKindFilter.value = kind }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    // ---- Emplacements ----

    fun saveLocation(
        id: String?,
        name: String,
        kind: LocationKind,
        parentId: String?,
        capacityText: String,
        notes: String = "",
    ) {
        if (name.isBlank()) { _errorKey.value = "error_location_name_required"; return }
        val capacity = capacityText.trim().toIntOrNull()
        if (capacityText.isNotBlank() && (capacity == null || capacity < 0)) {
            _errorKey.value = "infra_error_capacity_invalid"; return
        }
        launchResult {
            val now = clock.now()
            val existing = id?.let { locId -> state.value.locations.firstOrNull { it.id == locId } }
            flockRepository.saveLocation(
                FarmLocation(
                    id = id ?: newUuid(), name = name.trim(), kind = kind, parentId = parentId,
                    capacity = capacity, notes = notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                ),
            )
        }
    }

    /** Suppression LOGIQUE refusée par le repository si l'emplacement est encore utilisé. */
    fun deleteLocation(id: String) = launchResult { repository.deleteLocation(id) }

    // ---- Équipements ----

    fun saveEquipment(
        id: String?,
        name: String,
        kind: EquipmentKind,
        locationId: String?,
        serial: String,
        purchaseDate: LocalDate?,
        costText: String,
        notes: String = "",
    ) {
        if (name.isBlank()) { _errorKey.value = "error_equipment_name_required"; return }
        val cost = costText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        if (costText.isNotBlank() && (cost == null || cost < 0.0)) { _errorKey.value = "error_cost_invalid"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { eqId -> state.value.equipment.firstOrNull { it.id == eqId } }
            repository.saveEquipment(
                Equipment(
                    id = id ?: newUuid(), name = name.trim(), kind = kind, locationId = locationId,
                    serialNumber = serial.trim().ifBlank { null }, purchaseDate = purchaseDate,
                    purchaseCost = cost, notes = notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                ),
            )
        }
    }

    fun deleteEquipment(id: String) = launchResult { repository.deleteEquipment(id) }

    // ---- Maintenance ----

    fun saveTask(
        id: String?,
        title: String,
        equipmentId: String?,
        locationId: String?,
        dueDate: LocalDate,
        notes: String = "",
    ) {
        if (title.isBlank()) { _errorKey.value = "error_task_title_required"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { taskId -> state.value.allTasks.firstOrNull { it.id == taskId } }
            repository.saveTask(
                MaintenanceTask(
                    id = id ?: newUuid(),
                    title = title.trim(),
                    equipmentId = equipmentId,
                    locationId = locationId,
                    dueDate = dueDate,
                    notes = notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                ),
            )
        }
    }

    /**
     * Complétion : dépense optionnelle dans la devise active (transaction unique côté
     * repository). Si [nextDueDate] est fourni (doit être postérieur à [date]), une
     * NOUVELLE tâche planifiée est créée après succès avec même intitulé/équipement/
     * emplacement/notes. Deux transactions distinctes : la complétion reste acquise même
     * si la planification suivante échoue (l'erreur est alors surfaced).
     */
    fun completeTask(
        task: MaintenanceTask,
        date: LocalDate,
        costText: String,
        recordExpense: Boolean,
        nextDueDate: LocalDate? = null,
    ) {
        val cost = costText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        if (costText.isNotBlank() && (cost == null || cost < 0.0)) { _errorKey.value = "error_cost_invalid"; return }
        if (nextDueDate != null && !nextDueDate.isAfter(date)) {
            _errorKey.value = "infra_error_next_due_past"; return
        }
        viewModelScope.launch {
            val result = repository.completeTask(task.id, date, cost, recordExpense, state.value.currencyCode)
            if (result is AppResult.Failure) {
                _errorKey.value = result.error.messageKey
                return@launch
            }
            if (nextDueDate != null) {
                val now = clock.now()
                val followUp = repository.saveTask(
                    MaintenanceTask(
                        id = newUuid(), title = task.title, equipmentId = task.equipmentId,
                        locationId = task.locationId, dueDate = nextDueDate, notes = task.notes,
                        createdAt = now, updatedAt = now,
                    ),
                )
                if (followUp is AppResult.Failure) _errorKey.value = followUp.error.messageKey
            }
        }
    }

    /** Annulation métier (PLANNED → CANCELLED) : historique conservé, aucune dépense. */
    fun cancelTask(task: MaintenanceTask) = launchResult { repository.cancelTask(task.id) }

    /** Report rapide d'une tâche planifiée (+7 j / +30 j). Le statut est préservé. */
    fun postponeTask(task: MaintenanceTask, days: Long) {
        if (task.status != MaintenanceStatus.PLANNED) return
        launchResult { repository.saveTask(task.copy(dueDate = task.dueDate.plusDays(days))) }
    }

    fun deleteTask(id: String) = launchResult { repository.deleteTask(id) }
}