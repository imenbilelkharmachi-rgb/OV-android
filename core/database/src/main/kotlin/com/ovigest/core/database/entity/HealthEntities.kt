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
    tableName = "health_records",
    foreignKeys = [ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("animalId"), Index("recordDate"), Index("type"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class HealthRecordEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val recordDate: LocalDate,
    val type: HealthRecordType,
    val symptoms: List<String>,
    val diagnosis: String?,
    val veterinarian: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "medications",
    indices = [Index("name"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class MedicationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val activeIngredient: String?,
    val defaultWithdrawalMeatDays: Int?,
    val defaultWithdrawalMilkDays: Int?,
    val unit: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "treatments",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = HealthRecordEntity::class, parentColumns = ["id"], childColumns = ["healthRecordId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = MedicationEntity::class, parentColumns = ["id"], childColumns = ["medicationId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("healthRecordId"), Index("medicationId"), Index("startDate"), Index("withdrawalMeatUntil"), Index("withdrawalMilkUntil"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class TreatmentEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val healthRecordId: String?,
    val medicationId: String?,
    val medicationName: String,
    val doseAmount: Double?,
    val doseUnit: String?,
    val route: AdministrationRoute?,
    @Serializable(with = LocalDateIsoSerializer::class) val startDate: LocalDate,
    val durationDays: Int?,
    val withdrawalMeatDays: Int?,
    val withdrawalMilkDays: Int?,
    @Serializable(with = LocalDateIsoSerializer::class) val withdrawalMeatUntil: LocalDate?,
    @Serializable(with = LocalDateIsoSerializer::class) val withdrawalMilkUntil: LocalDate?,
    val prescribedBy: String?,
    val protocolRef: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "vaccines",
    indices = [Index("name"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class VaccineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val disease: String,
    val revaccinationDays: Int?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "vaccinations",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = VaccineEntity::class, parentColumns = ["id"], childColumns = ["vaccineId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("vaccineId"), Index("vaccinationDate"), Index("nextDueDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class VaccinationEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val vaccineId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val vaccinationDate: LocalDate,
    val batchNumber: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val nextDueDate: LocalDate?,
    val administeredBy: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "coprology_tests",
    foreignKeys = [ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("animalId"), Index("testDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class CoprologyTestEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    @Serializable(with = LocalDateIsoSerializer::class) val testDate: LocalDate,
    val epg: Int?,
    val method: String?,
    val famachaScore: Int?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped

@Entity(
    tableName = "quarantines",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LocationEntity::class, parentColumns = ["id"], childColumns = ["locationId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("animalId"), Index("locationId"), Index("status"), Index("startDate"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class QuarantineEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val locationId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val startDate: LocalDate,
    @Serializable(with = LocalDateIsoSerializer::class) val plannedEndDate: LocalDate?,
    @Serializable(with = LocalDateIsoSerializer::class) val actualEndDate: LocalDate?,
    val status: QuarantineStatus,
    val reason: String?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped