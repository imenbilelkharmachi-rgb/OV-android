package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.MaintenanceStatus
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** LOT 1 — Équipement d'élevage. Soft delete + changelog via SyncWriter. */
@Entity(
    tableName = "equipment",
    foreignKeys = [
        ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("locationId"), Index("kind"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class EquipmentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: EquipmentKind,
    val locationId: String?,
    val serialNumber: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val purchaseDate: LocalDate?,
    val purchaseCost: Double?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

/**
 * LOT 1 — Tâche de maintenance. [transactionId] référence la dépense générée
 * à la complétion (créée AVANT la mise à jour de la tâche, même transaction Room).
 */
@Entity(
    tableName = "maintenance_tasks",
    foreignKeys = [
        ForeignKey(entity = EquipmentEntity::class, parentColumns = ["id"], childColumns = ["equipmentId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("equipmentId"), Index("locationId"), Index("transactionId"),
        Index("status"), Index("dueDate"), Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class MaintenanceTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val equipmentId: String?,
    val locationId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val dueDate: LocalDate,
    val status: MaintenanceStatus,
    @Serializable(with = LocalDateIsoSerializer::class) val completedDate: LocalDate?,
    val cost: Double?,
    val transactionId: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped