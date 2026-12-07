package com.ovigest.feature.infrastructure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.InfrastructureRepository
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class InfrastructureUiState(
    val locations: List<FarmLocation> = emptyList(),
    val equipment: List<Equipment> = emptyList(),
    val tasks: List<MaintenanceTask> = emptyList(),
    val statusFilter: MaintenanceStatus? = null,
    val currencyCode: String = "TND",
    val errorKey: String? = null,
)

/**
 * Module Infrastructure : emplacements (CRUD via FlockRepository + suppression gardée),
 * équipements et maintenance planifiée (InfrastructureRepository).
 * La complétion d'une tâche peut générer une dépense dans la devise active (transactionnel).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InfrastructureViewModel @Inject constructor(
    private val repository: InfrastructureRepository,
    private val flockRepository: FlockRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {
    private val _errorKey = MutableStateFlow<String?>(null)
    private val statusFilter = MutableStateFlow<MaintenanceStatus?>(null)
    private val tasks = statusFilter.flatMapLatest { repository.observeTasks(it) }

    val state: StateFlow<InfrastructureUiState> = combine(
        flockRepository.observeLocations(),
        repository.observeEquipment(),
        tasks,
        combine(statusFilter, settingsRepository.observePreferences()) { filter, prefs -> filter to prefs.currencyCode },
        _errorKey,
    ) { locations, equipment, currentTasks, (filter, currency), error ->
        InfrastructureUiState(locations, equipment, currentTasks, filter, currency, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InfrastructureUiState())

    fun clearError() { _errorKey.value = null }
    fun setStatusFilter(status: MaintenanceStatus?) { statusFilter.value = status }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    // ---- Emplacements ----
    fun saveLocation(id: String?, name: String, kind: LocationKind, parentId: String?, capacityText: String) {
        if (name.isBlank()) { _errorKey.value = "error_location_name_required"; return }
        val capacity = capacityText.trim().toIntOrNull()
        if (capacityText.isNotBlank() && (capacity == null || capacity < 0)) { _errorKey.value = "error_cost_invalid"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { locId -> state.value.locations.firstOrNull { it.id == locId } }
            flockRepository.saveLocation(
                FarmLocation(id ?: newUuid(), name.trim(), kind, parentId, capacity, existing?.notes,
                    existing?.createdAt ?: now, now, null)
            )
        }
    }

    /** Suppression LOGIQUE refusée par le repository si l'emplacement est encore utilisé. */
    fun deleteLocation(id: String) = launchResult { repository.deleteLocation(id) }

    // ---- Équipements ----
    fun saveEquipment(id: String?, name: String, kind: EquipmentKind, locationId: String?, serial: String, purchaseDate: LocalDate?, costText: String) {
        if (name.isBlank()) { _errorKey.value = "error_equipment_name_required"; return }
        val cost = costText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        if (costText.isNotBlank() && (cost == null || cost < 0.0)) { _errorKey.value = "error_cost_invalid"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { eqId -> state.value.equipment.firstOrNull { it.id == eqId } }
            repository.saveEquipment(
                Equipment(id ?: newUuid(), name.trim(), kind, locationId, serial.trim().ifBlank { null },
                    purchaseDate, cost, existing?.notes, existing?.createdAt ?: now, now, null)
            )
        }
    }

    fun deleteEquipment(id: String) = launchResult { repository.deleteEquipment(id) }


    fun saveTask(id: String?, title: String, equipmentId: String?, locationId: String?, dueDate: LocalDate) {
        if (title.isBlank()) { _errorKey.value = "error_task_title_required"; return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { taskId -> state.value.tasks.firstOrNull { it.id == taskId } }
            repository.saveTask(
                MaintenanceTask(
                    id = id ?: newUuid(),
                    title = title.trim(),
                    equipmentId = equipmentId,
                    locationId = locationId,
                    dueDate = dueDate,
                    notes = existing?.notes,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
            )
        }
    }

    /** Complétion : dépense optionnelle dans la devise active (transaction unique côté repository). */
    fun completeTask(task: MaintenanceTask, date: LocalDate, costText: String, recordExpense: Boolean) {
        val cost = costText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        if (costText.isNotBlank() && (cost == null || cost < 0.0)) { _errorKey.value = "error_cost_invalid"; return }
        launchResult { repository.completeTask(task.id, date, cost, recordExpense, state.value.currencyCode) }
    }

    fun deleteTask(id: String) = launchResult { repository.deleteTask(id) }
}