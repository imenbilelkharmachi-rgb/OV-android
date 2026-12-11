package com.ovigest.feature.flock

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.*
import com.ovigest.core.domain.usecase.*
import com.ovigest.core.storage.ImportedFileCopier
import com.ovigest.core.storage.PrivateStorage
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.GrowthSummary
import com.ovigest.core.zootech.toWeightPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import javax.inject.Inject

data class ReproSummary(
    val matings: List<Mating> = emptyList(),
    val kindlings: List<Kindling> = emptyList(),
    val checks: List<PregnancyCheck> = emptyList(),
)

data class HealthSummary(
    val records: List<HealthRecord> = emptyList(),
    val treatments: List<Treatment> = emptyList(),
    val vaccinations: List<Vaccination> = emptyList(),
    val vaccines: List<Vaccine> = emptyList(),
)

@HiltViewModel
class AnimalDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val observeProfile: ObserveAnimalProfileUseCase,
    observeLotHistory: ObserveLotHistoryUseCase,
    observeReferenceNames: ObserveReferenceNamesUseCase,
    private val flockRepository: FlockRepository,
    private val growthRepository: GrowthRepository,
    private val attachmentRepository: AttachmentRepository,
    private val reproductionRepository: ReproductionRepository,
    private val healthRepository: HealthRepository,
    private val addWeighingUseCase: AddWeighingUseCase,
    private val transferAnimal: TransferAnimalUseCase,
    private val deleteAnimal: DeleteAnimalUseCase,
    private val fileCopier: ImportedFileCopier,
    private val storage: PrivateStorage,
    private val clock: AppClock,
) : ViewModel() {

    val animalId: String = savedStateHandle.toRoute<AnimalDetailRoute>().animalId

    val profile: StateFlow<AnimalProfile?> = observeProfile(animalId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lotHistory: StateFlow<List<AnimalLotHistory>> = observeLotHistory(animalId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val referenceNames: StateFlow<Map<String, String>> = observeReferenceNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * LOT CHEPTEL+ — maillons de généalogie partagés (une seule souscription Room) :
     * codes des parents ET descendants directs (mère/père = animal courant).
     */
    private val pedigreeLinks: StateFlow<List<PedigreeLink>> = flockRepository.observePedigreeLinks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val animalCodes: StateFlow<Map<String, String>> = pedigreeLinks
        .map { links -> links.associate { it.id to it.code } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Descendants (y compris vendus/morts/supprimés logiquement : lignée intacte). */
    val progeny: StateFlow<List<ProgenyEntry>> = combine(
        pedigreeLinks,
        flockRepository.observeAnimals(),
    ) { links, animals -> FlockAnalytics.progeny(animalId, links, animals) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lots: StateFlow<List<Lot>> = flockRepository.observeLots()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val repro: StateFlow<ReproSummary> = combine(
        reproductionRepository.observeMatingsForEwe(animalId),
        reproductionRepository.observeKindlingsForMother(animalId),
        reproductionRepository.observePregnancyChecks(animalId),
    ) { matings, kindlings, checks -> ReproSummary(matings, kindlings, checks) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReproSummary())

    /** LOT CHEPTEL+ : référentiel vaccins ajouté pour résoudre les noms (données déjà collectées, enfin affichées). */
    val health: StateFlow<HealthSummary> = combine(
        healthRepository.observeRecords(animalId),
        healthRepository.observeTreatments(animalId),
        healthRepository.observeVaccinations(animalId),
        healthRepository.observeVaccines(),
    ) { records, treatments, vaccinations, vaccines -> HealthSummary(records, treatments, vaccinations, vaccines) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthSummary())

    /**
     * Synthèse de croissance partagée avec le module Croissance (GrowthMetrics.summarize).
     * La distinction mesuré / estimé / calculé est préservée via toWeightPoint().
     */
    val metrics: StateFlow<GrowthSummary> = profile.map { p ->
        GrowthMetrics.summarize((p?.weighings ?: emptyList()).map { it.toWeightPoint() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GrowthSummary())

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted

    fun clearError() { _errorKey.value = null }

    fun attachmentFile(attachment: Attachment): File? =
        runCatching { storage.resolve(attachment.relativePath) }.getOrNull()?.takeIf { it.isFile }

    fun addWeighing(date: LocalDate, weightText: String, kind: WeightKind, stage: WeightStage) {
        val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
        if (weight == null || weight <= 0.0) { _errorKey.value = "error_weight_positive"; return }
        viewModelScope.launch {
            val now = clock.now()
            val result = addWeighingUseCase(Weighing(newUuid(), animalId, null, date, weight, kind, stage, null, now, now, null))
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    fun deleteWeighing(id: String) { viewModelScope.launch { growthRepository.deleteWeighing(id) } }

    fun importFile(uri: Uri, onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            when (val copied = fileCopier.import(uri)) {
                is AppResult.Success -> {
                    val file = copied.data
                    val kind = if (file.mimeType?.startsWith("image/") == true) AttachmentKind.PHOTO else AttachmentKind.DOCUMENT
                    val now = clock.now()
                    val result = attachmentRepository.saveAttachment(
                        Attachment(newUuid(), EntityTypes.ANIMAL, animalId, kind, file.fileName, file.relativePath, file.mimeType, file.sizeBytes, file.sha256, now, now, null)
                    )
                    if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
                }
                is AppResult.Failure -> _errorKey.value = copied.error.messageKey
            }
            onFinished()
        }
    }

    fun deleteAttachment(id: String) { viewModelScope.launch { attachmentRepository.deleteAttachment(id) } }

    fun transfer(toLotId: String?, reason: String?) {
        viewModelScope.launch {
            val result = transferAnimal(animalId, toLotId, reason?.ifBlank { null })
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    fun addName(name: String, language: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val now = clock.now()
            flockRepository.addName(AnimalName(newUuid(), animalId, language, name.trim(), true, now, now, null))
        }
    }

    fun deleteAnimal() {
        viewModelScope.launch {
            when (val result = deleteAnimal(animalId)) {
                is AppResult.Success -> _deleted.value = true
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
            }
        }
    }
}