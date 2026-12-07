package com.ovigest.core.sync.apply

import android.content.ContentValues
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.entity.SyncChangelogEntity
import com.ovigest.core.database.entity.SyncConflictEntity
import com.ovigest.core.database.entity.SyncPeerEntity
import com.ovigest.core.domain.model.ConflictStatus
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.sync.protocol.SyncChange
import com.ovigest.core.sync.protocol.SyncMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class ApplyCounts(val applied: Int, val skipped: Int, val conflicts: Int)


@Singleton
class SyncApplier @Inject constructor(
    private val database: OvigestDatabase,
    private val clock: AppClock,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    suspend fun applyPage(peer: SyncPeerEntity, page: SyncMessage.ChangePage, base: Baselines): ApplyCounts =
        database.withTransaction {
            val support = database.openHelper.writableDatabase
            // SY1 : cache des colonnes par table, le temps de la page (PRAGMA unique par table).
            val columnsCache = HashMap<String, Set<String>>()
            var applied = 0; var skipped = 0; var conflicts = 0
            page.changes.forEach { change ->
                val table = SyncEntityRegistry.tables[change.entityType]
                if (table == null) { skipped++; return@forEach }
                val deleted = change.operation == SyncOperation.DELETE.name
                val payload: JsonObject? = change.payload?.let {
                    json.parseToJsonElement(it) as JsonObject
                }
                if (!deleted && payload == null) { skipped++; return@forEach }
                val localJson: JsonObject? = support.query(
                    "SELECT * FROM `$table` WHERE id = ?", arrayOf(change.entityId),
                ).use { cursor -> if (cursor.moveToFirst()) PayloadCodec.rowToJson(cursor) else null }
                val remote = RemoteStamp(
                    updatedAtMillis = if (deleted) change.createdAtEpochMillis else PayloadCodec.remoteUpdatedAt(payload!!),
                    deviceId = change.deviceId,
                    version = change.version,
                    deleted = deleted,
                )
                val decision = ConflictPolicy.decide(localJson?.let(PayloadCodec::stampOf), remote, base)
                when (decision) {
                    Decision.Skip -> skipped++
                    Decision.Apply, Decision.ConflictApplyRemote -> {
                        val columns = columnsCache.getOrPut(table) { SyncEntityRegistry.columnsOf(support, table) }
                        write(support, table, change, payload, localJson != null, columns)
                        applied++
                    }
                    Decision.ConflictKeepLocal -> Unit
                }
                if (decision == Decision.ConflictApplyRemote || decision == Decision.ConflictKeepLocal) {
                    database.syncDao().insertConflict(
                        SyncConflictEntity(
                            id = newUuid(),
                            entityType = change.entityType,
                            entityId = change.entityId,
                            localPayload = localJson?.toString(),
                            remotePayload = change.payload,
                            remoteDeviceId = change.deviceId,
                            detectedAt = clock.now(),
                            status = ConflictStatus.OPEN,
                            resolutionPayload = null,
                            resolvedAt = null,
                        ),
                    )
                    conflicts++
                }
                // Miroir idempotent du changelog distant (audit + validation des curseurs).
                database.syncDao().insertChangeIgnore(
                    SyncChangelogEntity(
                        id = change.id, entityType = change.entityType, entityId = change.entityId,
                        operation = SyncOperation.valueOf(change.operation), payload = change.payload,
                        deviceId = change.deviceId, version = change.version,
                        createdAt = Instant.ofEpochMilli(change.createdAtEpochMillis),
                    ),
                )
            }
            val newCursor = page.changes.lastOrNull()?.version ?: peer.lastReceivedRemoteVersion
            database.syncDao().upsertPeer(peer.copy(lastReceivedRemoteVersion = newCursor))
            ApplyCounts(applied, skipped, conflicts)
        }

    private fun write(
        support: SupportSQLiteDatabase,
        table: String,
        change: SyncChange,
        payload: JsonObject?,
        exists: Boolean,
        allowedColumns: Set<String>,
    ) {
        // SY1 : identité cohérente — le payload doit porter la ligne annoncée.
        if (payload != null) {
            val payloadId = (payload["id"] as? JsonPrimitive)?.content
            if (payloadId != change.entityId) {
                throw AppException(appError("sync_protocol", "error_sync_protocol"))
            }
        }
        if (!exists) {
            // Payload absent sur un DELETE d'une ligne inexistante : rien à écrire.
            if (payload != null) {
                support.insert(
                    table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
                    PayloadCodec.toValues(payload, allowedColumns),
                )
            }
            return
        }
        if (change.operation == SyncOperation.DELETE.name) {
            // Tombstone : clés FIXES (internes), jamais issues du payload distant.
            val values = ContentValues().apply {
                put("deletedAt", change.createdAtEpochMillis)
                put("deletedByDeviceId", change.deviceId)
                put("updatedAt", change.createdAtEpochMillis)
                put("syncVersion", change.version)
                put("updatedByDeviceId", change.deviceId)
            }
            support.update(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(change.entityId))
        } else {
            support.update(
                table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
                PayloadCodec.toValues(payload!!, allowedColumns), "id = ?", arrayOf(change.entityId),
            )
        }
    }
}