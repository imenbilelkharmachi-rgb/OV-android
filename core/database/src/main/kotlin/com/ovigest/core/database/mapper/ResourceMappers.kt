package com.ovigest.core.database.mapper

import com.ovigest.core.database.entity.ResourceEntity
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind

/** Mappers Ressources — enum stocké en texte, lecture défensive (pattern Communication). */
fun ResourceEntity.toDomain() = Resource(
    id = id,
    kind = runCatching { ResourceKind.valueOf(kind) }.getOrDefault(ResourceKind.NOTE),
    title = title,
    url = url,
    latitude = latitude,
    longitude = longitude,
    note = note,
    ownerType = ownerType,
    ownerId = ownerId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun Resource.toEntity(s: SyncStamp) = ResourceEntity(
    id = id,
    kind = kind.name,
    title = title,
    url = url,
    latitude = latitude,
    longitude = longitude,
    note = note,
    ownerType = ownerType,
    ownerId = ownerId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    deletedByDeviceId = s.deletedBy(deletedAt),
    syncVersion = s.version,
    updatedByDeviceId = s.deviceId,
)