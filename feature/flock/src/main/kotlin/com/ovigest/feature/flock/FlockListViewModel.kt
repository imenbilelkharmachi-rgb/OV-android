package com.ovigest.feature.flock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.usecase.ObserveAnimalsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FlockListUiState(
    val loading: Boolean = true,
    val animals: List<Animal> = emptyList(),
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val filter: AnimalFilter = AnimalFilter(),
)

@HiltViewModel
class FlockListViewModel @Inject constructor(
    observeAnimals: ObserveAnimalsUseCase,
    breedRepository: BreedRepository,
    private val flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val filter = MutableStateFlow(AnimalFilter())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val animals = filter.flatMapLatest { observeAnimals(it) }

    val state: StateFlow<FlockListUiState> = combine(
        animals, breedRepository.observeBreeds(), flockRepository.observeLots(), filter,
    ) { list, breeds, lots, currentFilter ->
        FlockListUiState(loading = false, animals = list, breeds = breeds, lots = lots, filter = currentFilter)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FlockListUiState())

    fun setSearch(value: String) = filter.update { it.copy(search = value.ifBlank { null }) }
    fun setBreed(id: String?) = filter.update { it.copy(breedId = id) }
    fun setSex(sex: Sex?) = filter.update { it.copy(sex = sex) }
    fun setLifeStatus(status: LifeStatus?) = filter.update { it.copy(lifeStatus = status) }
    fun setLot(id: String?) = filter.update { it.copy(lotId = id) }
    fun setCategory(category: AnimalCategory?) = filter.update { it.copy(category = category) }
    fun clearFilters() { filter.value = AnimalFilter() }

    /**
     * CORRECTIF A5 : édition d'un lot — préservation des champs non édités par le
     * formulaire (locationId, notes, createdAt). Un lot enrichi via synchronisation
     * ou restauration ne doit pas perdre ses données à la moindre édition de nom.
     * Pattern identique à savePartner / saveEquipment / saveMedication.
     * Le repository préserve createdAt et journalise CREATE ou UPDATE (upsert).
     */
    fun saveLot(id: String?, name: String, purpose: LotPurpose, capacity: Int?) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val now = clock.now()
            val existing = id?.let { lotId -> state.value.lots.firstOrNull { it.id == lotId } }
            flockRepository.saveLot(
                Lot(
                    id = id ?: newUuid(),
                    name = name.trim(),
                    purpose = purpose,
                    locationId = existing?.locationId,
                    capacity = capacity,
                    notes = existing?.notes,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    deletedAt = null,
                )
            )
        }
    }

    fun deleteLot(id: String) { viewModelScope.launch { flockRepository.deleteLot(id) } }
}