package com.ovigest.core.database.mapper

import com.ovigest.core.database.entity.AnimalExitEntity
import com.ovigest.core.domain.model.AnimalExit

/** LOT SORTIES Cheptel — projections domaine ⇄ entité (pattern Mappers.kt, tampon sync). */
fun AnimalExitEntity.toDomain() = AnimalExit(id, animalId, kind, exitDate, cause, notes, createdAt, updatedAt, deletedAt)

fun AnimalExit.toEntity(s: SyncStamp) = AnimalExitEntity(
    id, animalId, kind, exitDate, cause, notes, createdAt, updatedAt, deletedAt,
    s.deletedBy(deletedAt), s.version, s.deviceId,
)