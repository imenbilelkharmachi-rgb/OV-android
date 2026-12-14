package com.ovigest.feature.flock

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalExitRepository
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.usecase.SaveAnimalUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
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
    /** LOT SORTIES — statut de vie chargé à l'ouverture (null = création) : détection des transitions. */
    val originalLifeStatus: LifeStatus? = null,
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
 *
 * LOT SORTIES Cheptel — chemin unique vers le registre des sorties : toute transition
 * ALIVE → DEAD/CULLED/LOST passe par AnimalExitRepository.recordExit (sortie datée du jour,
 * événement, changelog) ; le retour à ALIVE annule la sortie active ; un changement entre
 * deux statuts de sortie remplace la sortie. Les éditions sans transition et les ventes
 * (SOLD) conservent STRICTEMENT le comportement historique. Chaque opération est atomique ;
 * le profil est enregistré après l'opération de sortie (la donnée de mortalité prime).
 */
@HiltViewModel
class AnimalEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val flockRepository: FlockRepository,
    breedRepository: BreedRepository,
    private val saveAnimal: SaveAnimalUseCase,
    private val exitRepository: AnimalExitRepository,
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
                        originalLifeStatus = null,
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
                        originalLifeStatus = existing.lifeStatus,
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
            val error = persistWithExits(animal, form.originalLifeStatus)
            if (error == null) {
                _state.update { it.copy(saving = false, saved = true) }
            } else {
                _state.update { it.copy(saving = false, errorKey = error) }
            }
        }
    }

    /**
     * LOT SORTIES — orchestre les opérations de sortie PUIS l'enregistrement du profil.
     * Retourne la messageKey d'erreur (ressource existante) ou null si tout a réussi.
     * Les transitions sans sortie (éditions courantes, SOLD) appellent saveAnimal tel quel.
     */
    private suspend fun persistWithExits(animal: Animal, original: LifeStatus?): String? {
        val target = animal.lifeStatus
        val exitStatuses = setOf(LifeStatus.DEAD, LifeStatus.CULLED, LifeStatus.LOST)
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

        // Transition vers un statut de sortie (création incluse, ou changement entre sorties).
        if (target in exitStatuses && original != target) {
            if (original in exitStatuses) {
                when (val undo = exitRepository.undoActiveExit(animal.id)) {
                    is AppResult.Failure -> return undo.error.messageKey
                    is AppResult.Success -> Unit
                }
            }
            // Le profil est d'abord enregistré avec le statut VIVANT (recordExit exige ALIVE).
            when (val saved = saveAnimal(animal.copy(lifeStatus = LifeStatus.ALIVE))) {
                is AppResult.Failure -> return saved.error.messageKey
                is AppResult.Success -> Unit
            }
            val kind = when (target) {
                LifeStatus.DEAD -> ExitKind.DEATH
                LifeStatus.CULLED -> ExitKind.CULLING
                else -> ExitKind.LOSS
            }
            return when (val exit = exitRepository.recordExit(animal.id, kind, today, null, null)) {
                is AppResult.Failure -> exit.error.messageKey
                is AppResult.Success -> null
            }
        }

        // Retour à ALIVE depuis un statut de sortie : annulation de la sortie active.
        if (target == LifeStatus.ALIVE && original in exitStatuses) {
            when (val undo = exitRepository.undoActiveExit(animal.id)) {
                is AppResult.Failure -> return undo.error.messageKey
                is AppResult.Success -> Unit
            }
        }

        // Cas nominal : aucune transition de sortie (comportement historique inchangé).
        return when (val saved = saveAnimal(animal)) {
            is AppResult.Failure -> saved.error.messageKey
            is AppResult.Success -> null
        }
    }

    private fun withParents(form: AnimalFormState, animals: List<Animal>): AnimalFormState = form.copy(
        mothers = AnimalFormRules.eligibleParents(animals, Sex.FEMALE, form.id, form.birthDate),
        fathers = AnimalFormRules.eligibleParents(animals, Sex.MALE, form.id, form.birthDate),
    )
}