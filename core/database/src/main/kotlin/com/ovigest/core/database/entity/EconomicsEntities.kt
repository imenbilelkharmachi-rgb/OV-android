package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import com.ovigest.core.domain.model.PartnerType
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

@Entity(
    tableName = "partners",
    indices = [Index("name"), Index("type"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class PartnerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: PartnerType,
    val phone: String?,
    val address: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(entity = PartnerEntity::class, parentColumns = ["id"], childColumns = ["partnerId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("partnerId"), Index("animalId"), Index("lotId"), Index("type"), Index("category"), Index("transactionDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: TransactionType,
    val category: TransactionCategory,
    @Serializable(with = LocalDateIsoSerializer::class) val transactionDate: LocalDate,
    val amount: Double,
    val currency: String,
    val label: String,
    val partnerId: String?,
    val animalId: String?,
    val lotId: String?,
    val paymentMethod: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped