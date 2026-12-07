package com.ovigest.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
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

data class HealthUiState(
    val codes: Map<String, String> = emptyMap(),
    val animals: List<Pair<String, String>> = emptyList(),
    val locations: List<FarmLocation> = emptyList(),
    val treatments: List<Treatment> = emptyList(),
    val withdrawals: List<Treatment> = emptyList(),
    val medications: List<Medication> = emptyList(),
    val vaccines: List<Vaccine> = emptyList(),
    val vaccinationsDue: List<Vaccination> = emptyList(),
    val records: List<HealthRecord> = emptyList(),
    val coprology: List<CoprologyTest> = emptyList(),
    val quarantines: List<Quarantine> = emptyList(),
    val errorKey: String? = null,
)

/**
 * Module Santé : toutes les écritures passent par HealthRepository
 * (transaction + changelog + tombstones + alertes calculées).
 */
@HiltViewModel
class HealthViewModel @Inject constructor(
    private val repository: HealthRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val today: LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val _errorKey = MutableStateFlow<String?>(null)

    private data class CareData(
        val treatments: List<Treatment>,
        val withdrawals: List<Treatment>,
        val medications: List<Medication>,
        val vaccines: List<Vaccine>,
        val vaccinationsDue: List<Vaccination>,
    )

    private data class ObservationData(
        val records: List<HealthRecord>,
        val coprology: List<CoprologyTest>,
        val quarantines: List<Quarantine>,
    )

    private data class ReferenceData(
        val codes: Map<String, String>,
        val animals: List<Pair<String, String>>,
        val locations: List<FarmLocation>,
    )

    val state: StateFlow<HealthUiState> = combine(
        combine(
            repository.observeRecentTreatments(100),
            repository.observeActiveWithdrawals(today),
            repository.observeMedications(),
            repository.observeVaccines(),
            repository.observeVaccinationsDue(today.plusDays(60)),
        ) { treatments, withdrawals, medications, vaccines, due ->
            CareData(treatments, withdrawals, medications, vaccines, due)
        },
        combine(
            repository.observeRecentRecords(100),
            repository.observeRecentCoprology(100),
            repository.observeQuarantines(),
        ) { records, coprology, quarantines -> ObservationData(records, coprology, quarantines) },
        combine(
            flockRepository.observePedigreeLinks(),
            flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
            flockRepository.observeLocations(),
        ) { links, animals, locations ->
            ReferenceData(
                codes = links.associate { it.id to it.code },
                animals = animals.map { it.id to it.internalCode },
                locations = locations,
            )
        },
        _errorKey,
    ) { care, observations, refs, error ->
        HealthUiState(
            codes = refs.codes, animals = refs.animals, locations = refs.locations,
            treatments = care.treatments, withdrawals = care.withdrawals,
            medications = care.medications, vaccines = care.vaccines, vaccinationsDue = care.vaccinationsDue,
            records = observations.records, coprology = observations.coprology, quarantines = observations.quarantines,
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthUiState())

    fun clearError() { _errorKey.value = null }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
        }
    }

    // ---- Traitements (délais d'attente CALCULÉS par le repository + alerte) ----

    fun saveTreatment(
        animalId: String, medicationId: String?, name: String,
        doseText: String, unit: String, route: AdministrationRoute?,
        start: LocalDate, durationText: String, meatText: String, milkText: String,
        prescriber: String, notes: String,
    ) {
        if (name.isBlank()) { _errorKey.value = "error_treatment_name_required"; return }
        val dose = doseText.trim().replace(',', '.').toDoubleOrNull()
        if (doseText.isNotBlank() && (dose == null || dose <= 0.0)) { _errorKey.value = "error_quantity_positive"; return }
        val duration = durationText.trim().toIntOrNull()
        if (durationText.isNotBlank() && duration == null) { _errorKey.value = "error_duration_invalid"; return }
        val meat = meatText.trim().toIntOrNull()
        val milk = milkText.trim().toIntOrNull()
        if ((meatText.isNotBlank() && meat == null) || (milkText.isNotBlank() && milk == null)) {
            _errorKey.value = "error_withdrawal_invalid"; return
        }
        launchResult {
            val now = clock.now()
            repository.recordTreatment(
                Treatment(
                    id = newUuid(), animalId = animalId, healthRecordId = null, medicationId = medicationId,
                    medicationName = name.trim(), doseAmount = dose, doseUnit = unit.trim().ifBlank { null },
                    route = route, startDate = start, durationDays = duration,
                    withdrawalMeatDays = meat, withdrawalMilkDays = milk,
                    withdrawalMeatUntil = null, withdrawalMilkUntil = null,
                    prescribedBy = prescriber.trim().ifBlank { null }, protocolRef = null,
                    notes = notes.trim().ifBlank { null }, createdAt = now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    /** Suppression LOGIQUE : tombstone + changelog + résolution des alertes d'attente. */
    fun deleteTreatment(id: String) = launchResult { repository.deleteTreatment(id) }

    fun saveMedication(id: String?, name: String, ingredient: String, unit: String, meatText: String, milkText: String) {
        if (name.isBlank()) { _errorKey.value = "error_medication_name_required"; return }
        val meat = meatText.trim().toIntOrNull()
        val milk = milkText.trim().toIntOrNull()
        if ((meatText.isNotBlank() && meat == null) || (milkText.isNotBlank() && milk == null)) {
            _errorKey.value = "error_withdrawal_invalid"; return
        }
        val existing = state.value.medications.firstOrNull { it.id == id }
        launchResult {
            val now = clock.now()
            repository.saveMedication(
                Medication(
                    id = id ?: newUuid(), name = name.trim(),
                    activeIngredient = ingredient.trim().ifBlank { null },
                    defaultWithdrawalMeatDays = meat, defaultWithdrawalMilkDays = milk,
                    unit = unit.trim().ifBlank { null }, notes = existing?.notes,
                    createdAt = existing?.createdAt ?: now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    // ---- Vaccins & vaccinations (rappel CALCULÉ + alerte) ----

    fun addVaccine(name: String, disease: String, revaccText: String) {
        val revacc = revaccText.trim().toIntOrNull()
        if (revaccText.isNotBlank() && revacc == null) { _errorKey.value = "error_duration_invalid"; return }
        launchResult {
            val now = clock.now()
            repository.addVaccine(
                Vaccine(
                    id = newUuid(), name = name.trim(), disease = disease.trim(),
                    revaccinationDays = revacc, notes = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    fun addVaccination(
        animalId: String, vaccineId: String, date: LocalDate,
        batch: String, nextDue: LocalDate?, administeredBy: String,
    ) = launchResult {
        val now = clock.now()
        repository.addVaccination(
            Vaccination(
                id = newUuid(), animalId = animalId, vaccineId = vaccineId, vaccinationDate = date,
                batchNumber = batch.trim().ifBlank { null }, nextDueDate = nextDue,
                administeredBy = administeredBy.trim().ifBlank { null }, notes = null,
                createdAt = now, updatedAt = now, deletedAt = null,
            )
        )
    }

    fun deleteVaccination(id: String) = launchResult { repository.deleteVaccination(id) }

    // ---- Dossier sanitaire (append-only) ----

    fun addRecord(
        animalId: String, date: LocalDate, type: HealthRecordType,
        symptomsText: String, diagnosis: String, vet: String, notes: String,
    ) = launchResult {
        val now = clock.now()
        repository.addRecord(
            HealthRecord(
                id = newUuid(), animalId = animalId, recordDate = date, type = type,
                symptoms = symptomsText.split(',').map { it.trim() }.filter { it.isNotBlank() },
                diagnosis = diagnosis.trim().ifBlank { null }, veterinarian = vet.trim().ifBlank { null },
                notes = notes.trim().ifBlank { null }, createdAt = now, updatedAt = now, deletedAt = null,
            )
        )
    }

    // ---- Coprologie (OPG + FAMACHA 1–5, validé par le repository) ----

    fun addCoprology(animalId: String, date: LocalDate, epgText: String, method: String, famacha: Int?) {
        val epg = epgText.trim().toIntOrNull()
        if (epgText.isNotBlank() && epg == null) { _errorKey.value = "error_epg_invalid"; return }
        launchResult {
            val now = clock.now()
            repository.addCoprology(
                CoprologyTest(
                    id = newUuid(), animalId = animalId, testDate = date, epg = epg,
                    method = method.trim().ifBlank { null }, famachaScore = famacha, notes = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
            )
        }
    }

    // ---- Quarantaine ----

    fun addQuarantine(animalId: String, locationId: String?, start: LocalDate, plannedEnd: LocalDate?, reason: String) = launchResult {
        val now = clock.now()
        repository.addQuarantine(
            Quarantine(
                id = newUuid(), animalId = animalId, locationId = locationId,
                startDate = start, plannedEndDate = plannedEnd, actualEndDate = null,
                status = QuarantineStatus.ACTIVE, reason = reason.trim().ifBlank { null }, notes = null,
                createdAt = now, updatedAt = now, deletedAt = null,
            )
        )
    }

    /** Libération : actualEndDate par défaut = aujourd'hui, alerte résolue, événement journalisé. */
    fun releaseQuarantine(quarantine: Quarantine) = launchResult {
        repository.updateQuarantine(quarantine.copy(status = QuarantineStatus.RELEASED))
    }
}