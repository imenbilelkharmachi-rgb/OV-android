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
    tableName = "breeds",
    indices = [Index("name"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class BreedEntity(
    @PrimaryKey val id: String,
    val name: String,
    val origin: String?,
    val species: Species,
    val gestationLengthDays: Int,
    val notes: String?,
    val isPreloaded: Boolean,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "animals",
    foreignKeys = [
        ForeignKey(entity = BreedEntity::class, parentColumns = ["id"], childColumns = ["breedId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["motherId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["fatherId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("internalCode"), Index("earTag"), Index("rfidCode"), Index("qrCode"),
        Index("breedId"), Index("lotId"), Index("locationId"), Index("motherId"), Index("fatherId"),
        Index("lifeStatus"), Index("category"), Index("birthDate"), Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class AnimalEntity(
    @PrimaryKey val id: String,
    val internalCode: String,
    val earTag: String?,
    val rfidCode: String?,
    val qrCode: String?,
    val species: Species,
    val breedId: String?,
    val sex: Sex,
    @Serializable(with = LocalDateIsoSerializer::class) val birthDate: LocalDate?,
    val birthWeightKg: Double?,
    val category: AnimalCategory,
    val physiologicalStatus: PhysiologicalStatus,
    val lifeStatus: LifeStatus,
    val motherId: String?,
    val fatherId: String?,
    val lotId: String?,
    val locationId: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "animal_names",
    foreignKeys = [ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("animalId"), Index("name"), Index("syncVersion")],
)
@Serializable
data class AnimalNameEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val language: String,
    val name: String,
    val isPrimary: Boolean,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "lots",
    foreignKeys = [ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("name"), Index("locationId"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class LotEntity(
    @PrimaryKey val id: String,
    val name: String,
    val purpose: LotPurpose,
    val locationId: String?,
    val capacity: Int?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "locations",
    foreignKeys = [ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["parentId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("parentId"), Index("kind"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class LocationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: LocationKind,
    val parentId: String?,
    val capacity: Int?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "animal_lot_history",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["fromLotId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["toLotId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("fromLotId"), Index("toLotId"), Index("movedAt"), Index("syncVersion")],
)
@Serializable
data class AnimalLotHistoryEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val fromLotId: String?,
    val toLotId: String?,
    @Serializable(with = InstantEpochSerializer::class) val movedAt: Instant,
    val reason: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped