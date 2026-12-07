package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.AlertEntity
import com.ovigest.core.database.entity.EventEntity
import com.ovigest.core.domain.model.AlertStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface EventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvent(entity: EventEntity)

    @Query("SELECT * FROM events WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY eventDate DESC")
    fun observeEventsForAnimal(animalId: String): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE deletedAt IS NULL ORDER BY eventDate DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int): Flow<List<EventEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAlert(entity: AlertEntity)

    @Update suspend fun updateAlert(entity: AlertEntity)

    @Query("UPDATE alerts SET status = :status, resolvedAt = :resolvedAt, updatedAt = :now, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun setAlertStatus(id: String, status: AlertStatus, resolvedAt: Instant?, now: Instant, version: Long, deviceId: String)

    @Query(
        "SELECT * FROM alerts WHERE status = 'ACTIVE' AND deletedAt IS NULL " +
            "ORDER BY CASE severity WHEN 'CRITICAL' THEN 0 WHEN 'WARNING' THEN 1 ELSE 2 END, dueDate",
    )
    fun observeActiveAlerts(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts WHERE id = :id")
    suspend fun getAlert(id: String): AlertEntity?

    @Query("SELECT COUNT(*) FROM alerts WHERE status = 'ACTIVE' AND deletedAt IS NULL")
    fun observeActiveAlertCount(): Flow<Int>

    @Query("SELECT * FROM alerts WHERE sourceType = :sourceType AND sourceId = :sourceId AND status = 'ACTIVE' AND deletedAt IS NULL LIMIT 1")
    suspend fun findActiveAlertBySource(sourceType: String, sourceId: String): AlertEntity?

    @Query("SELECT * FROM alerts WHERE sourceType = :sourceType AND sourceId = :sourceId AND status = 'ACTIVE' AND deletedAt IS NULL")
    suspend fun activeAlertsForSource(sourceType: String, sourceId: String): List<AlertEntity>

    @Query("SELECT * FROM alerts WHERE animalId = :animalId AND status = 'ACTIVE' AND deletedAt IS NULL")
    suspend fun activeAlertsForAnimal(animalId: String): List<AlertEntity>
}