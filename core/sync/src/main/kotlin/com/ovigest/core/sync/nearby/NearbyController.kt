package com.ovigest.core.sync.nearby

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.sync.protocol.SyncProtocol
import com.ovigest.core.sync.transport.SyncTransport
import com.ovigest.core.sync.transport.TransportFrame
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Transport Nearby : contrôle = BYTES (≤ 32 Kio, acquitté par await), fichiers = STREAM. */
class NearbyTransport internal constructor(
    private val client: com.google.android.gms.nearby.connection.ConnectionsClient,
    private val endpointId: String,
    private val io: CoroutineDispatcher,
) : SyncTransport {
    private val channel = Channel<TransportFrame>(Channel.UNLIMITED)
    override val frames: Flow<TransportFrame> = channel.receiveAsFlow()

    internal fun onBytes(bytes: ByteArray) { channel.trySend(TransportFrame.Control(bytes)) }
    internal fun onStream(stream: InputStream) { channel.trySend(TransportFrame.Stream(stream)) }
    internal fun onDisconnected() { channel.close(IOException("sync_disconnected")) }

    override suspend fun sendControl(bytes: ByteArray) = withContext(io) {
        client.sendPayload(endpointId, Payload.fromBytes(bytes)).await()
        Unit
    }

    override suspend fun sendStream(content: InputStream) = withContext(io) {
        client.sendPayload(endpointId, Payload.fromStream(content)).await()
        Unit
    }

    override fun close() {
        runCatching { client.disconnectFromEndpoint(endpointId) }
        channel.close()
    }
}

/**
 * Cycle de vie Nearby : publicité / découverte / connexion. La connexion n'est
 * acceptée qu'après confirmation utilisateur des 4 chiffres d'authentification
 * (événement Approval) — la confiance app est ensuite portée par sync_peers.
 */
@Singleton
class NearbyController @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope,
) {
    sealed interface Event {
        data class Discovered(val endpointId: String, val name: String) : Event
        data class Lost(val endpointId: String) : Event
        data class Approval(val endpointId: String, val name: String, val digits: String) : Event
        data class Established(val transport: NearbyTransport, val initiator: Boolean, val userApproved: Boolean) : Event
        data class Disconnected(val endpointId: String) : Event
        data class Failed(val errorKey: String) : Event
        data object Stopped : Event
    }

    private val client by lazy { Nearby.getConnectionsClient(context) }
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 64)
    val events: MutableSharedFlow<Event> get() = _events

    private data class Pending(val name: String, val incoming: Boolean, val transport: NearbyTransport)
    private val pending = ConcurrentHashMap<String, Pending>()
    private val established = ConcurrentHashMap<String, NearbyTransport>()
    private val approved = ConcurrentHashMap.newKeySet<String>()
    private val discoveredNames = ConcurrentHashMap<String, String>()
    private var localName: String = "OVIGEST"

    suspend fun advertise(displayName: String): AppResult<Unit> = appResultOf {
        withContext(io) {
            localName = displayName
            stopInternal()
            try {
                client.startAdvertising(
                    displayName, SyncProtocol.SERVICE_ID, lifecycleCallback,
                    AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                ).await()
            } catch (e: SecurityException) {
                throw AppException(appError("sync_permissions", "error_sync_permissions"))
            } catch (e: Exception) {
                throw AppException(appError("sync_start", "error_sync_start"))
            }
        }
    }

    suspend fun discover(displayName: String): AppResult<Unit> = appResultOf {
        withContext(io) {
            localName = displayName
            stopInternal()
            try {
                client.startDiscovery(
                    SyncProtocol.SERVICE_ID, discoveryCallback,
                    DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                ).await()
            } catch (e: SecurityException) {
                throw AppException(appError("sync_permissions", "error_sync_permissions"))
            } catch (e: Exception) {
                throw AppException(appError("sync_start", "error_sync_start"))
            }
        }
    }

    fun connect(endpointId: String) {
        val transport = NearbyTransport(client, endpointId, io)
        pending[endpointId] = Pending(discoveredNames[endpointId] ?: endpointId, incoming = false, transport = transport)
        scope.launch {
            runCatching { client.requestConnection(localName, endpointId, lifecycleCallback).await() }
                .onFailure { _events.tryEmit(Event.Failed("error_sync_connect")) }
        }
    }

    fun approve(endpointId: String) {
        approved += endpointId
        val p = pending[endpointId] ?: return
        scope.launch {
            runCatching { client.acceptConnection(endpointId, payloadCallback(p.transport)).await() }
                .onFailure { _events.tryEmit(Event.Failed("error_sync_connect")) }
        }
    }

    fun reject(endpointId: String) {
        approved.remove(endpointId)
        pending.remove(endpointId)?.transport?.onDisconnected()
        scope.launch { runCatching { client.rejectConnection(endpointId).await() } }
    }

    fun stop() {
        stopInternal()
        _events.tryEmit(Event.Stopped)
    }

    private fun stopInternal() {
        runCatching { client.stopAdvertising() }
        runCatching { client.stopDiscovery() }
        discoveredNames.clear()
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            discoveredNames[endpointId] = info.endpointName
            _events.tryEmit(Event.Discovered(endpointId, info.endpointName))
        }
        override fun onEndpointLost(endpointId: String) {
            discoveredNames.remove(endpointId)
            _events.tryEmit(Event.Lost(endpointId))
        }
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val transport = NearbyTransport(client, endpointId, io)
            pending[endpointId] = Pending(info.endpointName, info.isIncomingConnection, transport)
            _events.tryEmit(Event.Approval(endpointId, info.endpointName, info.authenticationDigits ?: "----"))
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val p = pending.remove(endpointId) ?: return
            val userApproved = approved.remove(endpointId)
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                established[endpointId] = p.transport
                _events.tryEmit(Event.Established(p.transport, initiator = !p.incoming, userApproved = userApproved))
            } else {
                p.transport.onDisconnected()
                _events.tryEmit(Event.Failed("error_sync_connect"))
            }
        }

        override fun onDisconnected(endpointId: String) {
            established.remove(endpointId)?.onDisconnected()
            pending.remove(endpointId)?.transport?.onDisconnected()
            _events.tryEmit(Event.Disconnected(endpointId))
        }
    }

    private fun payloadCallback(transport: NearbyTransport) = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> payload.asBytes()?.let(transport::onBytes)
                // API 19.x : asStream() renvoie un wrapper Payload.Stream ;
                // le flux réel s'obtient via asInputStream().
                Payload.Type.STREAM -> payload.asStream()?.asInputStream()?.let(transport::onStream)
                // FILE non utilisé : le protocole gère lui-même reprise + SHA-256.
                else -> Unit
            }
        }
        // Requis par l'API ; la progression est portée par le protocole (PageAck/FileAck).
        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }
}