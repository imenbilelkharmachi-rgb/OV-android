package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * LOT ASSISTANT — 4 tables ADDITIVES (schéma v6).
 *
 * CORRECTIF CRITIQUE : @Serializable est OBLIGATOIRE — SyncWriter.Tx.logEntity sérialise
 * l'entité via SyncJson.encode (serializer reifié). Sans l'annotation, toute écriture
 * levait SerializationException → AppResult.Failure("unexpected") : module inopérant.
 * Les champs sont identiques au schéma exporté 6.json (aucune migration nécessaire).
 *
 * Contrat de synchronisation respecté : createdAt / updatedAt / deletedAt /
 * deletedByDeviceId / syncVersion / updatedByDeviceId. Horodatages epoch millis (INTEGER).
 * Aucune clé étrangère : références souples survivant aux tombstones.
 */

@Entity(tableName = "ta_workers")
@Serializable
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
@Serializable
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
@Serializable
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
@Serializable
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