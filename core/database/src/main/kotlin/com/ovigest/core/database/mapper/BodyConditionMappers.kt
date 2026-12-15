package com.ovigest.core.database.mapper

import com.ovigest.core.database.entity.BodyConditionScoreEntity
import com.ovigest.core.domain.model.BodyConditionScore

/** LOT G4 — projections domaine ⇄ entité (pattern AnimalExitMappers, tampon sync). */
fun BodyConditionScoreEntity.toDomain() =
    BodyConditionScore(id, animalId, lotId, scoreDate, score, notes, createdAt, updatedAt, deletedAt)

fun BodyConditionScore.toEntity(s: SyncStamp) = BodyConditionScoreEntity(
    id, animalId, lotId, scoreDate, score, notes, createdAt, updatedAt, deletedAt,
    s.deletedBy(deletedAt), s.version, s.deviceId,
)