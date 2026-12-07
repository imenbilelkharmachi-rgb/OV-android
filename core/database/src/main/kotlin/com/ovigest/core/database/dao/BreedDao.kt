package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.BreedEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface BreedDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BreedEntity)

    @Update suspend fun update(entity: BreedEntity)

    @Query("UPDATE breeds SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM breeds WHERE id = :id")
    suspend fun getById(id: String): BreedEntity?

    @Query("SELECT * FROM breeds WHERE deletedAt IS NULL ORDER BY name")
    fun observeActive(): Flow<List<BreedEntity>>

    @Query("SELECT * FROM breeds WHERE deletedAt IS NULL AND name LIKE '%' || :query || '%' ORDER BY name")
    fun search(query: String): Flow<List<BreedEntity>>
}