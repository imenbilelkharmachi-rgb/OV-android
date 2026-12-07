package com.ovigest.core.database.mapper

import com.ovigest.core.database.entity.TaskOccurrenceEntity
import com.ovigest.core.database.entity.TaskPlanEntity
import com.ovigest.core.database.entity.TaskTemplateEntity
import com.ovigest.core.database.entity.TaskWorkerEntity
import com.ovigest.core.domain.model.Hemisphere
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskStep
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

/**
 * LOT ASSISTANT — conversions entité ↔ domaine.
 * Le JSON de récurrence est un contrat inter-appareils : ignoreUnknownKeys garantit qu'un
 * appareil plus ancien ne casse pas à la réception d'un type inconnu (il retombe sur Daily
 * et l'utilisateur est informé), encodeDefaults fige la forme émise.
 */
internal val TaskJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}

@Serializable
internal data class TaskStepDto(val id: String, val title: String)

internal fun TaskRecurrence.toJson(): String = TaskJson.encodeToString(TaskRecurrence.serializer(), this)

internal fun recurrenceFromJson(raw: String): TaskRecurrence =
    runCatching { TaskJson.decodeFromString(TaskRecurrence.serializer(), raw) }.getOrElse { TaskRecurrence.Daily }

internal fun stepsToJson(steps: List<TaskStep>): String =
    TaskJson.encodeToString(ListSerializer(TaskStepDto.serializer()), steps.map { TaskStepDto(it.id, it.title) })

internal fun stepsFromJson(raw: String): List<TaskStep> =
    runCatching { TaskJson.decodeFromString(ListSerializer(TaskStepDto.serializer()), raw) }
        .getOrElse { emptyList() }
        .map { TaskStep(it.id, it.title) }

internal fun idsToJson(ids: Set<String>): String =
    TaskJson.encodeToString(SetSerializer(String.serializer()), ids)

internal fun idsFromJson(raw: String): Set<String> =
    runCatching { TaskJson.decodeFromString(SetSerializer(String.serializer()), raw) }.getOrElse { emptySet() }

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    runCatching { enumValueOf<E>(name) }.getOrElse { fallback }

// ---- Personnel ----
internal fun TaskWorkerEntity.toDomain(): TaskWorker = TaskWorker(
    id = id, name = name, role = enumOr(role, WorkerRole.OTHER), phone = phone,
    active = active == 1, notes = notes,
    createdAt = Instant.ofEpochMilli(createdAt), updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun TaskWorker.toEntity(version: Long, device: String): TaskWorkerEntity = TaskWorkerEntity(
    id = id, name = name, role = role.name, phone = phone, active = if (active) 1 else 0, notes = notes,
    createdAt = createdAt.toEpochMilli(), updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
    deletedByDeviceId = if (deletedAt != null) device else null,
    syncVersion = version, updatedByDeviceId = device,
)

// ---- Modèles ----
internal fun TaskTemplateEntity.toDomain(): TaskTemplate = TaskTemplate(
    id = id, title = title, description = description, domain = enumOr(domain, TaskDomain.GENERAL),
    recurrence = recurrenceFromJson(recurrenceJson), steps = stepsFromJson(stepsJson),
    estimatedMinutes = estimatedMinutes, priority = enumOr(priority, TaskPriority.NORMAL), graceDays = graceDays,
    createdAt = Instant.ofEpochMilli(createdAt), updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun TaskTemplate.toEntity(version: Long, device: String): TaskTemplateEntity = TaskTemplateEntity(
    id = id, title = title, description = description, domain = domain.name,
    recurrenceJson = recurrence.toJson(), stepsJson = stepsToJson(steps),
    estimatedMinutes = estimatedMinutes, priority = priority.name, graceDays = graceDays,
    createdAt = createdAt.toEpochMilli(), updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
    deletedByDeviceId = if (deletedAt != null) device else null,
    syncVersion = version, updatedByDeviceId = device,
)

// ---- Planifications ----
internal fun TaskPlanEntity.toDomain(): TaskPlan = TaskPlan(
    id = id, catalogKey = catalogKey, templateId = templateId, titleOverride = titleOverride,
    domain = enumOr(domain, TaskDomain.GENERAL), recurrence = recurrenceFromJson(recurrenceJson),
    startDate = LocalDate.ofEpochDay(startDateEpochDay), graceDays = graceDays,
    reminderEnabled = reminderEnabled == 1, assigneeId = assigneeId, lotId = lotId,
    active = active == 1, notes = notes,
    createdAt = Instant.ofEpochMilli(createdAt), updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun TaskPlan.toEntity(version: Long, device: String): TaskPlanEntity = TaskPlanEntity(
    id = id, catalogKey = catalogKey, templateId = templateId, titleOverride = titleOverride,
    domain = domain.name, recurrenceJson = recurrence.toJson(), startDateEpochDay = startDate.toEpochDay(),
    graceDays = graceDays, reminderEnabled = if (reminderEnabled) 1 else 0,
    assigneeId = assigneeId, lotId = lotId, active = if (active) 1 else 0, notes = notes,
    createdAt = createdAt.toEpochMilli(), updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
    deletedByDeviceId = if (deletedAt != null) device else null,
    syncVersion = version, updatedByDeviceId = device,
)

// ---- Occurrences ----
internal fun TaskOccurrenceEntity.toDomain(): TaskOccurrence = TaskOccurrence(
    id = id, planId = planId, dueDate = LocalDate.ofEpochDay(dueDateEpochDay),
    status = enumOr(status, TaskStatus.PLANNED),
    startedAt = startedAt?.let(Instant::ofEpochMilli), completedAt = completedAt?.let(Instant::ofEpochMilli),
    doneStepIds = idsFromJson(doneStepIdsJson), assigneeId = assigneeId, notes = notes,
    costAmount = costAmount, expenseId = expenseId,
    createdAt = Instant.ofEpochMilli(createdAt), updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun TaskOccurrence.toEntity(version: Long, device: String): TaskOccurrenceEntity = TaskOccurrenceEntity(
    id = id, planId = planId, dueDateEpochDay = dueDate.toEpochDay(), status = status.name,
    startedAt = startedAt?.toEpochMilli(), completedAt = completedAt?.toEpochMilli(),
    doneStepIdsJson = idsToJson(doneStepIds), assigneeId = assigneeId, notes = notes,
    costAmount = costAmount, expenseId = expenseId,
    createdAt = createdAt.toEpochMilli(), updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
    deletedByDeviceId = if (deletedAt != null) device else null,
    syncVersion = version, updatedByDeviceId = device,
)

/** Utilisé par les tests JVM de round-trip. */
internal fun hemisphereOrDefault(name: String): Hemisphere = enumOr(name, Hemisphere.NORTH)