package com.ovigest.feature.flock

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.usecase.SaveAnimalUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class AnimalFormState(
    val id: String? = null,
    val internalCode: String = "",
    val earTag: String = "",
    val rfid: String = "",
    val qr: String = "",
    val breedId: String? = null,
    val sex: Sex = Sex.FEMALE,
    val birthDate: LocalDate? = null,
    val birthWeight: String = "",
    val category: AnimalCategory = AnimalCategory.BREEDING_EWE,
    val physio: PhysiologicalStatus = PhysiologicalStatus.OPEN,
    val lifeStatus: LifeStatus = LifeStatus.ALIVE,
    val motherId: String? = null,
    val fatherId: String? = null,
    val lotId: String? = null,
    val locationId: String? = null,
    val notes: String = "",
    val loading: Boolean = true,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val errorKey: String? = null,
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val locations: List<FarmLocation> = emptyList(),
    val mothers: List<Animal> = emptyList(),
    val fathers: List<Animal> = emptyList(),
)

/**
 * LOT CHEPTEL+ — formulaire animal assisté et cohérent :
 * - suggestion de code interne libre à la création (éditable, anti-doublon) ;
 * - normalisation automatique catégorie/physiologie quand le sexe change ;
 * - candidats parents recalculés à chaque changement de date de naissance
 *   (parent né après l'enfant exclu ; parents décédés/vendus conservés : la
 *   généalogie ne dépend pas du statut de vie, contrat du repository) ;
 * - garde finale avant écriture (cohérence sexe/catégorie/physiologie, âge des
 *   parents, poids fini strictement positif). Les gardes d'unicité, de sexe des
 *   parents et d'anti-cycle restent la responsabilité du repository (jamais dupliquées).
 */
@HiltViewModel
class AnimalEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val flockRepository: FlockRepository,
    breedRepository: BreedRepository,
    private val saveAnimal: SaveAnimalUseCase,
    private val clock: AppClock,
) : ViewModel() {
    private val animalId: String? = savedStateHandle.toRoute<AnimalEditRoute>().animalId
    private val _state = MutableStateFlow(AnimalFormState())
    val state: StateFlow<AnimalFormState> = _state
    private val allAnimals = MutableStateFlow<List<Animal>>(emptyList())

    init {
        viewModelScope.launch {
            combine(
                breedRepository.observeBreeds(),
                flockRepository.observeLots(),
                flockRepository.observeLocations(),
                flockRepository.observeAnimals(),
            ) { breeds, lots, locations, animals ->
                allAnimals.value = animals
                _state.update { current ->
                    withParents(current.copy(breeds = breeds, lots = lots, locations = locations), animals)
                }
            }.collect()
        }
        viewModelScope.launch {
            val existing = animalId?.let { flockRepository.getAnimal(it) }
            val suggestion = if (existing == null && animalId == null) {
                AnimalFormRules.nextInternalCode(
                    flockRepository.observeAnimals().first().map { it.internalCode },
                )
            } else null
            _state.update { current ->
                val loaded = if (existing == null) {
                    current.copy(
                        loading = false, id = animalId,
                        internalCode = suggestion ?: current.internalCode,
                    )
                } else {
                    current.copy(
                        loading = false, id = existing.id, internalCode = existing.internalCode,
                        earTag = existing.earTag.orEmpty(), rfid = existing.rfidCode.orEmpty(), qr = existing.qrCode.orEmpty(),
                        breedId = existing.breedId, sex = existing.sex, birthDate = existing.birthDate,
                        birthWeight = existing.birthWeightKg?.toString() ?: "", category = existing.category,
                        physio = existing.physiologicalStatus, lifeStatus = existing.lifeStatus,
                        motherId = existing.motherId, fatherId = existing.fatherId,
                        lotId = existing.lotId, locationId = existing.locationId, notes = existing.notes.orEmpty(),
                    )
                }
                withParents(loaded, allAnimals.value)
            }
        }
    }

    fun update(transform: (AnimalFormState) -> AnimalFormState) = _state.update { current ->
        val next = transform(current)
        val category = AnimalFormRules.adjustCategory(next.sex, next.category)
        val normalized = next.copy(
            category = category,
            physio = AnimalFormRules.adjustPhysio(next.sex, category, next.physio),
            errorKey = null,
        )
        withParents(normalized, allAnimals.value)
    }

    fun save() {
        val form = _state.value
        val weight = AnimalFormRules.parsePositiveWeight(form.birthWeight)
        if (form.birthWeight.isNotBlank() && weight == null) {
            _state.update { it.copy(errorKey = "error_weight_positive") }
            return
        }
        AnimalFormRules.consistencyErrorKey(form.sex, form.category, form.physio)?.let { key ->
            _state.update { it.copy(errorKey = key) }
            return
        }
        val byId = allAnimals.value.associateBy { it.id }
        AnimalFormRules.parentBirthError(
            childBirthDate = form.birthDate,
            mother = form.motherId?.let { byId[it] },
            father = form.fatherId?.let { byId[it] },
        )?.let { key ->
            _state.update { it.copy(errorKey = key) }
            return
        }
        val now = clock.now()
        val animal = Animal(
            id = form.id ?: newUuid(),
            internalCode = form.internalCode.trim(),
            earTag = form.earTag.trim().ifBlank { null },
            rfidCode = form.rfid.trim().ifBlank { null },
            qrCode = form.qr.trim().ifBlank { null },
            species = Species.SHEEP,
            breedId = form.breedId,
            sex = form.sex,
            birthDate = form.birthDate,
            birthWeightKg = weight,
            category = form.category,
            physiologicalStatus = form.physio,
            lifeStatus = form.lifeStatus,
            motherId = form.motherId,
            fatherId = form.fatherId,
            lotId = form.lotId,
            locationId = form.locationId,
            notes = form.notes.trim().ifBlank { null },
            createdAt = now, updatedAt = now, deletedAt = null,
        )
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorKey = null) }
            when (val result = saveAnimal(animal)) {
                is AppResult.Success -> _state.update { it.copy(saving = false, saved = true) }
                is AppResult.Failure -> _state.update { it.copy(saving = false, errorKey = result.error.messageKey) }
            }
        }
    }

    private fun withParents(form: AnimalFormState, animals: List<Animal>): AnimalFormState = form.copy(
        mothers = AnimalFormRules.eligibleParents(animals, Sex.FEMALE, form.id, form.birthDate),
        fathers = AnimalFormRules.eligibleParents(animals, Sex.MALE, form.id, form.birthDate),
    )
}