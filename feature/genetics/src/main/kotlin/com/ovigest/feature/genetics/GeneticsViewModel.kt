package com.ovigest.feature.genetics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.MatingRiskAssessment
import com.ovigest.core.zootech.PedigreeAnimal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GeneticsUiState(
    val breeds: List<Breed> = emptyList(),
    val pedigree: Map<String, PedigreeAnimal> = emptyMap(),
    /** Codes lisibles de TOUS les animaux (y compris supprimés logiquement : lignées intactes). */
    val codes: Map<String, String> = emptyMap(),
    val sires: List<Pair<String, String>> = emptyList(),
    val dams: List<Pair<String, String>> = emptyList(),
    val selectedAnimalId: String? = null,
    val sireId: String? = null,
    val damId: String? = null,
    val assessment: MatingRiskAssessment? = null,
    val errorKey: String? = null,
)

@HiltViewModel
class GeneticsViewModel @Inject constructor(
    private val breedRepository: BreedRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    /** État local (sélections, évaluation, erreur) — combiné aux flux Room. */
    private data class Local(
        val selectedAnimalId: String? = null,
        val sireId: String? = null,
        val damId: String? = null,
        val assessment: MatingRiskAssessment? = null,
        val errorKey: String? = null,
    )

    private val local = MutableStateFlow(Local())

    val state: StateFlow<GeneticsUiState> = combine(
        breedRepository.observeBreeds(),
        flockRepository.observeAnimals(),
        flockRepository.observePedigreeLinks(),
        local,
    ) { breeds, animals, links, loc ->
        GeneticsUiState(
            breeds = breeds,
            pedigree = links.associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) },
            codes = links.associate { it.id to it.code },
            sires = animals
                .filter { it.sex == Sex.MALE && it.lifeStatus == LifeStatus.ALIVE }
                .map { it.id to it.internalCode },
            dams = animals
                .filter { it.sex == Sex.FEMALE && it.lifeStatus == LifeStatus.ALIVE }
                .map { it.id to it.internalCode },
            selectedAnimalId = loc.selectedAnimalId,
            sireId = loc.sireId,
            damId = loc.damId,
            assessment = loc.assessment,
            errorKey = loc.errorKey,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GeneticsUiState())

    fun selectAnimal(id: String?) = local.update { it.copy(selectedAnimalId = id) }
    fun selectSire(id: String?) = local.update { it.copy(sireId = id, assessment = null) }
    fun selectDam(id: String?) = local.update { it.copy(damId = id, assessment = null) }
    fun clearError() = local.update { it.copy(errorKey = null) }

    /** Évaluation d'accouplement : consanguinité attendue du produit (Wright), seuils 6,25 % / 12,5 %. */
    fun assess() {
        val current = state.value
        val sire = current.sireId ?: return
        val dam = current.damId ?: return
        local.update { it.copy(assessment = GeneticsMetrics.assessMatingRisk(sire, dam, current.pedigree)) }
    }

    fun saveBreed(id: String?, name: String, origin: String, gestationDays: Int) {
        viewModelScope.launch {
            val now = clock.now()
            val existing = id?.let { breedRepository.getBreed(it) }
            val breed = Breed(
                id = id ?: newUuid(),
                name = name.trim(),
                origin = origin.trim().ifBlank { null },
                gestationLengthDays = gestationDays,
                notes = existing?.notes,
                isPreloaded = existing?.isPreloaded ?: false,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            val result = breedRepository.saveBreed(breed)
            if (result is AppResult.Failure) local.update { it.copy(errorKey = result.error.messageKey) }
        }
    }

    /** Suppression LOGIQUE (tombstone) : la race reste synchronisable. */
    fun deleteBreed(id: String) {
        viewModelScope.launch {
            val result = breedRepository.deleteBreed(id)
            if (result is AppResult.Failure) local.update { it.copy(errorKey = result.error.messageKey) }
        }
    }
}