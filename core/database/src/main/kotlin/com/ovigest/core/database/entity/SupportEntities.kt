package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import com.ovigest.core.domain.model.*
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** Pièce jointe : chemin RELATIF au stockage privé, hash SHA-256 pour intégrité/sync. */
@Entity(
    tableName = "attachments",
    indices = [Index("ownerType", "ownerId"), Index("sha256"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val ownerType: String,
    val ownerId: String,
    val kind: AttachmentKind,
    val fileName: String,
    val relativePath: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val sha256: String,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "events",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("lotId"), Index("kind"), Index("eventDate"), Index("sourceType", "sourceId"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class EventEntity(
    @PrimaryKey val id: String,
    val kind: EventKind,
    @Serializable(with = InstantEpochSerializer::class) val eventDate: Instant,
    val title: String,
    val details: String?,
    val animalId: String?,
    val lotId: String?,
    val sourceType: String?,
    val sourceId: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "alerts",
    foreignKeys = [ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("animalId"), Index("domain"), Index("status"), Index("severity"), Index("dueDate"), Index("sourceType", "sourceId"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class AlertEntity(
    @PrimaryKey val id: String,
    val domain: AlertDomain,
    val severity: AlertSeverity,
    val status: AlertStatus,
    val title: String,
    val message: String?,
    val animalId: String?,
    val sourceType: String?,
    val sourceId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val dueDate: LocalDate?,
    @Serializable(with = InstantEpochSerializer::class) val resolvedAt: Instant?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped