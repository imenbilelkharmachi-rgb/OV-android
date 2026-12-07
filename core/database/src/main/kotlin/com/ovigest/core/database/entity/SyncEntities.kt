package com.ovigest.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ovigest.core.common.serialization.InstantEpochSerializer
import com.ovigest.core.domain.model.ConflictStatus
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.model.SyncSessionStatus
import kotlinx.serialization.Serializable
import java.time.Instant

/** Appareil pair apparié : clé publique échangée, curseurs de versions pour sync différentielle. */
@Entity(tableName = "sync_peers", indices = [Index("trusted"), Index("lastSyncAt")])
@Serializable
data class SyncPeerEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val publicKey: String?,
    @Serializable(with = InstantEpochSerializer::class) val pairedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) val lastSyncAt: Instant?,
    val trusted: Boolean,
    val lastSentLocalVersion: Long,
    val lastReceivedRemoteVersion: Long,
)

/**
 * Changelog local persistant : une ligne par écriture métier, dans la MÊME transaction.
 * [payload] = snapshot JSON de l'entité (@Serializable) ; [version] monotone par appareil.
 */
@Entity(
    tableName = "sync_changelog",
    indices = [Index("entityType", "entityId"), Index("deviceId", "version"), Index("version"), Index("createdAt")],
)
@Serializable
data class SyncChangelogEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val operation: SyncOperation,
    val payload: String?,
    val deviceId: String,
    val version: Long,
    @Serializable(with = InstantEpochSerializer::class) val createdAt: Instant,
)

/** Session de sync : état persistant pour reprise après interruption (les deux appareils non simultanés). */
@Entity(tableName = "sync_sessions", indices = [Index("peerId"), Index("status"), Index("startedAt")])
@Serializable
data class SyncSessionEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val status: SyncSessionStatus,
    @Serializable(with = InstantEpochSerializer::class) val startedAt: Instant,
    @Serializable(with = InstantEpochSerializer::class) val endedAt: Instant?,
    val bytesSent: Long,
    val bytesReceived: Long,
    val changesSent: Int,
    val changesReceived: Int,
    val resumeToken: String?,
    val lastError: String?,
)

/** Conflit non fusionnable : payloads local ET distant conservés, jamais de perte silencieuse. */
@Entity(
    tableName = "sync_conflicts",
    indices = [Index("entityType", "entityId"), Index("status"), Index("detectedAt")],
)
@Serializable
data class SyncConflictEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val localPayload: String?,
    val remotePayload: String?,
    val remoteDeviceId: String,
    @Serializable(with = InstantEpochSerializer::class) val detectedAt: Instant,
    val status: ConflictStatus,
    val resolutionPayload: String?,
    @Serializable(with = InstantEpochSerializer::class) val resolvedAt: Instant?,
)

/** Historique des sauvegardes locales chiffrées (LOT 9). */
@Entity(tableName = "backup_history", indices = [Index("createdAt")])
@Serializable
data class BackupHistoryEntity(
    @PrimaryKey val id: String,
    @Serializable(with = InstantEpochSerializer::class) val createdAt: Instant,
    val filePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val schemaVersion: Int,
    val appVersion: String,
    val kind: String,
    val success: Boolean,
    val error: String?,
)