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
    tableName = "mating_campaigns",
    foreignKeys = [ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("startDate"), Index("lotId"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class MatingCampaignEntity(
    @PrimaryKey val id: String,
    val name: String,
    @Serializable(with = LocalDateIsoSerializer::class) val startDate: LocalDate,
    @Serializable(with = LocalDateIsoSerializer::class) val endDate: LocalDate?,
    val method: MatingMethod,
    val lotId: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "matings",
    foreignKeys = [
        ForeignKey(entity = MatingCampaignEntity::class, parentColumns = ["id"], childColumns = ["campaignId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["eweId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["ramId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("eweId"), Index("ramId"), Index("campaignId"), Index("matingDate"), Index("expectedKindlingDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class MatingEntity(
    @PrimaryKey val id: String,
    val campaignId: String?,
    val eweId: String,
    val ramId: String?,
    val method: MatingMethod,
    @Serializable(with = LocalDateIsoSerializer::class) val matingDate: LocalDate,
    @Serializable(with = LocalDateIsoSerializer::class) val expectedKindlingDate: LocalDate?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "pregnancy_checks",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = MatingEntity::class, parentColumns = ["id"], childColumns = ["matingId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("matingId"), Index("checkDate"), Index("expectedKindlingDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class PregnancyCheckEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val matingId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val checkDate: LocalDate,
    val result: PregnancyResult,
    val method: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val expectedKindlingDate: LocalDate?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "kindlings",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["motherId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["fatherId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = MatingEntity::class, parentColumns = ["id"], childColumns = ["matingId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("motherId"), Index("fatherId"), Index("matingId"), Index("kindlingDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class KindlingEntity(
    @PrimaryKey val id: String,
    val motherId: String,
    val fatherId: String?,
    val matingId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val kindlingDate: LocalDate,
    val ease: KindlingEase,
    val birthType: BirthType,
    val bornAliveCount: Int,
    val stillbornCount: Int,
    val mummifiedCount: Int,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "lambs",
    foreignKeys = [
        ForeignKey(entity = KindlingEntity::class, parentColumns = ["id"], childColumns = ["kindlingId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["fosterMotherId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("kindlingId"), Index("animalId"), Index("fosterMotherId"), Index("weaningDate"), Index("deathDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class LambEntity(
    @PrimaryKey val id: String,
    val kindlingId: String,
    val animalId: String?,
    val sex: Sex,
    val outcome: LambOutcome,
    val birthWeightKg: Double?,
    val weightKind: WeightKind,
    val vitality: Vitality?,
    val colostrumReceived: Boolean?,
    val adoption: Boolean,
    val fosterMotherId: String?,
    val artificialRearing: Boolean,
    @Serializable(with = LocalDateIsoSerializer::class) val weaningDate: LocalDate?,
    val weaningWeightKg: Double?,
    @Serializable(with = LocalDateIsoSerializer::class) val deathDate: LocalDate?,
    val deathCause: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

/** Observations de chaleurs (LOT 1). Soft delete + changelog via SyncWriter. */
@Entity(
    tableName = "heat_observations",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["eweId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("eweId"), Index("observedDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class HeatObservationEntity(
    @PrimaryKey val id: String,
    val eweId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val observedDate: LocalDate,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped