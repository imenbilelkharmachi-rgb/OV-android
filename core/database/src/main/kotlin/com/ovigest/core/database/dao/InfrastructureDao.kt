package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.EquipmentEntity
import com.ovigest.core.database.entity.MaintenanceTaskEntity
import com.ovigest.core.domain.model.MaintenanceStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** LOT 1 — Infrastructures : équipements + tâches de maintenance. */
@Dao
interface InfrastructureDao {
    // ---- Équipements ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEquipment(entity: EquipmentEntity)

    @Update suspend fun updateEquipment(entity: EquipmentEntity)

    @Query("SELECT * FROM equipment WHERE id = :id")
    suspend fun getEquipment(id: String): EquipmentEntity?

    @Query("UPDATE equipment SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteEquipment(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM equipment WHERE deletedAt IS NULL ORDER BY name")
    fun observeEquipment(): Flow<List<EquipmentEntity>>

    @Query("SELECT COUNT(*) FROM equipment WHERE locationId = :locationId AND deletedAt IS NULL")
    suspend fun countActiveEquipmentForLocation(locationId: String): Int

    @Query("SELECT COUNT(*) FROM maintenance_tasks WHERE equipmentId = :equipmentId AND deletedAt IS NULL")
    suspend fun countActiveTasksForEquipment(equipmentId: String): Int

    // ---- Maintenance ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTask(entity: MaintenanceTaskEntity)

    @Update suspend fun updateTask(entity: MaintenanceTaskEntity)

    @Query("SELECT * FROM maintenance_tasks WHERE id = :id")
    suspend fun getTask(id: String): MaintenanceTaskEntity?

    @Query("UPDATE maintenance_tasks SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteTask(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM maintenance_tasks WHERE deletedAt IS NULL AND (:status IS NULL OR status = :status) ORDER BY dueDate")
    fun observeTasks(status: MaintenanceStatus?): Flow<List<MaintenanceTaskEntity>>
}