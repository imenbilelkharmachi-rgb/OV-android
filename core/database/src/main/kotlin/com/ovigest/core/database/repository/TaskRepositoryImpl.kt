package com.ovigest.core.database.repository

import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.dao.TaskDao
import com.ovigest.core.database.mapper.recurrenceFromJson
import com.ovigest.core.database.mapper.idsFromJson
import com.ovigest.core.database.mapper.idsToJson
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskEntityTypes
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.domain.task.TaskRecurrenceEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT ASSISTANT — repository.
 *
 * Mêmes garanties que les repositories historiques :
 *  - TOUTE écriture passe par `writer.transaction { }` : transaction Room + version de changelog
 *    monotone (`stamp()`) + publication (`logEntity(...)`) atomiques ;
 *  - une version PAR entité (paging incrémental sûr) ;
 *  - suppression logique + `deletedByDeviceId` (exigence SyncApplier) ;
 *  - `createdAt` d'origine préservé en édition ;
 *  - matérialisation idempotente : index unique (planId, dueDate) + INSERT IGNORE.
 *
 * Les helpers `stamp()` / `logEntity()` sont des membres de `SyncWriter.Tx` (receveur de
 * `writer.transaction { }`) ; les helpers privés ci-dessous sont donc des extensions `SyncWriter.Tx`.
 */
@Singleton
class TaskRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val writer: SyncWriter,
    private val devices: DeviceIdProvider,
    private val clock: AppClock,
) : TaskAssistantRepository {

    // ==================== Lectures ====================

    override fun observeWorkers(): Flow<List<TaskWorker>> =
        dao.observeWorkers().map { list -> list.map { it.toDomain() } }

    override fun observeTemplates(): Flow<List<com.ovigest.core.domain.model.TaskTemplate>> =
        dao.observeTemplates().map { list -> list.map { it.toDomain() } }

    override fun observePlans(): Flow<List<TaskPlan>> =
        dao.observePlans().map { list -> list.map { it.toDomain() } }

    override fun observeOccurrences(from: LocalDate, to: LocalDate): Flow<List<TaskOccurrence>> =
        dao.observeOccurrences(from.toEpochDay(), to.toEpochDay()).map { list -> list.map { it.toDomain() } }

    override fun observeOccurrence(id: String): Flow<TaskOccurrence?> =
        dao.observeOccurrence(id).map { it?.toDomain() }

    // ==================== Personnel ====================

    override suspend fun saveWorker(worker: TaskWorker): AppResult<TaskWorker> = appResultOf {
        val name = worker.name.trim()
        if (name.isEmpty()) throw com.ovigest.core.common.result.AppException(
            appError("worker_name_required", "ta_err_name"),
        )
        writer.transaction {
            val existing = dao.worker(worker.id)
            val stamp = stamp()
            val now = clock.now()
            val saved = worker.copy(
                name = name,
                phone = worker.phone?.trim()?.ifBlank { null },
                createdAt = existing?.let { java.time.Instant.ofEpochMilli(it.createdAt) } ?: now,
                updatedAt = now,
            )
            val entity = saved.toEntity(stamp.version, devices.deviceId())
            if (existing == null) {
                dao.insertWorker(entity)
                logEntity(TaskEntityTypes.WORKER, saved.id, SyncOperation.CREATE, entity, stamp.version)
            } else {
                dao.updateWorker(entity)
                logEntity(TaskEntityTypes.WORKER, saved.id, SyncOperation.UPDATE, entity, stamp.version)
            }
            saved
        }
    }

    override suspend fun deleteWorker(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.worker(id) ?: return@transaction Unit
            if (existing.deletedAt != null) return@transaction Unit
            val stamp = stamp()
            val device = devices.deviceId()
            val now = clock.now().toEpochMilli()
            val entity = existing.copy(
                deletedAt = now, deletedByDeviceId = device, updatedAt = now,
                syncVersion = stamp.version, updatedByDeviceId = device,
            )
            dao.updateWorker(entity)
            logEntity(TaskEntityTypes.WORKER, id, SyncOperation.DELETE, entity, stamp.version)
            // Les affectations restent lisibles (nom conservé) mais ne sont plus proposées.
            Unit
        }
    }

    // ==================== Modèles personnalisés ====================

    override suspend fun saveTemplate(template: TaskTemplate): AppResult<TaskTemplate> = appResultOf {
        val title = template.title.trim()
        if (title.isEmpty()) throw com.ovigest.core.common.result.AppException(
            appError("template_title_required", "ta_err_title"),
        )
        writer.transaction {
            val existing = dao.template(template.id)
            val stamp = stamp()
            val now = clock.now()
            val saved = template.copy(
                title = title,
                steps = template.steps.filter { it.title.isNotBlank() },
                graceDays = template.graceDays.coerceIn(0, 60),
                createdAt = existing?.let { java.time.Instant.ofEpochMilli(it.createdAt) } ?: now,
                updatedAt = now,
            )
            val entity = saved.toEntity(stamp.version, devices.deviceId())
            if (existing == null) {
                dao.insertTemplate(entity)
                logEntity(TaskEntityTypes.TEMPLATE, saved.id, SyncOperation.CREATE, entity, stamp.version)
            } else {
                dao.updateTemplate(entity)
                logEntity(TaskEntityTypes.TEMPLATE, saved.id, SyncOperation.UPDATE, entity, stamp.version)
            }
            saved
        }
    }

    override suspend fun deleteTemplate(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.template(id) ?: return@transaction Unit
            val device = devices.deviceId()
            val now = clock.now().toEpochMilli()
            val stamp = stamp()
            val entity = existing.copy(
                deletedAt = now, deletedByDeviceId = device, updatedAt = now,
                syncVersion = stamp.version, updatedByDeviceId = device,
            )
            dao.updateTemplate(entity)
            logEntity(TaskEntityTypes.TEMPLATE, id, SyncOperation.DELETE, entity, stamp.version)

            // Les plans issus de ce modèle sont désactivés ; l'historique exécuté est conservé.
            dao.plansByTemplate(id).forEach { plan ->
                val planStamp = stamp()
                val updated = plan.copy(
                    active = 0, updatedAt = now,
                    syncVersion = planStamp.version, updatedByDeviceId = device,
                )
                dao.updatePlan(updated)
                logEntity(TaskEntityTypes.PLAN, plan.id, SyncOperation.UPDATE, updated, planStamp.version)
                tombstoneOpen(plan.id, now, device)
            }
            Unit
        }
    }

    // ==================== Planifications ====================

    override suspend fun savePlan(plan: TaskPlan): AppResult<TaskPlan> = appResultOf {
        if ((plan.catalogKey == null) == (plan.templateId == null)) {
            throw com.ovigest.core.common.result.AppException(appError("plan_source_invalid", "ta_err_source"))
        }
        writer.transaction {
            val existing = dao.plan(plan.id)
            // CORRECTIF DB‑4 : à la CRÉATION, un plan issu d'un modèle doit référencer un modèle
            // existant non supprimé (pas de référence source pendante). En édition, le lien est
            // informatif (récurrence déjà copiée) : aucune garde supplémentaire, zéro régression.
            //
            // CORRECTIF COMPILATION : capture LOCALE de plan.templateId avant le test de nullité.
            // `templateId` est une propriété publique d'un autre module (core/domain) : Kotlin
            // interdit le smart cast de String? vers String après `!= null` sur ce type de
            // propriété (« Smart cast … impossible … public API property declared in different
            // module »). Une val locale est, elle, smart‑castable. Sémantique inchangée.
            val templateId = plan.templateId
            if (existing == null && templateId != null) {
                val template = dao.template(templateId)
                if (template == null || template.deletedAt != null) {
                    throw com.ovigest.core.common.result.AppException(appError("task_not_found", "ta_err_notfound"))
                }
            }
            val stamp = stamp()
            val now = clock.now()
            val saved = plan.copy(
                titleOverride = plan.titleOverride?.trim()?.ifBlank { null },
                graceDays = plan.graceDays.coerceIn(0, 60),
                createdAt = existing?.let { java.time.Instant.ofEpochMilli(it.createdAt) } ?: now,
                updatedAt = now,
            )
            val entity = saved.toEntity(stamp.version, devices.deviceId())
            if (existing == null) {
                dao.insertPlan(entity)
                logEntity(TaskEntityTypes.PLAN, saved.id, SyncOperation.CREATE, entity, stamp.version)
            } else {
                dao.updatePlan(entity)
                logEntity(TaskEntityTypes.PLAN, saved.id, SyncOperation.UPDATE, entity, stamp.version)
                if (!saved.active) tombstoneOpen(saved.id, now.toEpochMilli(), devices.deviceId())
            }
            saved
        }
    }

    override suspend fun deletePlan(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.plan(id) ?: return@transaction Unit
            val stamp = stamp()
            val device = devices.deviceId()
            val now = clock.now().toEpochMilli()
            val entity = existing.copy(
                deletedAt = now, deletedByDeviceId = device, updatedAt = now,
                syncVersion = stamp.version, updatedByDeviceId = device,
            )
            dao.updatePlan(entity)
            logEntity(TaskEntityTypes.PLAN, id, SyncOperation.DELETE, entity, stamp.version)
            tombstoneOpen(id, now, device)
            Unit
        }
    }

    /**
     * Invalide les occurrences OUVERTES à venir du plan.
     * Une version de changelog PAR occurrence (paging incrémental sûr), jamais de version partagée.
     */
    private suspend fun SyncWriter.Tx.tombstoneOpen(planId: String, nowMillis: Long, device: String) {
        val today = LocalDate.ofInstant(clock.now(), java.time.ZoneId.systemDefault()).toEpochDay()
        val targets = dao.openOccurrencesFrom(planId, today)
        targets.forEach { row ->
            val stamp = stamp()
            val entity = row.copy(
                deletedAt = nowMillis, deletedByDeviceId = device, updatedAt = nowMillis,
                syncVersion = stamp.version, updatedByDeviceId = device,
            )
            dao.updateOccurrence(entity)
            logEntity(TaskEntityTypes.OCCURRENCE, row.id, SyncOperation.DELETE, entity, stamp.version)
        }
    }

    // ==================== Exécution ====================

    override suspend fun startOccurrence(id: String): AppResult<Unit> = mutate(id) { entity, now ->
        if (entity.status == TaskStatus.PLANNED.name) {
            entity.copy(status = TaskStatus.IN_PROGRESS.name, startedAt = entity.startedAt ?: now)
        } else entity
    }

    override suspend fun setOccurrenceStatus(id: String, status: TaskStatus): AppResult<Unit> =
        mutate(id) { entity, now ->
            when (status) {
                TaskStatus.IN_PROGRESS -> entity.copy(
                    status = status.name, startedAt = entity.startedAt ?: now, completedAt = null,
                )
                TaskStatus.PLANNED -> entity.copy(status = status.name, completedAt = null)
                TaskStatus.SKIPPED -> entity.copy(status = status.name, completedAt = now)
                TaskStatus.DONE -> entity.copy(status = status.name, completedAt = now)
            }
        }

    override suspend fun setStepDone(id: String, stepId: String, done: Boolean): AppResult<Unit> =
        mutate(id) { entity, now ->
            val ids = idsFromJson(entity.doneStepIdsJson).toMutableSet()
            if (done) ids.add(stepId) else ids.remove(stepId)
            val started = entity.startedAt ?: if (done) now else null
            val status =
                if (done && entity.status == TaskStatus.PLANNED.name) TaskStatus.IN_PROGRESS.name else entity.status
            entity.copy(doneStepIdsJson = idsToJson(ids), startedAt = started, status = status)
        }

    override suspend fun setOccurrenceAssignee(id: String, workerId: String?): AppResult<Unit> =
        mutate(id) { entity, _ -> entity.copy(assigneeId = workerId) }

    override suspend fun setOccurrenceNotes(id: String, notes: String?): AppResult<Unit> =
        mutate(id) { entity, _ -> entity.copy(notes = notes?.trim()?.ifBlank { null }) }

    /**
     * CORRECTIF DB‑5 (NF‑1) : le coût est une colonne REAL (ta_occurrences.costAmount) qui
     * alimente les statistiques de tâches. TaskInput.parseCost rejette déjà NaN/±∞ côté UI,
     * mais la validation finale doit rester dans le repository (passerelle unique d'écriture,
     * y compris appels hors UI). Un coût non fini ou négatif est refusé AVANT toute écriture.
     * `cost` est un paramètre de fonction : le smart cast après `!= null` est autorisé.
     */
    override suspend fun completeOccurrence(id: String, cost: Double?, expenseId: String?): AppResult<Unit> {
        if (cost != null && (!cost.isFinite() || cost < 0.0)) {
            return AppResult.failure(appError("cost_invalid", "error_cost_invalid"))
        }
        return mutate(id) { entity, now ->
            entity.copy(
                status = TaskStatus.DONE.name, completedAt = now,
                startedAt = entity.startedAt ?: now, costAmount = cost, expenseId = expenseId,
            )
        }
    }

    private suspend fun mutate(
        id: String,
        block: (com.ovigest.core.database.entity.TaskOccurrenceEntity, Long) -> com.ovigest.core.database.entity.TaskOccurrenceEntity,
    ): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.occurrence(id)
                ?: throw com.ovigest.core.common.result.AppException(appError("task_not_found", "ta_err_notfound"))
            if (existing.deletedAt != null) {
                throw com.ovigest.core.common.result.AppException(appError("task_not_found", "ta_err_notfound"))
            }
            val stamp = stamp()
            val device = devices.deviceId()
            val now = clock.now().toEpochMilli()
            val updated = block(existing, now).copy(
                updatedAt = now, syncVersion = stamp.version, updatedByDeviceId = device,
            )
            dao.updateOccurrence(updated)
            logEntity(TaskEntityTypes.OCCURRENCE, id, SyncOperation.UPDATE, updated, stamp.version)
            Unit
        }
    }

    // ==================== Matérialisation ====================

    override suspend fun materializeHorizon(
        today: LocalDate,
        horizonDays: Int,
        anchors: TaskAnchorContext,
    ): AppResult<Int> = appResultOf {
        writer.transaction {
            val to = today.plusDays(horizonDays.coerceIn(1, 400).toLong())
            var created = 0
            dao.activePlans().forEach { plan ->
                val start = LocalDate.ofEpochDay(plan.startDateEpochDay)
                val from = maxOf(start, today.minusDays(plan.graceDays.toLong()))
                if (from.isAfter(to)) return@forEach
                val known = dao.occurrenceDates(plan.id).toHashSet()
                val dates = TaskRecurrenceEngine.occurrences(recurrenceFromJson(plan.recurrenceJson), from, to, anchors)
                dates.forEach { date ->
                    if (date.toEpochDay() in known) return@forEach
                    val stamp = stamp()
                    val device = devices.deviceId()
                    val now = clock.now()
                    val occurrence = TaskOccurrence(
                        id = newUuid(), planId = plan.id, dueDate = date, status = TaskStatus.PLANNED,
                        startedAt = null, completedAt = null, doneStepIds = emptySet(),
                        assigneeId = plan.assigneeId, notes = null, costAmount = null, expenseId = null,
                        createdAt = now, updatedAt = now, deletedAt = null,
                    )
                    val entity = occurrence.toEntity(stamp.version, device)
                    if (dao.insertOccurrenceIgnore(entity) != -1L) {
                        logEntity(TaskEntityTypes.OCCURRENCE, occurrence.id, SyncOperation.CREATE, entity, stamp.version)
                        created++
                    }
                }
            }
            created
        }
    }

    override suspend fun dueReminders(day: LocalDate): List<Pair<TaskOccurrence, TaskPlan>> {
        val rows = dao.dueReminders(day.toEpochDay())
        if (rows.isEmpty()) return emptyList()
        val plans = dao.activePlans().associateBy { it.id }
        return rows.mapNotNull { row ->
            val plan = plans[row.planId] ?: return@mapNotNull null
            row.toDomain() to plan.toDomain()
        }
    }
}