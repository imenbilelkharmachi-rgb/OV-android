package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/**
 * LOT G4 — table `body_condition_scores` : notes d'état corporel (NEC 0–5) par animal.
 * Contrat SyncStamped complet (tombstone + version par appareil + écrivain), aligné sur
 * AnimalExitEntity / WeighingEntity. FK RESTRICT vers animals et lots : jamais de DELETE physique.
 * `score` REAL NOT NULL (fini, borné côté repository) ; `scoreDate` TEXT ISO via convertisseurs
 * existants : AUCUN TypeConverter ni enum supplémentaire n'est requis.
 */
@Entity(
    tableName = "body_condition_scores",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = LotEntity::class, parentColumns = ["id"], childColumns = ["lotId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("animalId"), Index("lotId"), Index("scoreDate"), Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class BodyConditionScoreEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val lotId: String?,
    @Serializable(with = LocalDateIsoSerializer::class) val scoreDate: LocalDate,
    val score: Double,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped