package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.GrowthTargetEntity
import com.ovigest.core.database.entity.WeighingEntity
import com.ovigest.core.domain.model.Sex
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface GrowthDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWeighing(entity: WeighingEntity)

    @Update suspend fun updateWeighing(entity: WeighingEntity)

    @Query("UPDATE weighings SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteWeighing(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM weighings WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY weighingDate")
    fun observeWeighings(animalId: String): Flow<List<WeighingEntity>>

    @Query("SELECT * FROM weighings WHERE lotId = :lotId AND deletedAt IS NULL ORDER BY weighingDate DESC")
    fun observeLotWeighings(lotId: String): Flow<List<WeighingEntity>>

    @Query("SELECT * FROM weighings WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY weighingDate DESC LIMIT 1")
    suspend fun latestWeighing(animalId: String): WeighingEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTarget(entity: GrowthTargetEntity)

    @Update suspend fun updateTarget(entity: GrowthTargetEntity)

    @Query("SELECT * FROM growth_targets WHERE deletedAt IS NULL AND (breedId IS NULL OR breedId = :breedId) AND (sex IS NULL OR sex = :sex) ORDER BY ageDays")
    fun observeTargets(breedId: String?, sex: Sex?): Flow<List<GrowthTargetEntity>>

    @Query("SELECT * FROM weighings WHERE id = :id")
    suspend fun getWeighing(id: String): WeighingEntity?

    // ---- LOT G3 : requêtes ADDITIVES (aucune entité touchée, aucune migration) ----

    @Query("SELECT * FROM growth_targets WHERE id = :id")
    suspend fun getTarget(id: String): GrowthTargetEntity?

    @Query("UPDATE growth_targets SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteTarget(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM growth_targets WHERE deletedAt IS NULL ORDER BY ageDays")
    fun observeAllTargets(): Flow<List<GrowthTargetEntity>>

    /**
     * Garde doublon : un seul objectif actif par (race, sexe, âge).
     * Sémantique NULL = joker : deux objectifs « toutes races / tous sexes » au même âge
     * sont des doublons ; NULL vs valeur renseignée ne collisionne pas.
     */
    @Query(
        "SELECT COUNT(*) FROM growth_targets WHERE deletedAt IS NULL AND ageDays = :ageDays " +
            "AND ((breedId IS NULL AND :breedId IS NULL) OR breedId = :breedId) " +
            "AND ((sex IS NULL AND :sex IS NULL) OR sex = :sex) AND id != :excludeId",
    )
    suspend fun countDuplicateTarget(ageDays: Int, breedId: String?, sex: Sex?, excludeId: String): Int
}