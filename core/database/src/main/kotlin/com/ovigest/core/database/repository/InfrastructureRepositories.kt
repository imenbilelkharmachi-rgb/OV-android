package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.EconomicsDao
import com.ovigest.core.database.dao.EventDao
import com.ovigest.core.database.dao.FlockDao
import com.ovigest.core.database.dao.InfrastructureDao
import com.ovigest.core.database.dao.NutritionDao
import com.ovigest.core.database.entity.*
import com.ovigest.core.database.mapper.*
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.InfrastructureRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Types d'entités du changelog pour l'infrastructure.
 * Identifiants STABLES (contrat de synchronisation) : ne jamais renommer.
 */
object InfraEntityTypes {
    const val EQUIPMENT = "equipment"
    const val MAINTENANCE_TASK = "maintenance_task"
}

/**
 * LOT 1 — Infrastructures : équipements (CRUD gardé), maintenance planifiée,
 * complétion transactionnelle avec dépense optionnelle, emplacements supprimables
 * uniquement s'ils ne sont plus utilisés. Toutes les écritures : SyncWriter
 * (transaction + changelog + tombstones), une version par entité.
 *
 * CORRECTIF CRITIQUE NF-1 — coûts FINIS. `cost < 0.0` laisse passer +∞ :
 * equipment.purchaseCost et maintenance_tasks.cost sont des colonnes REAL, et la
 * dépense générée alimente transactions.amount (REAL NOT NULL) → totaux économiques
 * infinis → fractions NaN dans les graphiques → crash de composition persistant.
 */
@Singleton
class InfrastructureRepositoryImpl @Inject constructor(
    private val dao: InfrastructureDao,
    private val flockDao: FlockDao,
    private val nutritionDao: NutritionDao,
    private val economicsDao: EconomicsDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : InfrastructureRepository {

    private fun SyncWriter.Tx.today(): LocalDate = now.atZone(ZoneId.systemDefault()).toLocalDate()

    override fun observeEquipment(): Flow<List<Equipment>> = dao.observeEquipment().map { it.map(EquipmentEntity::toDomain) }

    override suspend fun saveEquipment(equipment: Equipment): AppResult<Equipment> = appResultOf {
        writer.transaction {
            if (equipment.name.isBlank()) throw AppException(appError("equipment_name_required", "error_equipment_name_required"))
            val cost = equipment.purchaseCost
            // NF-1 : fini ET positif ou nul.
            if (cost != null && (!cost.isFinite() || cost < 0.0)) throw AppException(appError("cost_invalid", "error_cost_invalid"))
            val pDate = equipment.purchaseDate
            if (pDate != null && pDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val locId = equipment.locationId
            if (locId != null) {
                val location = flockDao.getLocation(locId)
                if (location == null || location.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            }
            val existing = dao.getEquipment(equipment.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = equipment.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertEquipment(entity) else dao.updateEquipment(entity)
            logEntity(InfraEntityTypes.EQUIPMENT, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Suppression LOGIQUE refusée si des tâches actives référencent l'équipement. */
    override suspend fun deleteEquipment(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getEquipment(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (dao.countActiveTasksForEquipment(id) > 0) {
                throw AppException(appError("equipment_in_use", "error_equipment_in_use"))
            }
            val stamp = stamp()
            dao.softDeleteEquipment(id, now, deviceId, stamp.version)
            log(InfraEntityTypes.EQUIPMENT, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    override fun observeTasks(status: MaintenanceStatus?): Flow<List<MaintenanceTask>> =
        dao.observeTasks(status).map { it.map(MaintenanceTaskEntity::toDomain) }

    /**
     * Création/édition d'une tâche PLANIFIÉE : le statut, la date de fin, le coût final
     * et le lien transaction sont pilotés exclusivement par completeTask (préserve l'historique).
     */
    override suspend fun saveTask(task: MaintenanceTask): AppResult<MaintenanceTask> = appResultOf {
        writer.transaction {
            if (task.title.isBlank()) throw AppException(appError("task_title_required", "error_task_title_required"))
            val eqId = task.equipmentId
            if (eqId != null) {
                val equipment = dao.getEquipment(eqId)
                if (equipment == null || equipment.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            }
            val locId = task.locationId
            if (locId != null) {
                val location = flockDao.getLocation(locId)
                if (location == null || location.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            }
            val existing = dao.getTask(task.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = task.copy(
                status = existing?.status ?: MaintenanceStatus.PLANNED,
                completedDate = existing?.completedDate,
                transactionId = existing?.transactionId,
                cost = existing?.cost ?: task.cost,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertTask(entity) else dao.updateTask(entity)
            logEntity(InfraEntityTypes.MAINTENANCE_TASK, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /**
     * COMPLÉTION TRANSACTIONNELLE : tâche DONE + (optionnel) dépense MAINTENANCE dans la
     * devise active + événement. La transaction financière est insérée AVANT la mise à jour
     * de la tâche (FK), le tout dans une seule transaction Room : tout ou rien.
     * CORRECTIF NF-1 : coût FINI (colonne REAL + transactions.amount REAL NOT NULL).
     */
    override suspend fun completeTask(taskId: String, date: LocalDate, cost: Double?, recordExpense: Boolean, currency: String): AppResult<MaintenanceTask> = appResultOf {
        writer.transaction {
            val previous = dao.getTask(taskId) ?: throw AppException(appError("not_found", "error_not_found"))
            if (previous.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (previous.status != MaintenanceStatus.PLANNED) throw AppException(appError("task_not_planned", "error_task_not_planned"))
            if (date.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            // NF-1 : fini ET positif ou nul.
            if (cost != null && (!cost.isFinite() || cost < 0.0)) throw AppException(appError("cost_invalid", "error_cost_invalid"))
            var transactionId: String? = null
            if (recordExpense && cost != null && cost > 0.0) {
                val transaction = FinancialTransaction(
                    id = newUuid(), type = TransactionType.EXPENSE, category = TransactionCategory.MAINTENANCE,
                    transactionDate = date, amount = cost, currency = currency,
                    label = previous.title, partnerId = null, animalId = null, lotId = null,
                    paymentMethod = null, notes = previous.notes, createdAt = now, updatedAt = now, deletedAt = null,
                )
                val txStamp = stamp()
                val txEntity = transaction.toEntity(txStamp)
                economicsDao.insertTransaction(txEntity)
                logEntity(EntityTypes.TRANSACTION, transaction.id, SyncOperation.CREATE, txEntity, txStamp.version)
                transactionId = transaction.id
            }
            val model = previous.toDomain().copy(
                status = MaintenanceStatus.DONE, completedDate = date,
                cost = cost, transactionId = transactionId, updatedAt = now,
            )
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateTask(entity)
            logEntity(InfraEntityTypes.MAINTENANCE_TASK, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.OTHER, now, "event_maintenance_done", previous.title, null, null, InfraEntityTypes.MAINTENANCE_TASK, taskId, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    /**
     * ANNULATION MÉTIER : PLANNED → CANCELLED. Contrairement à deleteTask (tombstone),
     * la tâche reste visible dans l'historique avec le statut Annulée ; aucune dépense
     * ni événement n'est généré. Refusée si la tâche n'est pas planifiée.
     * Même mécanique que completeTask : une seule transaction Room + changelog UPDATE.
     */
    override suspend fun cancelTask(id: String): AppResult<MaintenanceTask> = appResultOf {
        writer.transaction {
            val existing = dao.getTask(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (existing.status != MaintenanceStatus.PLANNED) {
                throw AppException(appError("task_not_cancellable", "error_task_not_cancellable"))
            }
            val model = existing.toDomain().copy(status = MaintenanceStatus.CANCELLED, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateTask(entity)
            logEntity(InfraEntityTypes.MAINTENANCE_TASK, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Suppression LOGIQUE de la tâche ; la dépense liée est CONSERVÉE (historique financier). */
    override suspend fun deleteTask(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getTask(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteTask(id, now, deviceId, stamp.version)
            log(InfraEntityTypes.MAINTENANCE_TASK, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /**
     * Emplacement supprimable uniquement s'il n'est plus utilisé (animaux, lots, stocks,
     * équipements actifs). CORRECTIF DB‑2 : les emplacements ENFANTS actifs sont aussi
     * vérifiés — un parent ne peut pas être supprimé en laissant une hiérarchie orpheline.
     */
    override suspend fun deleteLocation(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val location = flockDao.getLocation(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (location.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val inUse = flockDao.countActiveByLocation(id) > 0 ||
                flockDao.countLotsByLocation(id) > 0 ||
                nutritionDao.countActiveStocksForLocation(id) > 0 ||
                dao.countActiveEquipmentForLocation(id) > 0 ||
                flockDao.countActiveChildLocations(id) > 0
            if (inUse) throw AppException(appError("location_in_use", "error_location_in_use"))
            val stamp = stamp()
            flockDao.softDeleteLocation(id, now, deviceId, stamp.version)
            log(EntityTypes.LOCATION, id, SyncOperation.DELETE, null, stamp.version)
        }
    }
}