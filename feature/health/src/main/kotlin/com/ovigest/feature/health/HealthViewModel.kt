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
    /**
     * LOT H4 — date du jour dérivée de l'horloge injectable à CHAQUE recomposition
     * (pattern ProductionViewModel / GrowthViewModel). Plus de LocalDate.now() hors
     * horloge dans le module : les dérivations du Pilotage utilisent cette valeur.
     */
    val today: LocalDate = LocalDate.now(),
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
    /** LOT H5 — vues bornées exactes pour le Pilotage (fin de la troncature à 100 actes). */
    val insightTreatments: List<Treatment> = emptyList(),
    val insightRecords: List<HealthRecord> = emptyList(),
    val insightCoprology: List<CoprologyTest> = emptyList(),
    val latestVaccinations: List<Vaccination> = emptyList(),
    val errorKey: String? = null,
)

/**
 * Module Santé : toutes les écritures passent par HealthRepository
 * (transaction + changelog + tombstones + alertes calculées).
 *
 * LOT H4 (additif, zéro régression sur les 5 onglets historiques) :
 *  - [HealthUiState.today] est recalculé depuis AppClock à chaque émission ;
 *  - les bornes de requêtes restent fixées à l'initialisation (pattern Production) :
 *    pour les délais d'attente, une borne ANCIENNE est conservatrice (elle inclut
 *    plus de lignes, jamais moins) — aucun risque de masquer un délai actif ;
 *  - les signatures publiques existantes sont conservées à l'identique.
 *
 * LOT H5 (additif) :
 *  - éditions en place : editTreatment / editVaccine / editVaccination (createdAt préservé,
 *    délais et rappels recalculés par le repository, alertes remplacées) ;
 *  - suppressions gardées du catalogue : deleteVaccine / deleteMedication ;
 *  - vues bornées exactes (insightTreatments / insightRecords / insightCoprology /
 *    latestVaccinations) pour des analyses du Pilotage sans troncature.
 */
@HiltViewModel
class HealthViewModel @Inject constructor(
    private val repository: HealthRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val initToday: LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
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

    /** LOT H5 — analyses bornées : soins/observations 90 j, coprologies 180 j, rappels complets. */
    private data class InsightData(
        val treatments: List<Treatment>,
        val records: List<HealthRecord>,
        val coprology: List<CoprologyTest>,
        val latestVaccinations: List<Vaccination>,
    )

    val state: StateFlow<HealthUiState> = combine(
        combine(
            repository.observeRecentTreatments(100),
            repository.observeActiveWithdrawals(initToday),
            repository.observeMedications(),
            repository.observeVaccines(),
            repository.observeVaccinationsDue(initToday.plusDays(60)),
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
        combine(
            repository.observeTreatmentsBetween(initToday.minusDays(INSIGHT_TREATMENT_WINDOW_DAYS), initToday),
            repository.observeRecordsBetween(initToday.minusDays(INSIGHT_TREATMENT_WINDOW_DAYS), initToday),
            repository.observeCoprologyBetween(initToday.minusDays(INSIGHT_COPROLOGY_WINDOW_DAYS), initToday),
            repository.observeLatestVaccinations(),
        ) { treatments, records, coprology, latest -> InsightData(treatments, records, coprology, latest) },
        _errorKey,
    ) { care, observations, refs, insights, error ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        HealthUiState(
            today = today,
            codes = refs.codes, animals = refs.animals, locations = refs.locations,
            treatments = care.treatments, withdrawals = care.withdrawals,
            medications = care.medications, vaccines = care.vaccines, vaccinationsDue = care.vaccinationsDue,
            records = observations.records, coprology = observations.coprology, quarantines = observations.quarantines,
            insightTreatments = insights.treatments, insightRecords = insights.records,
            insightCoprology = insights.coprology, latestVaccinations = insights.latestVaccinations,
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

    /** Parsing commun création/édition (clés d'erreur identiques, validation synchrone). */
    private fun treatmentFromForm(
        base: Treatment,
        animalId: String, medicationId: String?, name: String,
        doseText: String, unit: String, route: AdministrationRoute?,
        start: LocalDate, durationText: String, meatText: String, milkText: String,
        prescriber: String, notes: String,
    ): Treatment? {
        if (name.isBlank()) { _errorKey.value = "error_treatment_name_required"; return null }
        val dose = doseText.trim().replace(',', '.').toDoubleOrNull()
        if (doseText.isNotBlank() && (dose == null || dose <= 0.0)) { _errorKey.value = "error_quantity_positive"; return null }
        val duration = durationText.trim().toIntOrNull()
        if (durationText.isNotBlank() && duration == null) { _errorKey.value = "error_duration_invalid"; return null }
        val meat = meatText.trim().toIntOrNull()
        val milk = milkText.trim().toIntOrNull()
        if ((meatText.isNotBlank() && meat == null) || (milkText.isNotBlank() && milk == null)) {
            _errorKey.value = "error_withdrawal_invalid"; return null
        }
        return base.copy(
            animalId = animalId, medicationId = medicationId, medicationName = name.trim(),
            doseAmount = dose, doseUnit = unit.trim().ifBlank { null }, route = route,
            startDate = start, durationDays = duration, withdrawalMeatDays = meat, withdrawalMilkDays = milk,
            prescribedBy = prescriber.trim().ifBlank { null }, notes = notes.trim().ifBlank { null },
        )
    }

    fun saveTreatment(
        animalId: String, medicationId: String?, name: String,
        doseText: String, unit: String, route: AdministrationRoute?,
        start: LocalDate, durationText: String, meatText: String, milkText: String,
        prescriber: String, notes: String,
    ) {
        val now = clock.now()
        val base = Treatment(id = newUuid(), animalId = animalId, medicationName = name, startDate = start, createdAt = now, updatedAt = now)
        val model = treatmentFromForm(base, animalId, medicationId, name, doseText, unit, route, start, durationText, meatText, milkText, prescriber, notes) ?: return
        launchResult { repository.recordTreatment(model) }
    }

    /** LOT H5 — édition en place : createdAt préservé, délais recalculés, alerte remplacée. */
    fun editTreatment(
        existing: Treatment,
        animalId: String, medicationId: String?, name: String,
        doseText: String, unit: String, route: AdministrationRoute?,
        start: LocalDate, durationText: String, meatText: String, milkText: String,
        prescriber: String, notes: String,
    ) {
        val model = treatmentFromForm(existing, animalId, medicationId, name, doseText, unit, route, start, durationText, meatText, milkText, prescriber, notes) ?: return
        launchResult { repository.updateTreatment(model) }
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

    /** LOT H5 — suppression gardée du catalogue (refusée si des traitements actifs l'utilisent). */
    fun deleteMedication(id: String) = launchResult { repository.deleteMedication(id) }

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

    /** LOT H5 — édition d'un vaccin du catalogue (upsert, createdAt préservé). */
    fun editVaccine(existing: Vaccine, name: String, disease: String, revaccText: String) {
        val revacc = revaccText.trim().toIntOrNull()
        if (revaccText.isNotBlank() && revacc == null) { _errorKey.value = "error_duration_invalid"; return }
        launchResult {
            repository.saveVaccine(existing.copy(name = name.trim(), disease = disease.trim(), revaccinationDays = revacc))
        }
    }

    /** LOT H5 — suppression gardée d'un vaccin (refusée si des vaccinations actives l'utilisent). */
    fun deleteVaccine(id: String) = launchResult { repository.deleteVaccine(id) }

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

    /** LOT H5 — édition d'une vaccination : rappel recalculé, alerte de rappel remplacée. */
    fun editVaccination(
        existing: Vaccination,
        animalId: String, vaccineId: String, date: LocalDate,
        batch: String, nextDue: LocalDate?, administeredBy: String,
    ) = launchResult {
        repository.updateVaccination(
            existing.copy(
                animalId = animalId, vaccineId = vaccineId, vaccinationDate = date,
                batchNumber = batch.trim().ifBlank { null }, nextDueDate = nextDue,
                administeredBy = administeredBy.trim().ifBlank { null },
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

    private companion object {
        const val INSIGHT_TREATMENT_WINDOW_DAYS = 90L
        const val INSIGHT_COPROLOGY_WINDOW_DAYS = 180L
    }
}