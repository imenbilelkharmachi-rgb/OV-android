package com.ovigest.feature.flock

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.interop.NfcUid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.usecase.ObserveAnimalsUseCase
import com.ovigest.core.zootech.AgeClass
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class FlockListUiState(
    val loading: Boolean = true,
    val animals: List<Animal> = emptyList(),
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val filter: AnimalFilter = AnimalFilter(),
    val sort: FlockSort = FlockSort.CODE,
    val ageClass: AgeClass? = null,
    val summary: FlockListSummary = FlockListSummary(),
    val lotOccupancies: List<LotOccupancy> = emptyList(),
    val unassignedAlive: Int = 0,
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
    private val sort = MutableStateFlow(FlockSort.CODE)
    private val ageClass = MutableStateFlow<AgeClass?>(null)

    /**
     * LOT CHEPTEL+ — anti-rebond : la recherche texte attend 250 ms de calme avant
     * d'interroger Room (une requête par frappe auparavant) ; les filtres sans texte
     * (puces, sélecteurs, deep link vide) partent immédiatement. flatMapLatest annule
     * la requête précédente ; distinctUntilChanged évite les réémissions identiques.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val animals = filter
        .debounce { if (it.search.isNullOrBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
        .flatMapLatest { observeAnimals(it) }

    private data class References(
        val breeds: List<Breed>,
        val lots: List<Lot>,
        val allAnimals: List<Animal>,
    )

    /** Référentiels + cheptel COMPLET (non filtré) : l'occupation des lots ne dépend jamais des filtres de la liste. */
    private val references = combine(
        breedRepository.observeBreeds(),
        flockRepository.observeLots(),
        flockRepository.observeAnimals(),
    ) { breeds, lots, all -> References(breeds, lots, all) }

    private data class ViewOptions(val filter: AnimalFilter, val sort: FlockSort, val ageClass: AgeClass?)

    private val viewOptions = combine(filter, sort, ageClass) { f, s, a -> ViewOptions(f, s, a) }

    val state: StateFlow<FlockListUiState> = combine(
        animals, references, viewOptions,
    ) { list, refs, options ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val visible = FlockListLogic.applyView(list, options.ageClass, options.sort, today)
        FlockListUiState(
            loading = false,
            animals = visible,
            breeds = refs.breeds,
            lots = refs.lots,
            filter = options.filter,
            sort = options.sort,
            ageClass = options.ageClass,
            summary = FlockAnalytics.listSummary(visible),
            lotOccupancies = FlockAnalytics.lotOccupancies(refs.lots, refs.allAnimals),
            unassignedAlive = FlockAnalytics.unassignedAlive(refs.allAnimals),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FlockListUiState())

    fun setSearch(value: String) = filter.update { it.copy(search = value.ifBlank { null }) }
    fun setBreed(id: String?) = filter.update { it.copy(breedId = id) }
    fun setSex(sex: Sex?) = filter.update { it.copy(sex = sex) }
    fun setLifeStatus(status: LifeStatus?) = filter.update { it.copy(lifeStatus = status) }
    fun setLot(id: String?) = filter.update { it.copy(lotId = id) }
    fun setCategory(category: AnimalCategory?) = filter.update { it.copy(category = category) }
    fun setSort(value: FlockSort) { sort.value = value }
    fun setAgeClass(value: AgeClass?) { ageClass.value = value }

    /** « Effacer » remet à zéro les filtres SQL ET le filtre vue par classe d'âge (le tri est une préférence d'affichage, conservée). */
    fun clearFilters() {
        filter.value = AnimalFilter()
        ageClass.value = null
    }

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
     * LOT CHEPTEL+ : capacité négative refusée (garde VM, l'UI valide aussi le champ).
     */
    fun saveLot(id: String?, name: String, purpose: LotPurpose, capacity: Int?) {
        if (name.isBlank()) return
        if (capacity != null && capacity < 0) return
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

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}