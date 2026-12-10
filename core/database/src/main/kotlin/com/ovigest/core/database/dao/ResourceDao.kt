package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ovigest.core.database.entity.ResourceEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface ResourceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ResourceEntity)

    @Update suspend fun update(entity: ResourceEntity)

    @Query("UPDATE resources SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM resources WHERE id = :id")
    suspend fun getById(id: String): ResourceEntity?

    @Query("SELECT * FROM resources WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE ownerType = :ownerType AND ownerId = :ownerId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeForOwner(ownerType: String, ownerId: String): Flow<List<ResourceEntity>>
}