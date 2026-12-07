package com.ovigest.core.database.mapper

import com.ovigest.core.database.entity.CommMediaEntity
import com.ovigest.core.database.entity.ContactEntity
import com.ovigest.core.database.entity.ExchangeEntity
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import java.time.Instant

/** Mappers Communication — enums stockés en texte, lecture défensive (valeur inconnue → catégorie neutre). */

internal fun ContactEntity.toDomain() = Contact(
    id = id, name = name,
    category = runCatching { ContactCategory.valueOf(category) }.getOrDefault(ContactCategory.OTHER),
    phone = phone, email = email, organization = organization, notes = notes,
    createdAt = Instant.ofEpochMilli(createdAt), updatedAt = Instant.ofEpochMilli(updatedAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun Contact.toEntity() = ContactEntity(
    id = id, name = name, category = category.name,
    phone = phone, email = email, organization = organization, notes = notes,
    createdAt = createdAt.toEpochMilli(), updatedAt = updatedAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
)

internal fun ExchangeEntity.toDomain() = Exchange(
    id = id, contactId = contactId,
    channel = runCatching { ExchangeChannel.valueOf(channel) }.getOrDefault(ExchangeChannel.NOTE),
    subject = subject, notes = notes,
    animalIds = animalIds.split(',').filter { it.isNotBlank() },
    date = Instant.ofEpochMilli(date), createdAt = Instant.ofEpochMilli(createdAt),
    deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun Exchange.toEntity() = ExchangeEntity(
    id = id, contactId = contactId, channel = channel.name, subject = subject, notes = notes,
    animalIds = animalIds.joinToString(","),
    date = date.toEpochMilli(), createdAt = createdAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
)

internal fun CommMediaEntity.toDomain() = CommMedia(
    id = id, fileName = fileName, mimeType = mimeType,
    kind = runCatching { CommMediaKind.valueOf(kind) }.getOrDefault(CommMediaKind.DOCUMENT),
    sizeBytes = sizeBytes, caption = caption,
    animalId = animalId, contactId = contactId, exchangeId = exchangeId,
    createdAt = Instant.ofEpochMilli(createdAt), deletedAt = deletedAt?.let(Instant::ofEpochMilli),
)

internal fun CommMedia.toEntity() = CommMediaEntity(
    id = id, fileName = fileName, mimeType = mimeType, kind = kind.name,
    sizeBytes = sizeBytes, caption = caption,
    animalId = animalId, contactId = contactId, exchangeId = exchangeId,
    createdAt = createdAt.toEpochMilli(), deletedAt = deletedAt?.toEpochMilli(),
)