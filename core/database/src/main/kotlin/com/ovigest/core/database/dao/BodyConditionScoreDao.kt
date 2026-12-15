package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ovigest.core.database.entity.BodyConditionScoreEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** LOT G4 — accès aux notes d'état corporel (pattern AnimalExitDao / GrowthDao). */
@Dao
interface BodyConditionScoreDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BodyConditionScoreEntity)

    @Update
    suspend fun update(entity: BodyConditionScoreEntity)

    @Query("SELECT * FROM body_condition_scores WHERE id = :id")
    suspend fun getById(id: String): BodyConditionScoreEntity?

    @Query("SELECT * FROM body_condition_scores WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY scoreDate DESC, createdAt DESC, id")
    fun observeForAnimal(animalId: String): Flow<List<BodyConditionScoreEntity>>

    @Query("SELECT * FROM body_condition_scores WHERE deletedAt IS NULL ORDER BY scoreDate DESC, createdAt DESC, id")
    fun observeAll(): Flow<List<BodyConditionScoreEntity>>

    @Query("UPDATE body_condition_scores SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Instant, deviceId: String, version: Long)
}