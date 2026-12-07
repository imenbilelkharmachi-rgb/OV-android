package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * LOT ASSISTANT — 4 tables ADDITIVES (schéma v6).
 *
 * Contrat de synchronisation respecté à l'identique des tables existantes :
 * createdAt / updatedAt / deletedAt / deletedByDeviceId / syncVersion / updatedByDeviceId.
 * `deletedByDeviceId` est OBLIGATOIRE : SyncApplier l'écrit lors d'un DELETE distant.
 * Horodatages en epoch millis (INTEGER) — même affinité que les tables historiques.
 * Aucune clé étrangère : les références (lot, personnel) sont souples et survivent aux tombstones.
 */

@Entity(tableName = "ta_workers")
data class TaskWorkerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val role: String,
    val phone: String?,
    val active: Int,
    val notes: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deletedByDeviceId: String?,
    val syncVersion: Long,
    val updatedByDeviceId: String,
)

@Entity(tableName = "ta_templates")
data class TaskTemplateEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String?,
    val domain: String,
    val recurrenceJson: String,
    val stepsJson: String,
    val estimatedMinutes: Int?,
    val priority: String,
    val graceDays: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deletedByDeviceId: String?,
    val syncVersion: Long,
    val updatedByDeviceId: String,
)

@Entity(
    tableName = "ta_plans",
    indices = [Index("catalogKey"), Index("templateId"), Index("assigneeId")],
)
data class TaskPlanEntity(
    @PrimaryKey val id: String,
    val catalogKey: String?,
    val templateId: String?,
    val titleOverride: String?,
    val domain: String,
    val recurrenceJson: String,
    val startDateEpochDay: Long,
    val graceDays: Int,
    val reminderEnabled: Int,
    val assigneeId: String?,
    val lotId: String?,
    val active: Int,
    val notes: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deletedByDeviceId: String?,
    val syncVersion: Long,
    val updatedByDeviceId: String,
)

@Entity(
    tableName = "ta_occurrences",
    indices = [
        Index(value = ["planId", "dueDateEpochDay"], unique = true),
        Index("dueDateEpochDay"),
        Index("status"),
        Index("assigneeId"),
    ],
)
data class TaskOccurrenceEntity(
    @PrimaryKey val id: String,
    val planId: String,
    val dueDateEpochDay: Long,
    val status: String,
    val startedAt: Long?,
    val completedAt: Long?,
    val doneStepIdsJson: String,
    val assigneeId: String?,
    val notes: String?,
    val costAmount: Double?,
    val expenseId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val deletedByDeviceId: String?,
    val syncVersion: Long,
    val updatedByDeviceId: String,
)