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

@Entity(
    tableName = "feedstuffs",
    indices = [Index("name"), Index("category"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class FeedstuffEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: FeedCategory,
    val dryMatterPct: Double,
    val energyMeMjPerKgDm: Double,
    val crudeProteinPctDm: Double,
    val fiberNdfPctDm: Double?,
    val calciumPctDm: Double?,
    val phosphorusPctDm: Double?,
    val pricePerKgAsFed: Double?,
    val isPreloaded: Boolean,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "feed_stocks",
    foreignKeys = [
        ForeignKey(entity = FeedstuffEntity::class, parentColumns = ["id"], childColumns = ["feedstuffId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("feedstuffId"), Index("locationId"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class FeedStockEntity(
    @PrimaryKey val id: String,
    val feedstuffId: String,
    val locationId: String?,
    val quantityKg: Double,
    val minThresholdKg: Double?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "feed_stock_movements",
    foreignKeys = [ForeignKey(entity = FeedStockEntity::class, parentColumns = ["id"], childColumns = ["feedStockId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("feedStockId"), Index("movementDate"), Index("type"), Index("syncVersion")],
)
@Serializable
data class FeedStockMovementEntity(
    @PrimaryKey val id: String,
    val feedStockId: String,
    val type: StockMovementType,
    val quantityKg: Double,
    @Serializable(with = LocalDateIsoSerializer::class) val movementDate: LocalDate,
    val unitCost: Double?,
    val transactionId: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "rations",
    indices = [Index("name"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class RationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val targetCategory: AnimalCategory?,
    val targetPhysiologicalStatus: PhysiologicalStatus?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "ration_ingredients",
    foreignKeys = [
        ForeignKey(entity = RationEntity::class, parentColumns = ["id"], childColumns = ["rationId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = FeedstuffEntity::class, parentColumns = ["id"], childColumns = ["feedstuffId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("rationId"), Index("feedstuffId"), Index("syncVersion")],
)
@Serializable
data class RationIngredientEntity(
    @PrimaryKey val id: String,
    val rationId: String,
    val feedstuffId: String,
    val quantityKgPerDay: Double,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "feed_distributions",
    foreignKeys = [
        ForeignKey(entity = RationEntity::class, parentColumns = ["id"], childColumns = ["rationId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FeedStockEntity::class, parentColumns = ["id"], childColumns = ["feedStockId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("rationId"), Index("feedStockId"), Index("lotId"), Index("animalId"), Index("distributionDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class FeedDistributionEntity(
    @PrimaryKey val id: String,
    val rationId: String?,
    val feedStockId: String?,
    val lotId: String?,
    val animalId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val distributionDate: LocalDate,
    val quantityKg: Double,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped