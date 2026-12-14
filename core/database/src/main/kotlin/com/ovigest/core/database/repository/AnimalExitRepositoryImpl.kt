package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.AnimalExitDao
import com.ovigest.core.database.dao.EventDao
import com.ovigest.core.database.dao.FlockDao
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.AnimalExit
import com.ovigest.core.domain.model.EventKind
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import com.ovigest.core.domain.model.FarmEvent
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.repository.AnimalExitRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT SORTIES Cheptel — passerelle d'écriture des sorties non commerciales.
 * Pattern FlockRepositoryImpl.transferAnimal : une transaction SyncWriter, un tampon par
 * entité, changelog ANIMAL (UPDATE) + ANIMAL_EXIT (CREATE/DELETE) + EVENT (CREATE).
 * Clés d'erreur réutilisant les ressources existantes : aucune chaîne ajoutée par ce lot.
 */
@Singleton
class AnimalExitRepositoryImpl @Inject constructor(
    private val dao: AnimalExitDao,
    private val flockDao: FlockDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : AnimalExitRepository {

    override fun observeExits(): Flow<List<AnimalExit>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeExitsForAnimal(animalId: String): Flow<List<AnimalExit>> =
        dao.observeForAnimal(animalId).map { list -> list.map { it.toDomain() } }

    override suspend fun recordExit(
        animalId: String,
        kind: ExitKind,
        exitDate: LocalDate,
        cause: ExitCause?,
        notes: String?,
    ): AppResult<AnimalExit> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(animalId)
                ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null || animal.lifeStatus != LifeStatus.ALIVE) {
                throw AppException(appError("animal_not_found", "error_animal_not_found"))
            }
            if (dao.getActiveForAnimal(animalId) != null) {
                throw AppException(appError("exit_exists", "error_not_found"))
            }
            val today = LocalDate.ofInstant(now, ZoneId.systemDefault())
            if (exitDate.isAfter(today)) throw AppException(appError("date_future", "error_date_future"))
            val birth = animal.birthDate
            if (birth != null && exitDate.isBefore(birth)) {
                throw AppException(appError("exit_before_birth", "error_not_found"))
            }

            val animalStamp = stamp()
            val updatedAnimal = animal.copy(
                lifeStatus = lifeStatusOf(kind),
                updatedAt = now,
                syncVersion = animalStamp.version,
                updatedByDeviceId = animalStamp.deviceId,
            )
            flockDao.updateAnimal(updatedAnimal)
            logEntity(EntityTypes.ANIMAL, animalId, SyncOperation.UPDATE, updatedAnimal, animalStamp.version)

            val model = AnimalExit(
                id = newUuid(),
                animalId = animalId,
                kind = kind,
                exitDate = exitDate,
                cause = cause,
                notes = notes?.trim()?.ifBlank { null },
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
            val exitStamp = stamp()
            val entity = model.toEntity(exitStamp)
            dao.insert(entity)
            logEntity(EntityTypes.ANIMAL_EXIT, entity.id, SyncOperation.CREATE, entity, exitStamp.version)

            val event = FarmEvent(
                id = newUuid(),
                kind = EventKind.OTHER,
                eventDate = now,
                title = "Sortie du cheptel",
                details = kind.name,
                animalId = animalId,
                lotId = animal.lotId,
                sourceType = EntityTypes.ANIMAL_EXIT,
                sourceId = model.id,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    override suspend fun undoExit(exitId: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val exit = dao.getById(exitId) ?: throw AppException(appError("not_found", "error_not_found"))
            if (exit.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))

            val animal = flockDao.getAnimal(exit.animalId)
            if (animal != null && animal.deletedAt == null && animal.lifeStatus == lifeStatusOf(exit.kind)) {
                val animalStamp = stamp()
                val restored = animal.copy(
                    lifeStatus = LifeStatus.ALIVE,
                    updatedAt = now,
                    syncVersion = animalStamp.version,
                    updatedByDeviceId = animalStamp.deviceId,
                )
                flockDao.updateAnimal(restored)
                logEntity(EntityTypes.ANIMAL, animal.id, SyncOperation.UPDATE, restored, animalStamp.version)
            }

            val exitStamp = stamp()
            dao.softDelete(exitId, now, exitStamp.deviceId, exitStamp.version)
            log(EntityTypes.ANIMAL_EXIT, exitId, SyncOperation.DELETE, null, exitStamp.version)

            val event = FarmEvent(
                id = newUuid(),
                kind = EventKind.OTHER,
                eventDate = now,
                title = "Annulation de sortie",
                details = exit.kind.name,
                animalId = exit.animalId,
                lotId = animal?.lotId,
                sourceType = EntityTypes.ANIMAL_EXIT,
                sourceId = exitId,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
        }
    }

    override suspend fun undoActiveExit(animalId: String): AppResult<Unit> {
        val active = dao.getActiveForAnimal(animalId) ?: return appResultOf { Unit }
        return undoExit(active.id)
    }

    private fun lifeStatusOf(kind: ExitKind): LifeStatus = when (kind) {
        ExitKind.DEATH -> LifeStatus.DEAD
        ExitKind.CULLING -> LifeStatus.CULLED
        ExitKind.LOSS -> LifeStatus.LOST
    }
}