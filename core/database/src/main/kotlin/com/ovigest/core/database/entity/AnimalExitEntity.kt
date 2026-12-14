package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.common.serialization.LocalDateIsoSerializer
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/**
 * LOT SORTIES Cheptel — registre des sorties NON COMMERCIALES (mortalité, réforme, perte).
 * Contrat SyncStamped complet (tombstone + version par appareil + écrivain), aligné sur
 * AnimalEntity / AnimalLotHistoryEntity. FK RESTRICT vers animals : jamais de DELETE physique.
 * Les ventes restent portées par transactions + animals (recordAnimalSale) : aucune duplication.
 */
@Entity(
    tableName = "animal_exits",
    foreignKeys = [
        ForeignKey(entity = AnimalEntity::class, parentColumns = ["id"], childColumns = ["animalId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [
        Index("animalId"), Index("exitDate"), Index("kind"), Index("syncVersion"), Index("deletedAt"),
    ],
)
@Serializable
data class AnimalExitEntity(
    @PrimaryKey val id: String,
    val animalId: String,
    val kind: ExitKind,
    @Serializable(with = LocalDateIsoSerializer::class) val exitDate: LocalDate,
    val cause: ExitCause?,
    val notes: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped