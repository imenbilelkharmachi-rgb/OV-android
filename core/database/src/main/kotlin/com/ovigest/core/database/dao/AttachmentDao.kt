package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.AttachmentEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface AttachmentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AttachmentEntity)

    @Update suspend fun update(entity: AttachmentEntity)

    @Query("UPDATE attachments SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun getById(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachments WHERE ownerType = :ownerType AND ownerId = :ownerId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeForOwner(ownerType: String, ownerId: String): Flow<List<AttachmentEntity>>

    /** LOT RESSOURCES+ (additif) : bibliothèque globale, tous propriétaires, tombstones exclus. */
    @Query("SELECT * FROM attachments WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE deletedAt IS NULL")
    suspend fun allActive(): List<AttachmentEntity>
}