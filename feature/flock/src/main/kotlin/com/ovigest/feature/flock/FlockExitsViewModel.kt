package com.ovigest.feature.flock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.repository.AnimalExitRepository
import com.ovigest.core.domain.repository.FlockRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** État de l'onglet Sorties. [summary] null tant que le chargement n'est pas terminé. */
data class FlockExitsUiState(
    val loading: Boolean = true,
    val rows: List<FlockExitAnalytics.ExitRow> = emptyList(),
    val summary: FlockExitAnalytics.ExitSummary? = null,
    val aliveAnimals: List<Animal> = emptyList(),
    val errorKey: String? = null,
    val savedTick: Int = 0,
)

/**
 * LOT SORTIES Cheptel — présentation de l'onglet Sorties. Réutilise FlockExitAnalytics
 * (moteur pur) et AnimalExitRepository (écritures transactionnelles). Fenêtre d'analyse
 * glissante de 365 jours (documentée) ; le registre, lui, couvre toutes les dates.
 * Aucun composant générique dupliqué : les calculs restent dans le moteur.
 */
@HiltViewModel
class FlockExitsViewModel @Inject constructor(
    private val exitRepository: AnimalExitRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private data class ActionState(val errorKey: String? = null, val savedTick: Int = 0)
    private val actionState = MutableStateFlow(ActionState())

    private val data = combine(
        exitRepository.observeExits(),
        flockRepository.observeAnimals(),
        flockRepository.observeLots(),
    ) { exits, animals, lots ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val from = today.minusDays(WINDOW_DAYS)
        FlockExitsUiState(
            loading = false,
            rows = FlockExitAnalytics.registry(exits, animals, lots),
            summary = FlockExitAnalytics.summarize(exits, animals, lots, from, today, today),
            aliveAnimals = animals
                .filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
                .sortedBy { it.internalCode },
        )
    }

    val state: StateFlow<FlockExitsUiState> = combine(data, actionState) { base, action ->
        base.copy(errorKey = action.errorKey, savedTick = action.savedTick)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FlockExitsUiState())

    fun recordExit(
        animalId: String,
        kind: ExitKind,
        exitDate: LocalDate,
        cause: ExitCause?,
        notes: String?,
    ) {
        viewModelScope.launch {
            when (val result = exitRepository.recordExit(animalId, kind, exitDate, cause, notes)) {
                is AppResult.Success -> actionState.update {
                    it.copy(errorKey = null, savedTick = it.savedTick + 1)
                }
                is AppResult.Failure -> actionState.update { it.copy(errorKey = result.error.messageKey) }
            }
        }
    }

    fun undoExit(exitId: String) {
        viewModelScope.launch {
            when (val result = exitRepository.undoExit(exitId)) {
                is AppResult.Success -> actionState.update { it.copy(errorKey = null) }
                is AppResult.Failure -> actionState.update { it.copy(errorKey = result.error.messageKey) }
            }
        }
    }

    fun clearError() = actionState.update { it.copy(errorKey = null) }

    private companion object {
        const val WINDOW_DAYS = 365L
    }
}