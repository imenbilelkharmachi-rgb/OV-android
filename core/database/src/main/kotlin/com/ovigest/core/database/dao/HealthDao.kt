package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface HealthDao {
    // ---- Dossier sanitaire ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRecord(entity: HealthRecordEntity)

    @Update suspend fun updateRecord(entity: HealthRecordEntity)

    @Query("SELECT * FROM health_records WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY recordDate DESC")
    fun observeRecords(animalId: String): Flow<List<HealthRecordEntity>>

    /** LOT 1 — vue module : observations récentes, tous animaux confondus. */
    @Query("SELECT * FROM health_records WHERE deletedAt IS NULL ORDER BY recordDate DESC LIMIT :limit")
    fun observeRecentRecords(limit: Int): Flow<List<HealthRecordEntity>>

    // ---- Traitements ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTreatment(entity: TreatmentEntity)

    @Update suspend fun updateTreatment(entity: TreatmentEntity)

    @Query("SELECT * FROM treatments WHERE id = :id")
    suspend fun getTreatment(id: String): TreatmentEntity?

    @Query("UPDATE treatments SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteTreatment(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM treatments WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY startDate DESC")
    fun observeTreatments(animalId: String): Flow<List<TreatmentEntity>>

    @Query("SELECT * FROM treatments WHERE deletedAt IS NULL ORDER BY startDate DESC LIMIT :limit")
    fun observeRecentTreatments(limit: Int): Flow<List<TreatmentEntity>>

    /** Délais d'attente encore actifs à la date donnée (viande OU lait). */
    @Query(
        """
        SELECT * FROM treatments WHERE deletedAt IS NULL
        AND ((withdrawalMeatUntil IS NOT NULL AND withdrawalMeatUntil >= :today)
          OR (withdrawalMilkUntil IS NOT NULL AND withdrawalMilkUntil >= :today))
        ORDER BY withdrawalMeatUntil
        """
    )
    fun observeActiveWithdrawals(today: LocalDate): Flow<List<TreatmentEntity>>

    // ---- Médicaments ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMedication(entity: MedicationEntity)

    @Update suspend fun updateMedication(entity: MedicationEntity)

    @Query("SELECT * FROM medications WHERE deletedAt IS NULL ORDER BY name")
    fun observeMedications(): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medications WHERE id = :id")
    suspend fun getMedication(id: String): MedicationEntity?

    // ---- Vaccins / vaccinations ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVaccine(entity: VaccineEntity)

    @Update suspend fun updateVaccine(entity: VaccineEntity)

    @Query("SELECT * FROM vaccines WHERE deletedAt IS NULL ORDER BY name")
    fun observeVaccines(): Flow<List<VaccineEntity>>

    @Query("SELECT * FROM vaccines WHERE id = :id")
    suspend fun getVaccine(id: String): VaccineEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVaccination(entity: VaccinationEntity)

    @Update suspend fun updateVaccination(entity: VaccinationEntity)

    @Query("SELECT * FROM vaccinations WHERE id = :id")
    suspend fun getVaccination(id: String): VaccinationEntity?

    @Query("UPDATE vaccinations SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteVaccination(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM vaccinations WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY vaccinationDate DESC")
    fun observeVaccinations(animalId: String): Flow<List<VaccinationEntity>>

    @Query("SELECT * FROM vaccinations WHERE deletedAt IS NULL AND nextDueDate IS NOT NULL AND nextDueDate <= :until ORDER BY nextDueDate")
    fun observeVaccinationsDue(until: LocalDate): Flow<List<VaccinationEntity>>

    // ---- Coprologie ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCoprology(entity: CoprologyTestEntity)

    @Query("SELECT * FROM coprology_tests WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY testDate DESC")
    fun observeCoprology(animalId: String): Flow<List<CoprologyTestEntity>>

    @Query("SELECT * FROM coprology_tests WHERE deletedAt IS NULL ORDER BY testDate DESC LIMIT :limit")
    fun observeRecentCoprology(limit: Int): Flow<List<CoprologyTestEntity>>

    // ---- Quarantaine ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertQuarantine(entity: QuarantineEntity)

    @Update suspend fun updateQuarantine(entity: QuarantineEntity)

    @Query("SELECT * FROM quarantines WHERE id = :id")
    suspend fun getQuarantine(id: String): QuarantineEntity?

    @Query("SELECT * FROM quarantines WHERE status = 'ACTIVE' AND deletedAt IS NULL ORDER BY startDate")
    fun observeActiveQuarantines(): Flow<List<QuarantineEntity>>

    @Query("SELECT * FROM quarantines WHERE deletedAt IS NULL ORDER BY startDate DESC")
    fun observeQuarantines(): Flow<List<QuarantineEntity>>
}