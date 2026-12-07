package com.ovigest.core.sync

import android.content.Context
import android.os.Build
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.entity.SyncChangelogEntity
import com.ovigest.core.database.entity.SyncPeerEntity
import com.ovigest.core.database.entity.SyncSessionEntity
import com.ovigest.core.domain.model.SyncSessionStatus
import com.ovigest.core.security.AuditOperations
import com.ovigest.core.security.AuditOutcome
import com.ovigest.core.security.SecurityAuditLog
import com.ovigest.core.sync.apply.ApplyCounts
import com.ovigest.core.sync.apply.Baselines
import com.ovigest.core.sync.apply.SyncApplier
import com.ovigest.core.sync.files.SyncFileTransfer
import com.ovigest.core.sync.protocol.ChangePager
import com.ovigest.core.sync.protocol.SyncChange
import com.ovigest.core.sync.protocol.SyncCodec
import com.ovigest.core.sync.protocol.SyncMessage
import com.ovigest.core.sync.protocol.SyncProtocol
import com.ovigest.core.sync.transport.SyncTransport
import com.ovigest.core.sync.transport.TransportFrame
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncPhase {
    data object Handshake : SyncPhase
    data class ReceivingChanges(val applied: Int) : SyncPhase
    data class ReceivingFiles(val done: Int, val total: Int) : SyncPhase
    data class SendingChanges(val sentUpTo: Long) : SyncPhase
    data class SendingFiles(val done: Int) : SyncPhase
    data object Done : SyncPhase
}

data class DirectionReport(val applied: Int = 0, val skipped: Int = 0, val conflicts: Int = 0, val files: Int = 0, val bytes: Long = 0) {
    operator fun plus(o: DirectionReport) = DirectionReport(applied + o.applied, skipped + o.skipped, conflicts + o.conflicts, files + o.files, bytes + o.bytes)
    operator fun plus(c: ApplyCounts) = copy(applied = applied + c.applied, skipped = skipped + c.skipped, conflicts = conflicts + c.conflicts)
}

data class SyncReport(val received: DirectionReport, val sent: DirectionReport)

@Singleton
class SyncEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: OvigestDatabase,
    private val files: SyncFileTransfer,
    private val applier: SyncApplier,
    private val deviceIdProvider: DeviceIdProvider,
    private val clock: AppClock,
    private val audit: SecurityAuditLog,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun run(
        transport: SyncTransport,
        initiator: Boolean,
        userApproved: Boolean,
        onProgress: (SyncPhase) -> Unit,
    ): AppResult<SyncReport> = appResultOf {
        withContext(io) {
            coroutineScope {
                val rx = Receiver(transport, this)
                val sessionId = newUuid()
                var peerId: String? = null
                var received = DirectionReport()
                var sent = DirectionReport()
                try {
                    onProgress(SyncPhase.Handshake)
                    val peer = handshake(rx, transport, initiator, userApproved)
                    peerId = peer.id
                    startSession(sessionId, peer.id)
                    if (initiator) {
                        received = pull(rx, transport, peer, onProgress)
                        rx.send(transport, SyncMessage.DirectionDone(received.applied, received.files))
                        rx.expect<SyncMessage.DoneAck>()
                        sent = serve(rx, transport, peer, onProgress)
                    } else {
                        sent = serve(rx, transport, peer, onProgress)
                        received = pull(rx, transport, peer, onProgress)
                        rx.send(transport, SyncMessage.DirectionDone(received.applied, received.files))
                        rx.expect<SyncMessage.DoneAck>()
                    }
                    finishSession(sessionId, peer.id, SyncSessionStatus.COMPLETED, received, sent, null)
                    audit.record(AuditOperations.SYNC_APPLY, AuditOutcome.SUCCESS, null)
                    onProgress(SyncPhase.Done)
                    SyncReport(received, sent)
                } catch (t: Throwable) {
                    peerId?.let { finishSession(sessionId, it, SyncSessionStatus.INTERRUPTED, received, sent, (t as? AppException)?.error?.code ?: "unexpected") }
                    audit.record(AuditOperations.SYNC_APPLY, AuditOutcome.FAILURE, (t as? AppException)?.error?.code)
                    throw t
                } finally {
                    rx.cancel()
                    transport.close()
                }
            }
        }
    }

    private suspend fun currentPeer(id: String, fallback: SyncPeerEntity): SyncPeerEntity =
        database.syncDao().getPeer(id) ?: fallback

    // ==================== Handshake & confiance ====================
    private suspend fun handshake(rx: Receiver, transport: SyncTransport, initiator: Boolean, userApproved: Boolean): SyncPeerEntity {
        val myId = deviceIdProvider.deviceId()
        val hello = SyncMessage.Hello(
            deviceId = myId, deviceName = Build.MODEL ?: "Android",
            appVersion = appVersion(), schemaVersion = OvigestDatabase.SCHEMA_VERSION,
            maxLocalVersion = database.syncDao().maxLocalVersion(myId) ?: 0L,
        )
        val remote: SyncMessage.Hello
        if (initiator) {
            rx.send(transport, hello)
            val ack = rx.expect<SyncMessage.HelloAck>()
            if (!ack.accepted) throw AppException(appError(ack.reason ?: "sync_untrusted", "error_${ack.reason ?: "sync_untrusted"}"))
            remote = rx.expect()
            validate(remote)
            val peer = ensurePeer(remote, userApproved)
            rx.send(transport, SyncMessage.HelloAck(true))
            return peer
        } else {
            remote = rx.expect()
            validate(remote)
            val peer = runCatching { ensurePeer(remote, userApproved) }.getOrElse {
                rx.send(transport, SyncMessage.HelloAck(false, "sync_untrusted"))
                throw it
            }
            rx.send(transport, SyncMessage.HelloAck(true))
            rx.send(transport, hello)
            val ack = rx.expect<SyncMessage.HelloAck>()
            if (!ack.accepted) throw AppException(appError("sync_untrusted", "error_sync_untrusted"))
            return peer
        }
    }

    private fun validate(remote: SyncMessage.Hello) {
        if (remote.protocolVersion != SyncProtocol.VERSION) throw AppException(appError("sync_protocol", "error_sync_protocol"))
        if (remote.schemaVersion != OvigestDatabase.SCHEMA_VERSION) throw AppException(appError("sync_schema", "error_sync_schema"))
    }

    private suspend fun ensurePeer(remote: SyncMessage.Hello, userApproved: Boolean): SyncPeerEntity {
        val existing = database.syncDao().getPeer(remote.deviceId)
        val trusted = existing?.trusted == true || userApproved
        if (!trusted) throw AppException(appError("sync_untrusted", "error_sync_untrusted"))
        val peer = existing?.copy(displayName = remote.deviceName, trusted = true)
            ?: SyncPeerEntity(
                id = remote.deviceId, displayName = remote.deviceName, publicKey = null,
                pairedAt = clock.now(), lastSyncAt = null, trusted = true,
                lastSentLocalVersion = 0L, lastReceivedRemoteVersion = 0L,
            )
        database.syncDao().upsertPeer(peer)
        if (existing == null) audit.record(AuditOperations.SYNC_PAIR, AuditOutcome.SUCCESS, null)
        return peer
    }

    // ==================== Tirage (je reçois) ====================
    private suspend fun pull(rx: Receiver, transport: SyncTransport, peerIn: SyncPeerEntity, onProgress: (SyncPhase) -> Unit): DirectionReport {
        var peer = peerIn
        var report = DirectionReport()
        var base = Baselines(peer.lastSentLocalVersion, peer.lastReceivedRemoteVersion, deviceIdProvider.deviceId())
        rx.send(transport, SyncMessage.PullRequest(peer.lastReceivedRemoteVersion))
        while (true) {
            when (val msg = rx.expect<SyncMessage>()) {
                is SyncMessage.PullReset -> {
                    // CORRECTIF : relit le pair courant (préserve lastSentLocalVersion posé par serve()).
                    peer = currentPeer(peer.id, peer).copy(lastReceivedRemoteVersion = 0L)
                    database.syncDao().upsertPeer(peer)
                    base = base.copy(lastReceivedRemoteVersion = 0L)
                    rx.send(transport, SyncMessage.PullRequest(0L))
                    continue
                }
                is SyncMessage.PageStream -> {
                    val bytes = readStream(rx, msg.sizeBytes)
                    report = applyAndAck(rx, transport, peer, base, SyncCodec.decodePage(bytes), report, onProgress)
                    peer = database.syncDao().getPeer(peer.id)!!
                    if (SyncCodec.decodePage(bytes).hasMore) continue else break
                }
                is SyncMessage.ChangePage -> {
                    report = applyAndAck(rx, transport, peer, base, msg, report, onProgress)
                    peer = database.syncDao().getPeer(peer.id)!!
                    if (msg.hasMore) continue else break
                }
                else -> throw AppException(appError("sync_protocol", "error_sync_protocol"))
            }
        }
        // Fichiers : une passe complète par session ; les échecs seront retentés à la prochaine.
        val missing = files.missing()
        var done = 0
        missing.chunked(SyncProtocol.FILE_BATCH).forEach { batch ->
            rx.send(transport, SyncMessage.FilesRequest(batch))
            batch.forEach { pullItem ->
                when (val msg = rx.expect<SyncMessage>()) {
                    is SyncMessage.FileBegin -> {
                        val ok = runCatching { files.receive(msg, rx.expectStream()) }.getOrElse { throw it }
                        rx.send(transport, SyncMessage.FileAck(msg.attachmentId, ok))
                        if (ok) { report = report.copy(files = report.files + 1, bytes = report.bytes + msg.sizeBytes - msg.offsetBytes); done++ }
                        onProgress(SyncPhase.ReceivingFiles(done, missing.size))
                    }
                    is SyncMessage.FileMissing -> Unit // ligne conservée, binaire indisponible : toléré, retenté
                    else -> throw AppException(appError("sync_protocol", "error_sync_protocol"))
                }
            }
        }
        database.syncDao().upsertPeer(currentPeer(peer.id, peer).copy(lastSyncAt = clock.now()))
        return report
    }

    private suspend fun applyAndAck(
        rx: Receiver, transport: SyncTransport, peer: SyncPeerEntity, base: Baselines,
        page: SyncMessage.ChangePage, report: DirectionReport, onProgress: (SyncPhase) -> Unit,
    ): DirectionReport {
        val counts = applier.applyPage(peer, page, base)
        val updated = report + counts
        onProgress(SyncPhase.ReceivingChanges(updated.applied))
        rx.send(transport, SyncMessage.PageAck(page.lastCursor))
        return updated
    }

    // ==================== Service (j'envoie) ====================
    private suspend fun serve(rx: Receiver, transport: SyncTransport, peerIn: SyncPeerEntity, onProgress: (SyncPhase) -> Unit): DirectionReport {
        var peer = peerIn
        var report = DirectionReport()
        val myId = deviceIdProvider.deviceId()
        var request = rx.expect<SyncMessage.PullRequest>()
        val myMax = database.syncDao().maxLocalVersion(myId) ?: 0L
        if (request.sinceVersion > myMax) {
            rx.send(transport, SyncMessage.PullReset)
            request = rx.expect()
        }
        var cursor = request.sinceVersion
        while (true) {
            val window = database.syncDao().changesSince(myId, cursor, SyncProtocol.PAGE_WINDOW)
            if (window.isEmpty()) {
                rx.send(transport, SyncMessage.ChangePage(emptyList(), cursor, hasMore = false))
                rx.expect<SyncMessage.PageAck>()
                break
            }
            val hasMore = window.size == SyncProtocol.PAGE_WINDOW
            ChangePager.pages(window.map(::toChange), hasMore).forEach { page ->
                val bytes = SyncCodec.encodePage(page)
                if (bytes.size > SyncProtocol.CONTROL_MAX_BYTES) {
                    rx.send(transport, SyncMessage.PageStream(bytes.size.toLong()))
                    transport.sendStream(ByteArrayInputStream(bytes))
                } else {
                    transport.sendControl(bytes)
                }
                val ack = rx.expect<SyncMessage.PageAck>()
                cursor = ack.appliedCursor
                // CORRECTIF : relit le pair courant (préserve lastReceivedRemoteVersion avancé par pull()).
                peer = currentPeer(peer.id, peer).copy(lastSentLocalVersion = cursor)
                database.syncDao().upsertPeer(peer)
                onProgress(SyncPhase.SendingChanges(cursor))
            }
            if (!hasMore) break
        }
        var filesDone = 0
        while (true) {
            when (val msg = rx.expect<SyncMessage>()) {
                is SyncMessage.FilesRequest -> {
                    msg.files.forEach { pullItem ->
                        val att = database.attachmentDao().getById(pullItem.attachmentId)
                        val stream = att?.let { files.openForSend(it.relativePath, pullItem.offsetBytes) }
                        if (att == null || stream == null) {
                            rx.send(transport, SyncMessage.FileMissing(pullItem.attachmentId))
                        } else {
                            rx.send(transport, SyncMessage.FileBegin(att.id, att.relativePath, att.sizeBytes, att.sha256, pullItem.offsetBytes))
                            stream.use { transport.sendStream(it) }
                            val ack = rx.expect<SyncMessage.FileAck>()
                            if (ack.ok) { report = report.copy(files = report.files + 1, bytes = report.bytes + att.sizeBytes - pullItem.offsetBytes); filesDone++ }
                            onProgress(SyncPhase.SendingFiles(filesDone))
                        }
                    }
                }
                is SyncMessage.DirectionDone -> {
                    rx.send(transport, SyncMessage.DoneAck)
                    database.syncDao().upsertPeer(currentPeer(peer.id, peer).copy(lastSyncAt = clock.now()))
                    return report.copy(applied = msg.changesApplied)
                }
                else -> throw AppException(appError("sync_protocol", "error_sync_protocol"))
            }
        }
    }

    private fun toChange(entity: SyncChangelogEntity) = SyncChange(
        id = entity.id, entityType = entity.entityType, entityId = entity.entityId,
        operation = entity.operation.name, payload = entity.payload,
        deviceId = entity.deviceId, version = entity.version,
        createdAtEpochMillis = entity.createdAt.toEpochMilli(),
    )

    // ==================== Sessions persistées ====================
    private suspend fun startSession(id: String, peerId: String) {
        database.syncDao().upsertSession(
            SyncSessionEntity(id, peerId, SyncSessionStatus.RUNNING, clock.now(), null, 0, 0, 0, 0, "handshake", null),
        )
    }

    private suspend fun finishSession(id: String, peerId: String, status: SyncSessionStatus, received: DirectionReport, sent: DirectionReport, error: String?) {
        database.syncDao().upsertSession(
            SyncSessionEntity(
                id = id, peerId = peerId, status = status, startedAt = clock.now(), endedAt = clock.now(),
                bytesSent = sent.bytes, bytesReceived = received.bytes,
                changesSent = sent.applied, changesReceived = received.applied,
                resumeToken = status.name, lastError = error,
            ),
        )
    }

    private suspend fun readStream(rx: Receiver, size: Long): ByteArray {

        if (size <= 0 || size > SyncProtocol.MAX_PAGE_STREAM_BYTES) {
            throw AppException(appError("sync_protocol", "error_sync_protocol"))
        }
        val input = rx.expectStream()
        val out = ByteArrayOutputStream()
        input.use { src ->
            val buffer = ByteArray(64 * 1024)
            var remaining = size
            while (remaining > 0) {
                val n = src.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (n == -1) throw AppException(appError("sync_disconnected", "error_sync_disconnected"))
                out.write(buffer, 0, n)
                remaining -= n
            }
        }
        return out.toByteArray()
    }

    private fun appVersion(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    private class Receiver(transport: SyncTransport, scope: CoroutineScope) {
        private val controls = Channel<SyncMessage>(Channel.UNLIMITED)
        private val streams = Channel<InputStream>(Channel.UNLIMITED)
        private val job: Job = scope.launch {
            try {
                transport.frames.collect { frame ->
                    when (frame) {
                        is TransportFrame.Control -> controls.send(SyncCodec.decode(frame.bytes))
                        is TransportFrame.Stream -> streams.send(frame.content)
                    }
                }
                controls.close(); streams.close()
            } catch (t: Throwable) {
                controls.close(t); streams.close(t)
            }
        }

        suspend fun send(transport: SyncTransport, message: SyncMessage) = transport.sendControl(SyncCodec.encode(message))

        suspend inline fun <reified T : SyncMessage> expect(): T {
            val msg = withTimeoutOrNull(SyncProtocol.CONTROL_TIMEOUT_MS) { controls.receive() }
                ?: throw AppException(appError("sync_timeout", "error_sync_timeout"))
            return msg as? T ?: throw AppException(appError("sync_protocol", "error_sync_protocol"))
        }

        suspend fun expectStream(): InputStream =
            withTimeoutOrNull(SyncProtocol.STREAM_TIMEOUT_MS) { streams.receive() }
                ?: throw AppException(appError("sync_timeout", "error_sync_timeout"))

        fun cancel() { job.cancel(); controls.close(); streams.close() }
    }
}