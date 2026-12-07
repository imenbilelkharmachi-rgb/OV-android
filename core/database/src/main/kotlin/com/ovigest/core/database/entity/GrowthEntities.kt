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
    tableName = "weighings",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("lotId"), Index("weighingDate"), Index("stage"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class WeighingEntity(
    @PrimaryKey val id: String,
    val animalId: String?,
    val lotId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val weighingDate: LocalDate,
    val weightKg: Double,
    val kind: WeightKind,
    val stage: WeightStage,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "growth_targets",
    foreignKeys = [ForeignKey(entity = BreedEntity::class, parentColumns = ["id"], childColumns = ["breedId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("breedId"), Index("ageDays"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class GrowthTargetEntity(
    @PrimaryKey val id: String,
    val breedId: String?,
    val sex: Sex?,
    val ageDays: Int,
    val targetWeightKg: Double,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped