package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface ReproductionDao {
    // ---- Campagnes ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCampaign(entity: MatingCampaignEntity)

    @Update suspend fun updateCampaign(entity: MatingCampaignEntity)

    @Query("SELECT * FROM mating_campaigns WHERE id = :id")
    suspend fun getCampaign(id: String): MatingCampaignEntity?

    @Query("SELECT * FROM mating_campaigns WHERE deletedAt IS NULL ORDER BY startDate DESC")
    fun observeCampaigns(): Flow<List<MatingCampaignEntity>>

    // ---- Saillies ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMating(entity: MatingEntity)

    @Update suspend fun updateMating(entity: MatingEntity)

    @Query("UPDATE matings SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteMating(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM matings WHERE id = :id")
    suspend fun getMating(id: String): MatingEntity?

    @Query("SELECT * FROM matings WHERE eweId = :eweId AND deletedAt IS NULL ORDER BY matingDate DESC")
    fun observeMatingsForEwe(eweId: String): Flow<List<MatingEntity>>

    @Query("SELECT * FROM matings WHERE deletedAt IS NULL ORDER BY matingDate DESC")
    fun observeMatings(): Flow<List<MatingEntity>>

    // ---- Diagnostics ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPregnancyCheck(entity: PregnancyCheckEntity)

    @Update suspend fun updatePregnancyCheck(entity: PregnancyCheckEntity)

    @Query("SELECT * FROM pregnancy_checks WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY checkDate DESC")
    fun observePregnancyChecks(animalId: String): Flow<List<PregnancyCheckEntity>>

    /**
     * LOT R4 (additif) : diagnostics actifs sur une période bornée (audit béliers exact).
     * Sans filtre sur expectedKindlingDate : les diagnostics sans date prévisionnelle
     * comptent aussi (pattern HealthDao.observeTreatmentsBetween, LOT H5).
     */
    @Query("SELECT * FROM pregnancy_checks WHERE deletedAt IS NULL AND checkDate BETWEEN :from AND :to ORDER BY checkDate DESC")
    fun observePregnancyChecksBetween(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheckEntity>>

    /** Prochains agnelages : diagnostics positifs dont la date prévisionnelle est dans la fenêtre. */
    @Query(
        """
        SELECT * FROM pregnancy_checks WHERE deletedAt IS NULL
        AND result IN ('SINGLE','DOUBLE','MULTIPLE')
        AND expectedKindlingDate IS NOT NULL
        AND expectedKindlingDate BETWEEN :from AND :to
        ORDER BY expectedKindlingDate
        """
    )
    fun observeUpcomingKindlings(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheckEntity>>

    // ---- Agnelages ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertKindling(entity: KindlingEntity)

    @Update suspend fun updateKindling(entity: KindlingEntity)

    @Query("SELECT * FROM kindlings WHERE id = :id")
    suspend fun getKindling(id: String): KindlingEntity?

    @Query("SELECT * FROM kindlings WHERE id = :id")
    fun observeKindling(id: String): Flow<KindlingEntity?>

    @Query("SELECT * FROM kindlings WHERE motherId = :motherId AND deletedAt IS NULL ORDER BY kindlingDate DESC")
    fun observeKindlingsForMother(motherId: String): Flow<List<KindlingEntity>>

    @Query("SELECT * FROM kindlings WHERE deletedAt IS NULL ORDER BY kindlingDate DESC")
    fun observeKindlings(): Flow<List<KindlingEntity>>

    // ---- Agneaux nés ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLambs(entities: List<LambEntity>)

    @Update suspend fun updateLamb(entity: LambEntity)

    @Query("SELECT * FROM lambs WHERE id = :id")
    suspend fun getLamb(id: String): LambEntity?

    @Query("SELECT * FROM lambs WHERE kindlingId = :kindlingId AND deletedAt IS NULL")
    fun observeLambs(kindlingId: String): Flow<List<LambEntity>>

    @Query("SELECT * FROM lambs WHERE animalId = :animalId AND deletedAt IS NULL LIMIT 1")
    suspend fun getLambByAnimalId(animalId: String): LambEntity?

    // ---- Chaleurs ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHeat(entity: HeatObservationEntity)

    @Query("UPDATE heat_observations SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteHeat(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM heat_observations WHERE deletedAt IS NULL ORDER BY observedDate DESC")
    fun observeHeats(): Flow<List<HeatObservationEntity>>

    @Query("SELECT * FROM heat_observations WHERE id = :id")
    suspend fun getHeat(id: String): HeatObservationEntity?
}