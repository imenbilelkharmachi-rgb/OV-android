package com.ovigest.core.sync

import android.content.ContentValues
import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.entity.SyncSessionEntity
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.ConflictStatus
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.sync.apply.PayloadCodec
import com.ovigest.core.sync.apply.SyncEntityRegistry
import com.ovigest.core.sync.nearby.NearbyController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredDevice(val endpointId: String, val name: String)
data class ApprovalRequest(val endpointId: String, val name: String, val digits: String)
data class SyncPeerInfo(
    val id: String, val name: String, val trusted: Boolean,
    val lastSyncAt: Instant?, val sentCursor: Long, val receivedCursor: Long,
)
data class SyncConflictInfo(
    val id: String, val entityType: String, val entityId: String,
    val remoteDeviceId: String, val detectedAt: Instant,
    val localUpdatedAtMillis: Long?, val remoteUpdatedAtMillis: Long?,
)

data class SyncStatus(
    val mode: Mode = Mode.IDLE,
    val busy: Boolean = false,
    val phase: SyncPhase? = null,
    val discovered: List<DiscoveredDevice> = emptyList(),
    val approval: ApprovalRequest? = null,
    val lastReport: SyncReport? = null,
    val errorKey: String? = null,
) { enum class Mode { IDLE, ADVERTISING, DISCOVERING, SYNCING } }

@Singleton
class SyncManager @Inject constructor(
    private val controller: NearbyController,
    private val engine: SyncEngine,
    private val database: OvigestDatabase,
    private val writer: SyncWriter,
    private val clock: AppClock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status
    private var sessionJob: Job? = null
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    val peers: Flow<List<SyncPeerInfo>> = database.syncDao().observePeers().map { list ->
        list.map { SyncPeerInfo(it.id, it.displayName, it.trusted, it.lastSyncAt, it.lastSentLocalVersion, it.lastReceivedRemoteVersion) }
    }

    val conflicts: Flow<List<SyncConflictInfo>> = database.syncDao().observeOpenConflicts().map { list ->
        list.map { c ->
            fun stamp(payload: String?): Long? = payload?.let {
                runCatching { (json.parseToJsonElement(it) as JsonObject)["updatedAt"]?.let { p -> (p as JsonPrimitive).content.toLong() } }.getOrNull()
            }
            SyncConflictInfo(c.id, c.entityType, c.entityId, c.remoteDeviceId, c.detectedAt, stamp(c.localPayload), stamp(c.remotePayload))
        }
    }

    val sessions: Flow<List<SyncSessionEntity>> = database.syncDao().observeSessions()

    init {
        scope.launch {
            controller.events.collect { event ->
                when (event) {
                    is NearbyController.Event.Discovered -> _status.update {
                        it.copy(discovered = (it.discovered.filterNot { d -> d.endpointId == event.endpointId } + DiscoveredDevice(event.endpointId, event.name)))
                    }
                    is NearbyController.Event.Lost -> _status.update {
                        it.copy(discovered = it.discovered.filterNot { d -> d.endpointId == event.endpointId })
                    }
                    is NearbyController.Event.Approval -> _status.update {
                        it.copy(approval = ApprovalRequest(event.endpointId, event.name, event.digits))
                    }
                    is NearbyController.Event.Established -> {
                        if (_status.value.busy) {
                            event.transport.close()
                        } else {
                            controller.stop()
                            _status.update { it.copy(mode = SyncStatus.Mode.SYNCING, busy = true, approval = null, discovered = emptyList(), errorKey = null, phase = SyncPhase.Handshake) }
                            sessionJob = scope.launch {
                                val result = engine.run(event.transport, event.initiator, event.userApproved) { phase ->
                                    _status.update { it.copy(phase = phase) }
                                }
                                when (result) {
                                    is AppResult.Success -> _status.update { it.copy(mode = SyncStatus.Mode.IDLE, busy = false, lastReport = result.data, phase = SyncPhase.Done) }
                                    is AppResult.Failure -> _status.update { it.copy(mode = SyncStatus.Mode.IDLE, busy = false, errorKey = result.error.messageKey, phase = null) }
                                }
                            }
                        }
                    }
                    is NearbyController.Event.Disconnected -> Unit // le moteur échoue proprement via le transport
                    is NearbyController.Event.Failed -> _status.update {
                        if (it.busy) it else it.copy(errorKey = event.errorKey, mode = SyncStatus.Mode.IDLE)
                    }
                    NearbyController.Event.Stopped -> _status.update {
                        if (it.busy) it else it.copy(mode = SyncStatus.Mode.IDLE, discovered = emptyList(), approval = null)
                    }
                }
            }
        }
    }

    fun advertise(localName: String) {
        scope.launch {
            when (val r = controller.advertise(localName)) {
                is AppResult.Success -> _status.update { it.copy(mode = SyncStatus.Mode.ADVERTISING, errorKey = null) }
                is AppResult.Failure -> _status.update { it.copy(errorKey = r.error.messageKey) }
            }
        }
    }

    fun discover(localName: String) {
        scope.launch {
            when (val r = controller.discover(localName)) {
                is AppResult.Success -> _status.update { it.copy(mode = SyncStatus.Mode.DISCOVERING, errorKey = null, discovered = emptyList()) }
                is AppResult.Failure -> _status.update { it.copy(errorKey = r.error.messageKey) }
            }
        }
    }

    fun connect(endpointId: String) = controller.connect(endpointId)
    fun approve(endpointId: String) { controller.approve(endpointId); _status.update { it.copy(approval = null) } }
    fun reject(endpointId: String) { controller.reject(endpointId); _status.update { it.copy(approval = null) } }
    fun clearError() = _status.update { it.copy(errorKey = null) }

    fun stopAll() {
        controller.stop()
        sessionJob?.cancel()
        _status.update { SyncStatus() }
    }

    suspend fun resolveConflict(conflictId: String, useRemote: Boolean): AppResult<Unit> = appResultOf {
        writer.transaction {
            val conflict = database.syncDao().getConflict(conflictId)
                ?: throw AppException(appError("not_found", "error_not_found"))
            if (conflict.status != ConflictStatus.OPEN) throw AppException(appError("sync_conflict_state", "error_sync_conflict_state"))
            val table = SyncEntityRegistry.tables[conflict.entityType]
                ?: throw AppException(appError("not_found", "error_not_found"))
            val payload = if (useRemote) conflict.remotePayload else conflict.localPayload
            val stamp = stamp()
            val support = database.openHelper.writableDatabase
            if (payload == null) {
                // Seul le côté distant peut être null (un conflit exige une ligne locale).
                if (!useRemote) throw AppException(appError("sync_conflict_state", "error_sync_conflict_state"))
                val values = ContentValues().apply {
                    put("deletedAt", now.toEpochMilli())
                    put("deletedByDeviceId", stamp.deviceId)
                    put("updatedAt", now.toEpochMilli())
                    put("syncVersion", stamp.version)
                    put("updatedByDeviceId", stamp.deviceId)
                }
                val rows = support.update(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(conflict.entityId))
                if (rows == 0) throw AppException(appError("not_found", "error_not_found"))
                log(conflict.entityType, conflict.entityId, SyncOperation.DELETE, null, stamp.version)
                val tombstoneJson = support.query("SELECT * FROM `$table` WHERE id = ?", arrayOf(conflict.entityId)).use { cursor ->
                    if (cursor.moveToFirst()) PayloadCodec.rowToJson(cursor).toString() else null
                }
                database.syncDao().updateConflict(
                    conflict.copy(
                        status = ConflictStatus.RESOLVED_REMOTE,
                        resolutionPayload = tombstoneJson,
                        resolvedAt = now,
                    ),
                )
            } else {
                val original = json.parseToJsonElement(payload) as JsonObject
                val restamped = JsonObject(original.toMutableMap().apply {
                    put("syncVersion", JsonPrimitive(stamp.version))
                    put("updatedByDeviceId", JsonPrimitive(stamp.deviceId))
                    put("updatedAt", JsonPrimitive(now.toEpochMilli()))
                })

                val values: ContentValues = PayloadCodec.toValues(
                    restamped,
                    SyncEntityRegistry.columnsOf(support, table),
                )
                val rows = support.update(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(conflict.entityId))
                if (rows == 0) throw AppException(appError("not_found", "error_not_found"))
                log(conflict.entityType, conflict.entityId, SyncOperation.UPDATE, restamped.toString(), stamp.version)
                database.syncDao().updateConflict(
                    conflict.copy(
                        status = if (useRemote) ConflictStatus.RESOLVED_REMOTE else ConflictStatus.RESOLVED_LOCAL,
                        resolutionPayload = restamped.toString(),
                        resolvedAt = now,
                    ),
                )
            }
        }
    }
}