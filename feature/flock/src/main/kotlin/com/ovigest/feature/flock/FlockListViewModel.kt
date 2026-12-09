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
import androidx.navigation.toRoute
import com.ovigest.core.common.interop.NfcUid
import androidx.lifecycle.SavedStateHandle

data class FlockListUiState(
    val loading: Boolean = true,
    val animals: List<Animal> = emptyList(),
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val filter: AnimalFilter = AnimalFilter(),
)

@HiltViewModel
class FlockListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeAnimals: ObserveAnimalsUseCase,
    breedRepository: BreedRepository,
    private val flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    /**
     * LOT INTEROP — recherche initiale transmise par lien profond
     * (`ovigest://flock?search=…`, recherche express du tableau de bord).
     * Absente : filtre vide, comportement historique inchangé.
     */
    private val filter = MutableStateFlow(
        AnimalFilter(search = savedStateHandle.toRoute<FlockRoute>().search?.ifBlank { null }),
    )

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
     * LOT INTEROP — recherche par badge NFC scanné.
     * 1. Recherche SQL large (le DAO couvre internalCode/boucle/RFID/QR/noms).
     * 2. Priorité à la correspondance RFID NORMALISÉE (NfcUid : hex casse/séparateurs,
     *    repli exact pour les codes décimaux propriétaires) — jamais de devinette.
     * 3. À défaut, résultat unique seulement si la recherche est sans ambiguïté.
     */
    fun findByBadge(uid: String, onFound: (String) -> Unit, onNotFound: () -> Unit) {
        viewModelScope.launch {
            val candidates = flockRepository.observeAnimals(AnimalFilter(search = uid)).first()
            val match = candidates.firstOrNull { NfcUid.matches(it.rfidCode, uid) }
                ?: candidates.singleOrNull()
            if (match != null) onFound(match.id) else onNotFound()
        }
    }

    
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