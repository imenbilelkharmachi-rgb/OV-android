package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.BodyConditionScoreDao
import com.ovigest.core.database.dao.EventDao
import com.ovigest.core.database.dao.FlockDao
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.EventKind
import com.ovigest.core.domain.model.FarmEvent
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.repository.BodyConditionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT G4 — passerelle d'écriture des notes d'état corporel (NEC).
 * Pattern GrowthRepositoryImpl.addWeighing / AnimalExitRepositoryImpl : une transaction
 * SyncWriter, un tampon par entité, changelog BODY_CONDITION_SCORE (CREATE/UPDATE/DELETE)
 * + EVENT (CREATE) à l'ajout. L'événement réutilise EventKind.OTHER + sourceType stable
 * (aucun enum existant modifié : contrat sync/Room intact).
 *
 * Gardes : note FINIE et bornée [0, 5] (REAL NOT NULL : +∞ ne doit jamais être stocké),
 * animal vivant non supprimé, date non future. Édition : createdAt préservé, ligne
 * supprimée logiquement non ressuscitable (not_found).
 *
 * NOTE : `Tx` est une inner class de SyncWriter (SyncWriter.Tx). La validation est donc
 * un helper privé prenant `now` en paramètre (fourni par le récepteur Tx dans la transaction),
 * sans extension sur le type interne — robuste et aligné sur les usages inline du dépôt.
 */
@Singleton
class BodyConditionRepositoryImpl @Inject constructor(
    private val dao: BodyConditionScoreDao,
    private val flockDao: FlockDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : BodyConditionRepository {

    override fun observeScores(animalId: String): Flow<List<BodyConditionScore>> =
        dao.observeForAnimal(animalId).map { list -> list.map { it.toDomain() } }

    override fun observeAllScores(): Flow<List<BodyConditionScore>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun addScore(score: BodyConditionScore): AppResult<BodyConditionScore> = appResultOf {
        writer.transaction {
            validate(score, now)
            val animal = flockDao.getAnimal(score.animalId)
                ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null || animal.lifeStatus != LifeStatus.ALIVE) {
                throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
            }
            val model = score.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insert(entity)
            logEntity(EntityTypes.BODY_CONDITION_SCORE, entity.id, SyncOperation.CREATE, entity, stamp.version)

            val event = FarmEvent(
                id = newUuid(),
                kind = EventKind.OTHER,
                eventDate = now,
                title = "Note d'état corporel",
                details = "${model.score} / 5",
                animalId = model.animalId,
                lotId = model.lotId,
                sourceType = EntityTypes.BODY_CONDITION_SCORE,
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

    override suspend fun saveScore(score: BodyConditionScore): AppResult<BodyConditionScore> = appResultOf {
        writer.transaction {
            validate(score, now)
            val animal = flockDao.getAnimal(score.animalId)
                ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null || animal.lifeStatus != LifeStatus.ALIVE) {
                throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
            }
            val existing = dao.getById(score.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = score.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insert(entity) else dao.update(entity)
            logEntity(
                EntityTypes.BODY_CONDITION_SCORE, entity.id,
                if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE,
                entity, stamp.version,
            )
            model
        }
    }

    override suspend fun deleteScore(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getById(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDelete(id, now, deviceId, stamp.version)
            log(EntityTypes.BODY_CONDITION_SCORE, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /**
     * Note finie, bornée [0, 5], date non future. [now] = horodatage de la transaction
     * (SyncWriter.Tx.now) : le jour est dérivé de l'horloge applicative, jamais de l'horloge murale.
     */
    private fun validate(score: BodyConditionScore, now: Instant) {
        if (!score.score.isFinite() || score.score < 0.0 || score.score > 5.0) {
            throw AppException(appError("bcs_range", "error_bcs_range"))
        }
        val today = LocalDate.ofInstant(now, ZoneId.systemDefault())
        if (score.scoreDate.isAfter(today)) {
            throw AppException(appError("date_future", "error_date_future"))
        }
    }
}