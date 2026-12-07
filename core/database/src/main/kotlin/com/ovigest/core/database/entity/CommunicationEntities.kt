package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** LOT COMMUNICATION — tables locales à l'appareil (non enregistrées dans le registre de sync v1). */
@Entity(tableName = "comm_contacts")
data class ContactEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val phone: String?,
    val email: String?,
    val organization: String?,
    val notes: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

@Entity(
    tableName = "comm_exchanges",
    indices = [
        Index(value = ["contactId"], name = "index_comm_exchanges_contactId"),
        Index(value = ["date"], name = "index_comm_exchanges_date"),
    ],
)
data class ExchangeEntity(
    @PrimaryKey val id: String,
    val contactId: String?,
    val channel: String,
    val subject: String,
    val notes: String?,
    /** Identifiants d'animaux joints, séparés par des virgules (aucun TypeConverter requis). */
    val animalIds: String,
    val date: Long,
    val createdAt: Long,
    val deletedAt: Long?,
)

@Entity(
    tableName = "comm_media",
    indices = [
        Index(value = ["animalId"], name = "index_comm_media_animalId"),
        Index(value = ["contactId"], name = "index_comm_media_contactId"),
        Index(value = ["exchangeId"], name = "index_comm_media_exchangeId"),
    ],
)
data class CommMediaEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val mimeType: String,
    val kind: String,
    val sizeBytes: Long,
    val caption: String?,
    val animalId: String?,
    val contactId: String?,
    val exchangeId: String?,
    val createdAt: Long,
    val deletedAt: Long?,
)