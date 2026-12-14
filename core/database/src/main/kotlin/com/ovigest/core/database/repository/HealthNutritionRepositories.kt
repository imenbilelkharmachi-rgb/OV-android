package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.EconomicsDao
import com.ovigest.core.database.dao.EventDao
import com.ovigest.core.database.dao.FlockDao
import com.ovigest.core.database.dao.HealthDao
import com.ovigest.core.database.dao.NutritionDao
import com.ovigest.core.database.entity.*
import com.ovigest.core.database.mapper.*
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Animal existant, non supprimé logiquement et vivant — précondition des actes sanitaires. */
private fun AnimalEntity.requireAlive() {
    if (deletedAt != null || lifeStatus != LifeStatus.ALIVE) {
        throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
    }
}

/** Résout (avec changelog) toutes les alertes actives d'une source métier. */
private suspend fun SyncWriter.Tx.resolveSourceAlerts(eventDao: EventDao, sourceType: String, sourceId: String) {
    eventDao.activeAlertsForSource(sourceType, sourceId).forEach { alert ->
        val s = stamp()
        eventDao.setAlertStatus(alert.id, AlertStatus.RESOLVED, now, now, s.version, deviceId)
        eventDao.getAlert(alert.id)?.let { logEntity(EntityTypes.ALERT, it.id, SyncOperation.UPDATE, it, s.version) }
    }
}

@Singleton
class HealthRepositoryImpl @Inject constructor(
    private val dao: HealthDao,
    private val flockDao: FlockDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : HealthRepository {

    private fun SyncWriter.Tx.today(): LocalDate = now.atZone(ZoneId.systemDefault()).toLocalDate()

    override fun observeRecords(animalId: String): Flow<List<HealthRecord>> = dao.observeRecords(animalId).map { it.map(HealthRecordEntity::toDomain) }

    override fun observeRecentRecords(limit: Int): Flow<List<HealthRecord>> = dao.observeRecentRecords(limit).map { it.map(HealthRecordEntity::toDomain) }

    override suspend fun addRecord(record: HealthRecord): AppResult<HealthRecord> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(record.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null) throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (record.recordDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val model = record.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertRecord(entity)
            logEntity(EntityTypes.HEALTH_RECORD, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.HEALTH, now, record.type.name, record.diagnosis, record.animalId, null, EntityTypes.HEALTH_RECORD, record.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    /**
     * TRAITEMENT TRANSACTIONNEL (saisi, jamais imposé).
     * Délai d'attente CALCULÉ : dernière administration = startDate + (durationDays - 1) ;
     * fin d'attente = dernière administration + délai (viande/lait).
     * Alerte HEALTH à clé stable "alert_withdrawal", message "viandeISO|laitISO" ("-" si absent).
     *
     * CORRECTIF NF-1 : dose FINIE et strictement positive si renseignée. Une dose infinie
     * est stockée dans treatments.doseAmount (REAL) puis exportée telle quelle dans le
     * registre sanitaire et les rapports PDF/CSV (valeur « ∞ » non auditable).
     */
    override suspend fun recordTreatment(treatment: Treatment): AppResult<Treatment> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(treatment.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            animal.requireAlive()
            if (treatment.medicationName.isBlank()) throw AppException(appError("treatment_name_required", "error_treatment_name_required"))
            // NF-1 : valeur réelle finie obligatoire (clé d'erreur existante, déjà traduite).
            val dose = treatment.doseAmount
            if (dose != null && (!dose.isFinite() || dose <= 0.0)) {
                throw AppException(appError("quantity_positive", "error_quantity_positive"))
            }
            val durationDays = treatment.durationDays
            if (durationDays != null && durationDays < 1) throw AppException(appError("duration_invalid", "error_duration_invalid"))
            if ((treatment.withdrawalMeatDays ?: 0) < 0 || (treatment.withdrawalMilkDays ?: 0) < 0) {
                throw AppException(appError("withdrawal_invalid", "error_withdrawal_invalid"))
            }
            if (treatment.startDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val lastAdmin = treatment.startDate.plusDays((((treatment.durationDays ?: 1) - 1).coerceAtLeast(0)).toLong())
            val meatUntil = treatment.withdrawalMeatDays?.let { lastAdmin.plusDays(it.toLong()) }
            val milkUntil = treatment.withdrawalMilkDays?.let { lastAdmin.plusDays(it.toLong()) }
            val model = treatment.copy(withdrawalMeatUntil = meatUntil, withdrawalMilkUntil = milkUntil, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertTreatment(entity)
            logEntity(EntityTypes.TREATMENT, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val due = listOfNotNull(meatUntil, milkUntil).maxOrNull()
            if (due != null) {
                val alert = Alert(
                    id = newUuid(), domain = AlertDomain.HEALTH, severity = AlertSeverity.WARNING,
                    status = AlertStatus.ACTIVE, title = "alert_withdrawal",
                    message = "${meatUntil ?: "-"}|${milkUntil ?: "-"}",
                    animalId = treatment.animalId, sourceType = EntityTypes.TREATMENT, sourceId = treatment.id,
                    dueDate = due, resolvedAt = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            }
            model
        }
    }

    /** Suppression LOGIQUE : tombstone + changelog + résolution des alertes d'attente associées. */
    override suspend fun deleteTreatment(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getTreatment(id) ?: throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteTreatment(id, now, deviceId, stamp.version)
            log(EntityTypes.TREATMENT, id, SyncOperation.DELETE, null, stamp.version)
            resolveSourceAlerts(eventDao, EntityTypes.TREATMENT, id)
        }
    }

    override fun observeTreatments(animalId: String): Flow<List<Treatment>> = dao.observeTreatments(animalId).map { it.map(TreatmentEntity::toDomain) }

    override fun observeRecentTreatments(limit: Int): Flow<List<Treatment>> = dao.observeRecentTreatments(limit).map { it.map(TreatmentEntity::toDomain) }

    override fun observeActiveWithdrawals(today: LocalDate): Flow<List<Treatment>> = dao.observeActiveWithdrawals(today).map { it.map(TreatmentEntity::toDomain) }

    override fun observeMedications(): Flow<List<Medication>> = dao.observeMedications().map { it.map(MedicationEntity::toDomain) }

    override suspend fun saveMedication(medication: Medication): AppResult<Medication> = appResultOf {
        writer.transaction {
            if (medication.name.isBlank()) throw AppException(appError("medication_name_required", "error_medication_name_required"))
            if ((medication.defaultWithdrawalMeatDays ?: 0) < 0 || (medication.defaultWithdrawalMilkDays ?: 0) < 0) {
                throw AppException(appError("withdrawal_invalid", "error_withdrawal_invalid"))
            }
            val existing = dao.getMedication(medication.id)
            val model = medication.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertMedication(entity) else dao.updateMedication(entity)
            logEntity(EntityTypes.MEDICATION, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override fun observeVaccines(): Flow<List<Vaccine>> = dao.observeVaccines().map { it.map(VaccineEntity::toDomain) }

    override suspend fun addVaccine(vaccine: Vaccine): AppResult<Vaccine> = saveVaccine(vaccine)

    /** Vaccination : rappel CALCULÉ depuis le vaccin si non saisi + alerte INFO à clé stable. */
    override suspend fun addVaccination(vaccination: Vaccination): AppResult<Vaccination> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(vaccination.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            animal.requireAlive()
            val vaccine = dao.getVaccine(vaccination.vaccineId) ?: throw AppException(appError("not_found", "error_not_found"))
            if (vaccination.vaccinationDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val nextDue = vaccination.nextDueDate ?: vaccine.revaccinationDays?.let { vaccination.vaccinationDate.plusDays(it.toLong()) }
            if (nextDue != null && nextDue.isBefore(vaccination.vaccinationDate)) throw AppException(appError("date_range", "error_date_range"))
            val model = vaccination.copy(nextDueDate = nextDue, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertVaccination(entity)
            logEntity(EntityTypes.VACCINATION, entity.id, SyncOperation.CREATE, entity, stamp.version)
            if (nextDue != null) {
                val alert = Alert(newUuid(), AlertDomain.HEALTH, AlertSeverity.INFO, AlertStatus.ACTIVE, "alert_vaccination_due", null, vaccination.animalId, EntityTypes.VACCINATION, vaccination.id, nextDue, null, now, now, null)
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            }
            model
        }
    }

    override suspend fun deleteVaccination(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getVaccination(id) ?: throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteVaccination(id, now, deviceId, stamp.version)
            log(EntityTypes.VACCINATION, id, SyncOperation.DELETE, null, stamp.version)
            resolveSourceAlerts(eventDao, EntityTypes.VACCINATION, id)
        }
    }

    override fun observeVaccinations(animalId: String): Flow<List<Vaccination>> = dao.observeVaccinations(animalId).map { it.map(VaccinationEntity::toDomain) }

    override fun observeVaccinationsDue(until: LocalDate): Flow<List<Vaccination>> = dao.observeVaccinationsDue(until).map { it.map(VaccinationEntity::toDomain) }

    override suspend fun addCoprology(test: CoprologyTest): AppResult<CoprologyTest> = appResultOf {
        writer.transaction {
            val famacha = test.famachaScore
            if (famacha != null && famacha !in 1..5) throw AppException(appError("famacha_range", "error_famacha_range"))
            val epg = test.epg
            if (epg != null && epg < 0) throw AppException(appError("epg_invalid", "error_epg_invalid"))
            val animal = flockDao.getAnimal(test.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null) throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (test.testDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val model = test.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertCoprology(entity)
            logEntity(EntityTypes.COPROLOGY_TEST, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    override fun observeCoprology(animalId: String): Flow<List<CoprologyTest>> = dao.observeCoprology(animalId).map { it.map(CoprologyTestEntity::toDomain) }

    override fun observeRecentCoprology(limit: Int): Flow<List<CoprologyTest>> = dao.observeRecentCoprology(limit).map { it.map(CoprologyTestEntity::toDomain) }

    /** Mise en quarantaine : animal vivant, dates cohérentes, événement + alerte de fin prévue. */
    override suspend fun addQuarantine(quarantine: Quarantine): AppResult<Quarantine> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(quarantine.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            animal.requireAlive()
            if (quarantine.startDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val plannedEndDate = quarantine.plannedEndDate
            if (plannedEndDate != null && plannedEndDate.isBefore(quarantine.startDate)) {
                throw AppException(appError("date_range", "error_date_range"))
            }
            val model = quarantine.copy(status = QuarantineStatus.ACTIVE, actualEndDate = null, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertQuarantine(entity)
            logEntity(EntityTypes.QUARANTINE, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.QUARANTINE, now, "event_quarantine_start", quarantine.reason, quarantine.animalId, null, EntityTypes.QUARANTINE, quarantine.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            if (model.plannedEndDate != null) {
                val alert = Alert(newUuid(), AlertDomain.HEALTH, AlertSeverity.INFO, AlertStatus.ACTIVE, "alert_quarantine_end", null, quarantine.animalId, EntityTypes.QUARANTINE, quarantine.id, model.plannedEndDate, null, now, now, null)
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            }
            model
        }
    }

    /** Libération / édition : createdAt préservé, actualEndDate par défaut = aujourd'hui, alerte résolue. */
    override suspend fun updateQuarantine(quarantine: Quarantine): AppResult<Quarantine> = appResultOf {
        writer.transaction {
            val previous = dao.getQuarantine(quarantine.id) ?: throw AppException(appError("not_found", "error_not_found"))
            val plannedEndDate = quarantine.plannedEndDate
            if (plannedEndDate != null && plannedEndDate.isBefore(quarantine.startDate)) {
                throw AppException(appError("date_range", "error_date_range"))
            }
            val released = quarantine.status == QuarantineStatus.RELEASED
            val actualEnd = if (released) quarantine.actualEndDate ?: today() else quarantine.actualEndDate
            if (actualEnd != null && actualEnd.isBefore(quarantine.startDate)) {
                throw AppException(appError("date_range", "error_date_range"))
            }
            val model = quarantine.copy(status = quarantine.status, actualEndDate = actualEnd, createdAt = previous.createdAt, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateQuarantine(entity)
            logEntity(EntityTypes.QUARANTINE, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            if (released && previous.status == QuarantineStatus.ACTIVE) {
                resolveSourceAlerts(eventDao, EntityTypes.QUARANTINE, quarantine.id)
                val event = FarmEvent(newUuid(), EventKind.QUARANTINE, now, "event_quarantine_release", null, quarantine.animalId, null, EntityTypes.QUARANTINE, quarantine.id, now, now, null)
                val eventStamp = stamp()
                val eventEntity = event.toEntity(eventStamp)
                eventDao.insertEvent(eventEntity)
                logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            }
            model
        }
    }

    override fun observeActiveQuarantines(): Flow<List<Quarantine>> = dao.observeActiveQuarantines().map { it.map(QuarantineEntity::toDomain) }

    override fun observeQuarantines(): Flow<List<Quarantine>> = dao.observeQuarantines().map { it.map(QuarantineEntity::toDomain) }

    // ---- LOT H5 (additif) : éditions, suppressions gardées, vues bornées exactes ----

    /**
     * ÉDITION d'un traitement : mêmes garde-fous que [recordTreatment], createdAt préservé,
     * délais d'attente RECALCULÉS, alertes d'attente précédentes résolues puis recréées si
     * un délai subsiste. Changelog UPDATE (tombstone jamais réécrit).
     */
    override suspend fun updateTreatment(treatment: Treatment): AppResult<Treatment> = appResultOf {
        writer.transaction {
            val previous = dao.getTreatment(treatment.id)
            if (previous == null || previous.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val animal = flockDao.getAnimal(treatment.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            animal.requireAlive()
            if (treatment.medicationName.isBlank()) throw AppException(appError("treatment_name_required", "error_treatment_name_required"))
            val dose = treatment.doseAmount
            if (dose != null && (!dose.isFinite() || dose <= 0.0)) {
                throw AppException(appError("quantity_positive", "error_quantity_positive"))
            }
            val durationDays = treatment.durationDays
            if (durationDays != null && durationDays < 1) throw AppException(appError("duration_invalid", "error_duration_invalid"))
            if ((treatment.withdrawalMeatDays ?: 0) < 0 || (treatment.withdrawalMilkDays ?: 0) < 0) {
                throw AppException(appError("withdrawal_invalid", "error_withdrawal_invalid"))
            }
            if (treatment.startDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val lastAdmin = treatment.startDate.plusDays((((treatment.durationDays ?: 1) - 1).coerceAtLeast(0)).toLong())
            val meatUntil = treatment.withdrawalMeatDays?.let { lastAdmin.plusDays(it.toLong()) }
            val milkUntil = treatment.withdrawalMilkDays?.let { lastAdmin.plusDays(it.toLong()) }
            val model = treatment.copy(
                withdrawalMeatUntil = meatUntil, withdrawalMilkUntil = milkUntil,
                createdAt = previous.createdAt, updatedAt = now,
            )
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateTreatment(entity)
            logEntity(EntityTypes.TREATMENT, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            resolveSourceAlerts(eventDao, EntityTypes.TREATMENT, treatment.id)
            val due = listOfNotNull(meatUntil, milkUntil).maxOrNull()
            if (due != null) {
                val alert = Alert(
                    id = newUuid(), domain = AlertDomain.HEALTH, severity = AlertSeverity.WARNING,
                    status = AlertStatus.ACTIVE, title = "alert_withdrawal",
                    message = "${meatUntil ?: "-"}|${milkUntil ?: "-"}",
                    animalId = treatment.animalId, sourceType = EntityTypes.TREATMENT, sourceId = treatment.id,
                    dueDate = due, resolvedAt = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            }
            model
        }
    }

    /** Upsert d'un vaccin : createdAt préservé, changelog CREATE ou UPDATE (pattern saveMedication). */
    override suspend fun saveVaccine(vaccine: Vaccine): AppResult<Vaccine> = appResultOf {
        writer.transaction {
            if (vaccine.name.isBlank()) throw AppException(appError("vaccine_name_required", "error_vaccine_name_required"))
            if (vaccine.disease.isBlank()) throw AppException(appError("vaccine_disease_required", "error_vaccine_disease_required"))
            val revaccinationDays = vaccine.revaccinationDays
            if (revaccinationDays != null && revaccinationDays < 1) throw AppException(appError("duration_invalid", "error_duration_invalid"))
            val existing = dao.getVaccine(vaccine.id)
            val model = vaccine.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertVaccine(entity) else dao.updateVaccine(entity)
            logEntity(EntityTypes.VACCINE, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /**
     * ÉDITION d'une vaccination : createdAt préservé, rappel RECALCULÉ depuis le vaccin si non
     * saisi, alerte de rappel précédente résolue puis recréée si un rappel subsiste.
     */
    override suspend fun updateVaccination(vaccination: Vaccination): AppResult<Vaccination> = appResultOf {
        writer.transaction {
            val previous = dao.getVaccination(vaccination.id)
            if (previous == null || previous.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val animal = flockDao.getAnimal(vaccination.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            animal.requireAlive()
            val vaccine = dao.getVaccine(vaccination.vaccineId) ?: throw AppException(appError("not_found", "error_not_found"))
            if (vaccination.vaccinationDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val nextDue = vaccination.nextDueDate ?: vaccine.revaccinationDays?.let { vaccination.vaccinationDate.plusDays(it.toLong()) }
            if (nextDue != null && nextDue.isBefore(vaccination.vaccinationDate)) throw AppException(appError("date_range", "error_date_range"))
            val model = vaccination.copy(nextDueDate = nextDue, createdAt = previous.createdAt, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateVaccination(entity)
            logEntity(EntityTypes.VACCINATION, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            resolveSourceAlerts(eventDao, EntityTypes.VACCINATION, vaccination.id)
            if (nextDue != null) {
                val alert = Alert(newUuid(), AlertDomain.HEALTH, AlertSeverity.INFO, AlertStatus.ACTIVE, "alert_vaccination_due", null, vaccination.animalId, EntityTypes.VACCINATION, vaccination.id, nextDue, null, now, now, null)
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            }
            model
        }
    }

    /** Suppression LOGIQUE d'un vaccin : refusée si des vaccinations actives le référencent encore. */
    override suspend fun deleteVaccine(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getVaccine(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (dao.countActiveVaccinationsForVaccine(id) > 0) {
                throw AppException(appError("vaccine_in_use", "error_vaccine_in_use"))
            }
            val stamp = stamp()
            dao.softDeleteVaccine(id, now, deviceId, stamp.version)
            log(EntityTypes.VACCINE, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /** Suppression LOGIQUE d'un médicament : refusée si des traitements actifs le référencent encore. */
    override suspend fun deleteMedication(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getMedication(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (dao.countActiveTreatmentsForMedication(id) > 0) {
                throw AppException(appError("medication_in_use", "error_medication_in_use"))
            }
            val stamp = stamp()
            dao.softDeleteMedication(id, now, deviceId, stamp.version)
            log(EntityTypes.MEDICATION, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    override fun observeTreatmentsBetween(from: LocalDate, to: LocalDate): Flow<List<Treatment>> =
        dao.observeTreatmentsBetween(from, to).map { it.map(TreatmentEntity::toDomain) }

    override fun observeRecordsBetween(from: LocalDate, to: LocalDate): Flow<List<HealthRecord>> =
        dao.observeRecordsBetween(from, to).map { it.map(HealthRecordEntity::toDomain) }

    override fun observeCoprologyBetween(from: LocalDate, to: LocalDate): Flow<List<CoprologyTest>> =
        dao.observeCoprologyBetween(from, to).map { it.map(CoprologyTestEntity::toDomain) }

    override fun observeLatestVaccinations(): Flow<List<Vaccination>> =
        dao.observeLatestVaccinations().map { it.map(VaccinationEntity::toDomain) }
}

/** LOT N2 — ligne planifiée d'une distribution de ration (aliment + stock résolu + quantité totale). */
private data class PlannedFeedLine(
    val feed: FeedstuffEntity,
    val stock: FeedStockEntity,
    val quantityKg: Double,
)

/**
 * LOT N2 — [economicsDao] permet l'ACHAT D'ALIMENT COMPTABILISÉ : mouvement IN valorisé +
 * dépense FEED dans la même transaction Room (pattern InfrastructureRepository.completeTask
 * et ProductionRepository.recordWoolSale). Aucun comportement existant modifié.
 */
@Singleton
class NutritionRepositoryImpl @Inject constructor(
    private val dao: NutritionDao,
    private val eventDao: EventDao,
    private val economicsDao: EconomicsDao,
    private val writer: SyncWriter,
) : NutritionRepository {

    private fun SyncWriter.Tx.today(): LocalDate = now.atZone(ZoneId.systemDefault()).toLocalDate()

    override fun observeFeedstuffs(): Flow<List<Feedstuff>> = dao.observeFeedstuffs().map { it.map(FeedstuffEntity::toDomain) }

    /**
     * CORRECTIF NF-1 : énergie et prix FINIS.
     * Les pourcentages sont déjà bornés par `in 0.0..100.0` (un intervalle exclut NaN et ±∞),
     * mais `energyMeMjPerKgDm < 0.0` et `pricePerKgAsFed < 0.0` laissent passer +∞ :
     * l'évaluation de ration et les coûts d'aliment deviennent infinis (courbes et totaux).
     */
    override suspend fun saveFeedstuff(feedstuff: Feedstuff): AppResult<Feedstuff> = appResultOf {
        writer.transaction {
            if (feedstuff.name.isBlank()) throw AppException(appError("feed_name_required", "error_feed_name_required"))
            val pctOk: (Double?) -> Boolean = { it == null || it in 0.0..100.0 }
            val price = feedstuff.pricePerKgAsFed
            if (feedstuff.dryMatterPct !in 0.1..100.0 ||
                !feedstuff.energyMeMjPerKgDm.isFinite() || feedstuff.energyMeMjPerKgDm < 0.0 ||
                feedstuff.crudeProteinPctDm !in 0.0..100.0 || !pctOk(feedstuff.fiberNdfPctDm) ||
                !pctOk(feedstuff.calciumPctDm) || !pctOk(feedstuff.phosphorusPctDm) ||
                (price != null && (!price.isFinite() || price < 0.0))
            ) throw AppException(appError("feed_values_invalid", "error_feed_values_invalid"))
            val existing = dao.getFeedstuff(feedstuff.id)
            val model = feedstuff.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertFeedstuff(entity) else dao.updateFeedstuff(entity)
            logEntity(EntityTypes.FEEDSTUFF, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Suppression LOGIQUE refusée si l'aliment est encore utilisé (stock ou ration active). */
    override suspend fun deleteFeedstuff(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getFeedstuff(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (dao.countActiveStocksForFeedstuff(id) > 0 || dao.countActiveIngredientsForFeedstuff(id) > 0) {
                throw AppException(appError("feedstuff_in_use", "error_feedstuff_in_use"))
            }
            val stamp = stamp()
            dao.softDeleteFeedstuff(id, now, deviceId, stamp.version)
            log(EntityTypes.FEEDSTUFF, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    override fun observeStocks(): Flow<List<FeedStock>> = dao.observeStocks().map { it.map(FeedStockEntity::toDomain) }

    override fun observeLowStocks(): Flow<List<FeedStock>> = dao.observeLowStocks().map { it.map(FeedStockEntity::toDomain) }

    /** CORRECTIF NF-1 : quantité et seuil FINIS (prévisions de rupture et totaux de stock). */
    override suspend fun saveStock(stock: FeedStock): AppResult<FeedStock> = appResultOf {
        writer.transaction {
            if (!stock.quantityKg.isFinite() || stock.quantityKg < 0.0) throw AppException(appError("stock_quantity_invalid", "error_stock_quantity_invalid"))
            val threshold = stock.minThresholdKg
            if (threshold != null && (!threshold.isFinite() || threshold < 0.0)) throw AppException(appError("threshold_invalid", "error_threshold_invalid"))
            if (dao.getFeedstuff(stock.feedstuffId) == null) throw AppException(appError("feedstuff_not_found", "error_not_found"))
            val existing = dao.getStock(stock.id)
            val model = stock.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertStock(entity) else dao.updateStock(entity)
            logEntity(EntityTypes.FEED_STOCK, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override suspend fun deleteStock(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getStock(id) ?: throw AppException(appError("stock_not_found", "error_stock_not_found"))
            val stamp = stamp()
            dao.softDeleteStock(id, now, deviceId, stamp.version)
            log(EntityTypes.FEED_STOCK, id, SyncOperation.DELETE, null, stamp.version)
            resolveSourceAlerts(eventDao, EntityTypes.FEED_STOCK, id)
        }
    }

    /** CORRECTIF NF-1 : quantité et coût unitaire FINIS. */
    override suspend fun recordStockMovement(movement: FeedStockMovement): AppResult<FeedStockMovement> = appResultOf {
        writer.transaction {
            if (!movement.quantityKg.isFinite() || movement.quantityKg <= 0.0 ||
                (movement.type != StockMovementType.ADJUSTMENT && movement.quantityKg == 0.0)
            ) {
                throw AppException(appError("quantity_positive", "error_quantity_positive"))
            }
            val unitCost = movement.unitCost
            if (unitCost != null && (!unitCost.isFinite() || unitCost < 0.0)) {
                throw AppException(appError("cost_invalid", "error_cost_invalid"))
            }
            if (movement.movementDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val model = movement.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertMovement(entity)
            logEntity(EntityTypes.FEED_STOCK_MOVEMENT, entity.id, SyncOperation.CREATE, entity, stamp.version)
            applyStockChange(movement.feedStockId, movement.type, movement.quantityKg)
            model
        }
    }

    override fun observeMovements(stockId: String): Flow<List<FeedStockMovement>> = dao.observeMovements(stockId).map { it.map(FeedStockMovementEntity::toDomain) }

    override fun observeRations(): Flow<List<Ration>> = dao.observeRations().map { it.map(RationEntity::toDomain) }

    /**
     * Ration : upsert + remplacement atomique des ingrédients.
     * LOT 1 (A3) : suppression UNITAIRE et version de changelog PAR ingrédient
     * (tombstone et changelog alignés ; paging incrémental `version > after LIMIT n` sûr).
     * CORRECTIF NF-1 : quantités d'ingrédients FINIES (REAL NOT NULL, évaluation de ration).
     */
    override suspend fun saveRation(ration: Ration, ingredients: List<RationIngredient>): AppResult<Ration> = appResultOf {
        writer.transaction {
            if (ration.name.isBlank()) throw AppException(appError("ration_name_required", "error_ration_name_required"))
            if (ingredients.any { !it.quantityKgPerDay.isFinite() || it.quantityKgPerDay <= 0.0 }) {
                throw AppException(appError("ingredient_positive", "error_ingredient_positive"))
            }
            val existing = dao.getRation(ration.id)
            val model = ration.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertRation(entity) else dao.updateRation(entity)
            logEntity(EntityTypes.RATION, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            dao.ingredientsFor(ration.id).forEach { old ->
                val deleteStamp = stamp()
                dao.softDeleteIngredient(old.id, now, deviceId, deleteStamp.version)
                log(EntityTypes.RATION_INGREDIENT, old.id, SyncOperation.DELETE, null, deleteStamp.version)
            }
            ingredients.forEach { draft ->
                val ingredientStamp = stamp()
                val ingredientEntity = draft.copy(rationId = ration.id, createdAt = now, updatedAt = now).toEntity(ingredientStamp)
                dao.insertIngredients(listOf(ingredientEntity))
                logEntity(EntityTypes.RATION_INGREDIENT, ingredientEntity.id, SyncOperation.CREATE, ingredientEntity, ingredientStamp.version)
            }
            model
        }
    }

    override suspend fun deleteRation(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            dao.getRation(id) ?: throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteRation(id, now, deviceId, stamp.version)
            log(EntityTypes.RATION, id, SyncOperation.DELETE, null, stamp.version)
            dao.ingredientsFor(id).forEach { old ->
                val ingredientStamp = stamp()
                dao.softDeleteIngredient(old.id, now, deviceId, ingredientStamp.version)
                log(EntityTypes.RATION_INGREDIENT, old.id, SyncOperation.DELETE, null, ingredientStamp.version)
            }
        }
    }

    override suspend fun rationIngredients(rationId: String): List<RationIngredient> = dao.ingredientsFor(rationId).map { it.toDomain() }

    /**
     * DISTRIBUTION TRANSACTIONNELLE : cible obligatoire (lot ou animal), sortie de stock,
     * MOUVEMENT OUT tracé dans feed_stock_movements (traçabilité complète), alerte seuil bas.
     * CORRECTIF NF-1 : quantité FINIE (consommation observée → prévision de rupture).
     */
    override suspend fun recordDistribution(distribution: FeedDistribution): AppResult<FeedDistribution> = appResultOf {
        writer.transaction {
            if (!distribution.quantityKg.isFinite() || distribution.quantityKg <= 0.0) {
                throw AppException(appError("quantity_positive", "error_quantity_positive"))
            }
            if (distribution.lotId == null && distribution.animalId == null) {
                throw AppException(appError("distribution_target", "error_distribution_target"))
            }
            if (distribution.distributionDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val model = distribution.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertDistribution(entity)
            logEntity(EntityTypes.FEED_DISTRIBUTION, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val feedStockId = distribution.feedStockId
            if (feedStockId != null) {
                val movement = FeedStockMovement(
                    id = newUuid(), feedStockId = feedStockId, type = StockMovementType.OUT,
                    quantityKg = distribution.quantityKg, movementDate = distribution.distributionDate,
                    unitCost = null, transactionId = null, notes = distribution.notes,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
                val movementStamp = stamp()
                val movementEntity = movement.toEntity(movementStamp)
                dao.insertMovement(movementEntity)
                logEntity(EntityTypes.FEED_STOCK_MOVEMENT, movement.id, SyncOperation.CREATE, movementEntity, movementStamp.version)
                applyStockChange(feedStockId, StockMovementType.OUT, distribution.quantityKg)
            }
            model
        }
    }

    override fun observeDistributions(): Flow<List<FeedDistribution>> = dao.observeDistributions().map { it.map(FeedDistributionEntity::toDomain) }

    // ---- LOT N2 : consommation observée, achats comptabilisés, distribution par effectif ----

    override fun observeOutMovementsSince(from: LocalDate): Flow<List<FeedStockMovement>> =
        dao.observeOutMovementsSince(from).map { it.map(FeedStockMovementEntity::toDomain) }

    /**
     * ACHAT D'ALIMENT TRANSACTIONNEL (LOT N2) : mouvement IN valorisé (unitCost) +
     * dépense FEED optionnelle dans la devise active (montant RECALCULÉ côté repository =
     * quantité × coût unitaire, jamais fourni par l'UI) + lien movement.transactionId +
     * événement PURCHASE. La transaction financière est insérée AVANT le mouvement, le tout
     * dans une seule transaction Room : tout ou rien, une version de changelog par entité.
     * Sans dépense (recordExpense = false ou montant nul), le mouvement reste tracé seul.
     * CORRECTIF NF-1 appliqué : quantité/coût/produit FINIS (REAL NOT NULL côté transactions).
     */
    override suspend fun recordFeedPurchase(
        stockId: String,
        quantityKg: Double,
        unitCost: Double?,
        date: LocalDate,
        partnerId: String?,
        recordExpense: Boolean,
        currency: String,
        label: String?,
    ): AppResult<FeedStockMovement> = appResultOf {
        writer.transaction {
            val stock = dao.getStock(stockId)
            if (stock == null || stock.deletedAt != null) throw AppException(appError("stock_not_found", "error_stock_not_found"))
            if (!quantityKg.isFinite() || quantityKg <= 0.0) throw AppException(appError("quantity_positive", "error_quantity_positive"))
            if (unitCost != null && (!unitCost.isFinite() || unitCost < 0.0)) throw AppException(appError("cost_invalid", "error_cost_invalid"))
            if (date.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            if (partnerId != null) {
                val partner = economicsDao.getPartner(partnerId)
                if (partner == null || partner.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            }
            val feed = dao.getFeedstuff(stock.feedstuffId) ?: throw AppException(appError("not_found", "error_not_found"))
            val amount = unitCost?.let { quantityKg * it }
            if (amount != null && !amount.isFinite()) throw AppException(appError("cost_invalid", "error_cost_invalid"))
            var transactionId: String? = null
            if (recordExpense && amount != null && amount > 0.0) {
                val transaction = FinancialTransaction(
                    id = newUuid(), type = TransactionType.EXPENSE, category = TransactionCategory.FEED,
                    transactionDate = date, amount = amount, currency = currency,
                    label = label?.takeIf { it.isNotBlank() } ?: feed.name,
                    partnerId = partnerId, animalId = null, lotId = null,
                    paymentMethod = null, notes = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
                val txStamp = stamp()
                val txEntity = transaction.toEntity(txStamp)
                economicsDao.insertTransaction(txEntity)
                logEntity(EntityTypes.TRANSACTION, transaction.id, SyncOperation.CREATE, txEntity, txStamp.version)
                transactionId = transaction.id
            }
            val movement = FeedStockMovement(
                id = newUuid(), feedStockId = stockId, type = StockMovementType.IN,
                quantityKg = quantityKg, movementDate = date, unitCost = unitCost,
                transactionId = transactionId, notes = label, createdAt = now, updatedAt = now, deletedAt = null,
            )
            val movementStamp = stamp()
            val movementEntity = movement.toEntity(movementStamp)
            dao.insertMovement(movementEntity)
            logEntity(EntityTypes.FEED_STOCK_MOVEMENT, movement.id, SyncOperation.CREATE, movementEntity, movementStamp.version)
            applyStockChange(stockId, StockMovementType.IN, quantityKg)
            val event = FarmEvent(
                newUuid(), EventKind.PURCHASE, now, "event_feed_purchase", feed.name,
                null, null, EntityTypes.FEED_STOCK_MOVEMENT, movement.id, now, now, null,
            )
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            movement
        }
    }

    /**
     * DISTRIBUTION DE RATION PAR LOT/ANIMAL (LOT N2) — opération professionnelle en UNE
     * seule transaction Room : pour chaque ingrédient, quantité = kg/j/tête × effectif,
     * distribution tracée + mouvement OUT valorisé au prix de l'aliment (unitCost, SANS
     * double comptabilisation : la dépense est saisie à l'achat) + stock décrémenté +
     * alerte seuil dédupliquée (applyStockChange partagé, aucun doublon de logique).
     *
     * Choix du stock : [stockByFeedstuff] (aliment → stock) s'il est fourni pour un
     * ingrédient ; sinon sélection AUTOMATIQUE du stock actif le plus rempli de cet
     * aliment (départage déterministe par id). Validation CUMULÉE par stock avant toute
     * écriture (deux ingrédients du même aliment puisent dans le même stock) : refus
     * ATOMIQUE si un stock manque, ne correspond pas à l'aliment ou est insuffisant —
     * aucune distribution partielle, aucun stock entamé.
     */
    override suspend fun distributeRation(
        rationId: String,
        lotId: String?,
        animalId: String?,
        headCount: Int,
        date: LocalDate,
        stockByFeedstuff: Map<String, String>,
    ): AppResult<List<FeedDistribution>> = appResultOf {
        writer.transaction {
            val ration = dao.getRation(rationId)
            if (ration == null || ration.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (lotId == null && animalId == null) throw AppException(appError("distribution_target", "error_distribution_target"))
            if (headCount < 1) throw AppException(appError("head_count_invalid", "error_head_count_invalid"))
            if (date.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val ingredients = dao.ingredientsFor(rationId)
            if (ingredients.isEmpty()) throw AppException(appError("ration_empty_ingredients", "error_ration_empty_ingredients"))

            val planned = mutableListOf<PlannedFeedLine>()
            ingredients.forEach { ingredient ->
                val feed = dao.getFeedstuff(ingredient.feedstuffId) ?: throw AppException(appError("not_found", "error_not_found"))
                val explicitStockId = stockByFeedstuff[ingredient.feedstuffId]
                val stock = if (explicitStockId != null) {
                    val candidate = dao.getStock(explicitStockId)
                    if (candidate == null || candidate.deletedAt != null) throw AppException(appError("stock_not_found", "error_stock_not_found"))
                    if (candidate.feedstuffId != ingredient.feedstuffId) throw AppException(appError("stock_feed_mismatch", "error_stock_feed_mismatch"))
                    candidate
                } else {
                    dao.activeStocksForFeedstuff(ingredient.feedstuffId).firstOrNull()
                        ?: throw AppException(appError("feed_stock_missing", "error_feed_stock_missing", "feed" to feed.name))
                }
                val quantity = ingredient.quantityKgPerDay * headCount
                if (!quantity.isFinite() || quantity <= 0.0) throw AppException(appError("quantity_positive", "error_quantity_positive"))
                planned += PlannedFeedLine(feed, stock, quantity)
            }
            val neededByStock = planned.groupBy { it.stock.id }
            neededByStock.forEach { (stockId, lines) ->
                val available = dao.getStock(stockId)?.quantityKg ?: 0.0
                val needed = lines.sumOf { it.quantityKg }
                if (!needed.isFinite() || needed > available) {
                    throw AppException(appError("stock_insufficient", "error_stock_insufficient", "feed" to lines.first().feed.name))
                }
            }
            val distributions = mutableListOf<FeedDistribution>()
            planned.forEach { plan ->
                val distribution = FeedDistribution(
                    id = newUuid(), rationId = rationId, feedStockId = plan.stock.id,
                    lotId = lotId, animalId = animalId, distributionDate = date,
                    quantityKg = plan.quantityKg, notes = null, createdAt = now, updatedAt = now, deletedAt = null,
                )
                val distributionStamp = stamp()
                val distributionEntity = distribution.toEntity(distributionStamp)
                dao.insertDistribution(distributionEntity)
                logEntity(EntityTypes.FEED_DISTRIBUTION, distribution.id, SyncOperation.CREATE, distributionEntity, distributionStamp.version)
                val movement = FeedStockMovement(
                    id = newUuid(), feedStockId = plan.stock.id, type = StockMovementType.OUT,
                    quantityKg = plan.quantityKg, movementDate = date,
                    unitCost = plan.feed.pricePerKgAsFed, transactionId = null, notes = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
                val movementStamp = stamp()
                val movementEntity = movement.toEntity(movementStamp)
                dao.insertMovement(movementEntity)
                logEntity(EntityTypes.FEED_STOCK_MOVEMENT, movement.id, SyncOperation.CREATE, movementEntity, movementStamp.version)
                applyStockChange(plan.stock.id, StockMovementType.OUT, plan.quantityKg)
                distributions += distribution
            }
            val event = FarmEvent(
                newUuid(), EventKind.FEED, now, "event_ration_distributed", ration.name,
                animalId, lotId, EntityTypes.RATION, rationId, now, now, null,
            )
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            distributions.toList()
        }
    }

    /**
     * Applique un changement de quantité dans la transaction courante.
     * Alerte seuil bas DÉDUPLIQUÉE par stock (mise à jour, pas de spam) ;
     * résolue automatiquement quand la quantité repasse au-dessus du seuil.
     * CORRECTIF NF-1 : la SOMME de deux doubles finis peut déborder vers +∞ ;
     * le résultat est donc re-validé avant écriture (REAL NOT NULL).
     */
    private suspend fun SyncWriter.Tx.applyStockChange(stockId: String, type: StockMovementType, quantityKg: Double) {
        val stock = dao.getStock(stockId) ?: throw AppException(appError("stock_not_found", "error_stock_not_found"))
        val newQuantity = when (type) {
            StockMovementType.IN -> stock.quantityKg + quantityKg
            StockMovementType.OUT -> stock.quantityKg - quantityKg
            StockMovementType.ADJUSTMENT -> quantityKg
        }
        if (!newQuantity.isFinite() || newQuantity < 0.0) throw AppException(appError("stock_negative", "error_stock_negative"))
        val stockStamp = stamp()
        dao.setStockQuantity(stockId, newQuantity, now, stockStamp.version, deviceId)
        logEntity(EntityTypes.FEED_STOCK, stockId, SyncOperation.UPDATE, dao.getStock(stockId)!!, stockStamp.version)
        val threshold = stock.minThresholdKg
        val active = eventDao.findActiveAlertBySource(EntityTypes.FEED_STOCK, stockId)
        if (threshold != null && newQuantity <= threshold) {
            if (active == null) {
                val alert = Alert(newUuid(), AlertDomain.STOCK, AlertSeverity.WARNING, AlertStatus.ACTIVE, "alert_low_stock", newQuantity.toString(), null, EntityTypes.FEED_STOCK, stockId, null, null, now, now, null)
                val alertStamp = stamp()
                val alertEntity = alert.toEntity(alertStamp)
                eventDao.insertAlert(alertEntity)
                logEntity(EntityTypes.ALERT, alert.id, SyncOperation.CREATE, alertEntity, alertStamp.version)
            } else {
                val alertStamp = stamp()
                val updated = active.copy(message = newQuantity.toString(), updatedAt = now, syncVersion = alertStamp.version, updatedByDeviceId = deviceId)
                eventDao.updateAlert(updated)
                logEntity(EntityTypes.ALERT, updated.id, SyncOperation.UPDATE, updated, alertStamp.version)
            }
        } else if (active != null) {
            resolveSourceAlerts(eventDao, EntityTypes.FEED_STOCK, stockId)
        }
    }
}