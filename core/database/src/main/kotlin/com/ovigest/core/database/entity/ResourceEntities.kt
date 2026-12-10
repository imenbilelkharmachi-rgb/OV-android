package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * LOT RESSOURCES — table `resources` : liens web/YouTube, lieux GPS, notes partagées.
 * `kind` est stocké en TEXTE (lecture défensive, pattern Communication) : aucun
 * TypeConverter supplémentaire n'est requis. Les fichiers binaires voyagent par la
 * table `attachments` existante (sauvegarde + sync déjà câblées sur cette table).
 * Chemins/URL : aucune donnée binaire ici, uniquement des références texte.
 */
@Entity(
    tableName = "resources",
    indices = [Index("ownerType", "ownerId"), Index("kind"), Index("syncVersion"), Index("deletedAt")],
)
@Serializable
data class ResourceEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val url: String?,
    val latitude: Double?,
    val longitude: Double?,
    val note: String?,
    val ownerType: String?,
    val ownerId: String?,
    @Serializable(with = InstantEpochSerializer::class) override val createdAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val updatedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) override val deletedAt: Instant?,
    override val deletedByDeviceId: String?,
    override val syncVersion: Long,
    override val updatedByDeviceId: String,
) : SyncStamped