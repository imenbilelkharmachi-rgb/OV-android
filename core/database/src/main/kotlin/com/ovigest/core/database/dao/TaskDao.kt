package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ovigest.core.database.entity.TaskOccurrenceEntity
import com.ovigest.core.database.entity.TaskPlanEntity
import com.ovigest.core.database.entity.TaskTemplateEntity
import com.ovigest.core.database.entity.TaskWorkerEntity
import kotlinx.coroutines.flow.Flow

/**
 * LOT ASSISTANT — accès données.
 * Aucune suppression physique : uniquement des tombstones (deletedAt + deletedByDeviceId).
 * insertOccurrenceIgnore + index unique = matérialisation idempotente (rejeu sans doublon).
 */
@Dao
interface TaskDao {

    // ---- Personnel ----
    @Query("SELECT * FROM ta_workers WHERE deletedAt IS NULL ORDER BY name")
    fun observeWorkers(): Flow<List<TaskWorkerEntity>>

    @Query("SELECT * FROM ta_workers WHERE id = :id")
    suspend fun worker(id: String): TaskWorkerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWorker(entity: TaskWorkerEntity)

    @Update suspend fun updateWorker(entity: TaskWorkerEntity)

    // ---- Modèles personnalisés ----
    @Query("SELECT * FROM ta_templates WHERE deletedAt IS NULL ORDER BY title")
    fun observeTemplates(): Flow<List<TaskTemplateEntity>>

    @Query("SELECT * FROM ta_templates WHERE id = :id")
    suspend fun template(id: String): TaskTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplate(entity: TaskTemplateEntity)

    @Update suspend fun updateTemplate(entity: TaskTemplateEntity)

    // ---- Planifications ----
    @Query("SELECT * FROM ta_plans WHERE deletedAt IS NULL ORDER BY createdAt")
    fun observePlans(): Flow<List<TaskPlanEntity>>

    @Query("SELECT * FROM ta_plans WHERE deletedAt IS NULL AND active = 1")
    suspend fun activePlans(): List<TaskPlanEntity>

    @Query("SELECT * FROM ta_plans WHERE deletedAt IS NULL AND templateId = :templateId")
    suspend fun plansByTemplate(templateId: String): List<TaskPlanEntity>

    @Query("SELECT * FROM ta_plans WHERE id = :id")
    suspend fun plan(id: String): TaskPlanEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlan(entity: TaskPlanEntity)

    @Update suspend fun updatePlan(entity: TaskPlanEntity)

    // ---- Occurrences ----
        // ---- Occurrences ----
    @Query(
        "SELECT * FROM ta_occurrences WHERE deletedAt IS NULL " +
            "AND dueDateEpochDay BETWEEN :from AND :to ORDER BY dueDateEpochDay, id",
    )
    fun observeOccurrences(from: Long, to: Long): Flow<List<TaskOccurrenceEntity>>

    @Query("SELECT * FROM ta_occurrences WHERE deletedAt IS NULL AND id = :id")
    fun observeOccurrence(id: String): Flow<TaskOccurrenceEntity?>

    @Query("SELECT * FROM ta_occurrences WHERE id = :id")
    suspend fun occurrence(id: String): TaskOccurrenceEntity?

    @Query("SELECT dueDateEpochDay FROM ta_occurrences WHERE planId = :planId")
    suspend fun occurrenceDates(planId: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrenceIgnore(entity: TaskOccurrenceEntity): Long

    @Update suspend fun updateOccurrence(entity: TaskOccurrenceEntity)

    @Query(
        "SELECT * FROM ta_occurrences WHERE planId = :planId AND deletedAt IS NULL " +
            "AND status IN ('PLANNED','IN_PROGRESS') AND dueDateEpochDay >= :from",
    )
    suspend fun openOccurrencesFrom(planId: String, from: Long): List<TaskOccurrenceEntity>

    @Query(
        "SELECT o.* FROM ta_occurrences o INNER JOIN ta_plans p ON p.id = o.planId " +
            "WHERE o.deletedAt IS NULL AND p.deletedAt IS NULL AND p.active = 1 AND p.reminderEnabled = 1 " +
            "AND o.status IN ('PLANNED','IN_PROGRESS') AND o.dueDateEpochDay <= :day " +
            "ORDER BY o.dueDateEpochDay, o.id",
    )
    suspend fun dueReminders(day: Long): List<TaskOccurrenceEntity>
}