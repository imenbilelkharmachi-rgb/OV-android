package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.WoolQuality
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/**
 * Tonte. LOT FINAL : [saleTransactionId] (FK RESTRICT vers transactions, pattern
 * maintenance_tasks) matérialise la vente. Colonne ADDITIVE nullable → migration v4.
 */
@Entity(
    tableName = "shearing_records",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["saleTransactionId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("animalId"), Index("shearingDate"), Index("saleTransactionId"),
        Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class ShearingRecordEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val shearingDate: LocalDate,
    val fleeceWeightKg: Double,
    val quality: WoolQuality,
    val stapleLengthCm: Double?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
    val saleTransactionId: String? = null,
) : SyncStamped

/** Traite. LOT FINAL : [session] ADDITIVE nullable (null = non précisée, historique intact). */
@Entity(
    tableName = "milk_records",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("recordDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class MilkRecordEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val recordDate: LocalDate,
    val quantityLiters: Double,
    val fatPct: Double?,
    val proteinPct: Double?,
    val lactationDay: Int?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
    val session: MilkSession? = null,
) : SyncStamped

/**
 * LOT FINAL — registre des livraisons de lait. Prix de base + bonuses TB/TP tracés,
 * montant recalculé, recette MILK_SALE optionnelle (FK RESTRICT : jamais de suppression
 * physique d'une recette référencée).
 */
@Entity(
    tableName = "milk_deliveries",
    foreignKeys = [
        ForeignKey(entity = PartnerEntity::class, parentColumns = ["id"], childColumns = ["partnerId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("deliveryDate"), Index("partnerId"), Index("transactionId"),
        Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class MilkDeliveryEntity(
    @PrimaryKey val id: String,
    @Serializable(with = LocalDateIsoSerializer::class) val deliveryDate: LocalDate,
    val partnerId: String?,
    val liters: Double,
    val fatPct: Double?,
    val proteinPct: Double?,
    val basePricePerLiter: Double,
    val fatBonusPerPoint: Double?,
    val proteinBonusPerPoint: Double?,
    val pricePerLiter: Double,
    val amount: Double,
    val currency: String,
    val transactionId: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped