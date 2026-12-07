package com.ovigest.feature.screenstreaming.signaling

import android.content.Context
import android.util.Log
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.security.PairingToken
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress

/**
 * Serveur LAN : HTTP (page réceptrice) + WebSocket (signalisation).
 * Sécurité : jeton obligatoire, IP site-local/loopback, un seul récepteur.
 * Keepalive : ping 15 s, déconnexion si aucun pong depuis 45 s.
 * Envoi : file FIFO unique → l'answer précède toujours les ICE sur le fil.
 * Timeout socket = 0 (infini) : le read-timeout HTTP ne doit PAS tuer un WebSocket idle.
 *
 * Journalisation : tag "OvigestWs" (adb logcat -s OvigestRtc:V OvigestWs:V).
 */
class SignalingServer(
    private val context: Context,
    private val token: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onHello(agent: String)
        fun onMessage(message: WireMessage)
        fun onClosed()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: NanoWSD? = null
    private var pingJob: Job? = null
    private var sendJob: Job? = null
    private val outgoing = Channel<String>(Channel.UNLIMITED)

    @Volatile
    private var active: Client? = null

    val port: Int get() = server?.listeningPort ?: -1

    private fun sdpBrief(sdp: String): String {
        val lines = sdp.split("\r\n")
        val dir = lines.firstOrNull {
            it == "a=sendonly" || it == "a=recvonly" || it == "a=sendrecv" || it == "a=inactive"
        } ?: "a=?"
        val msid = lines.any { it.startsWith("a=msid:") }
        val setup = lines.firstOrNull { it.startsWith("a=setup:") } ?: "a=setup:?"
        return "dir=$dir msid=${if (msid) "oui" else "NON"} $setup"
    }

    private fun brief(m: WireMessage): String = when (m) {
        is WireMessage.Hello -> "hello agent=${m.agent.take(40)}"
        is WireMessage.Welcome -> "welcome control=${m.control} mode=${m.mode} paused=${m.paused} ${m.width}x${m.height}"
        is WireMessage.Offer -> "offer (${m.sdp.length}o) ${sdpBrief(m.sdp)}"
        is WireMessage.Answer -> "answer (${m.sdp.length}o) ${sdpBrief(m.sdp)}"
        is WireMessage.Ice -> "ice mid=${m.mid} idx=${m.index} ${m.candidate}"
        is WireMessage.Input -> "input action=${m.action}"
        is WireMessage.State -> "state control=${m.control} mode=${m.mode} paused=${m.paused}"
        is WireMessage.Bye -> "bye reason=${m.reason}"
        is WireMessage.Error -> "error code=${m.code}"
    }

    fun start(): Boolean {
        return try {
            val s = object : NanoWSD(0) {
                override fun openWebSocket(handshake: IHTTPSession): WebSocket {
                    val ip = handshake.remoteIpAddress
                    val provided = handshake.parameters["t"]?.firstOrNull()
                    val siteOk = isSiteLocal(ip)
                    val tokenOk = PairingToken.matches(token, provided)
                    Log.i(TAG, "WS handshake ip=$ip siteLocal=$siteOk token=${if (tokenOk) "OK" else "INVALIDE"}")
                    if (!siteOk || !tokenOk) return Refusing(handshake)
                    return Client(handshake)
                }

                override fun serveHttp(session: IHTTPSession): Response = serveAsset(session)
            }
            // timeout 0 → NanoHTTPD n'appelle pas setSoTimeout → WebSocket idle non tué.
            s.start(0, false)
            server = s
            Log.i(TAG, "serveur démarré port=${s.listeningPort} (timeout socket=0)")
            sendJob = scope.launch {
                for (payload in outgoing) {
                    val c = active
                    if (c == null) {
                        Log.w(TAG, "WS envoi ignoré (aucun récepteur): ${payload.length}o")
                        continue
                    }
                    try {
                        synchronized(c) { c.send(payload) }
                        val type = payload.substringAfter("\"type\":\"", "").substringBefore('"')
                        Log.d(TAG, "WS envoi: $type (${payload.length}o)")
                    } catch (e: IOException) {
                        Log.w(TAG, "WS envoi ÉCHEC: ${e.javaClass.simpleName} ${e.message}")
                    }
                }
            }
            pingJob = scope.launch {
                while (isActive) {
                    delay(15_000)
                    val c = active ?: continue
                    val age = System.currentTimeMillis() - c.lastPong
                    if (age > 45_000) {
                        Log.w(TAG, "ping: aucun pong depuis ${age}ms → fermeture")
                        runCatching { c.close(NanoWSD.WebSocketFrame.CloseCode.GoingAway, "timeout", false) }
                        continue
                    }
                    runCatching { c.ping(byteArrayOf(1)) }
                    Log.d(TAG, "ping envoyé (dernier pong il y a ${age}ms)")
                }
            }
            true
        } catch (e: IOException) {
            Log.e(TAG, "serveur: démarrage ÉCHEC", e)
            false
        }
    }

    fun send(message: WireMessage) {
        if (active == null) {
            Log.w(TAG, "WS enqueue ignoré (aucun récepteur): ${brief(message)}")
            return
        }
        Log.d(TAG, "WS enqueue: ${brief(message)}")
        outgoing.trySend(WireCodec.encode(message))
    }

    fun stop() {
        Log.i(TAG, "stop")
        pingJob?.cancel()
        pingJob = null
        sendJob?.cancel()
        sendJob = null
        outgoing.close()
        runCatching { active?.close(NanoWSD.WebSocketFrame.CloseCode.NormalClosure, "bye", false) }
        active = null
        runCatching { server?.stop() }
        server = null
        scope.cancel()
    }

    private fun serveAsset(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val ip = session.remoteIpAddress
        if (!isSiteLocal(ip)) {
            Log.w(TAG, "HTTP refusé (IP externe): $ip ${session.uri}")
            return NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.FORBIDDEN, "text/plain", "forbidden",
            )
        }
        return when (session.uri.substringBefore('?')) {
            "/", "/index.html" -> try {
                val bytes = context.assets.open("screenstreaming/receiver.html").use { it.readBytes() }
                Log.d(TAG, "HTTP 200 receiver.html (${bytes.size}o) ip=$ip")
                NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8",
                    ByteArrayInputStream(bytes), bytes.size.toLong(),
                )
            } catch (_: IOException) {
                Log.e(TAG, "HTTP asset receiver.html introuvable")
                NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.INTERNAL_ERROR, "text/plain", "asset missing",
                )
            }
            "/health" -> NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/plain", "ok")
            else -> NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND, "text/plain", "not found")
        }
    }

    private fun isSiteLocal(ip: String?): Boolean = try {
        val addr = InetAddress.getByName(ip ?: return false)
        addr.isSiteLocalAddress || addr.isLoopbackAddress
    } catch (_: Exception) {
        false
    }

    /** Refus immédiat (jeton invalide / IP externe). */
    private inner class Refusing(handshake: NanoHTTPD.IHTTPSession) : NanoWSD.WebSocket(handshake) {
        override fun onOpen() {
            Log.w(TAG, "WS refusé (forbidden) → close 1008")
            runCatching { close(NanoWSD.WebSocketFrame.CloseCode.PolicyViolation, "forbidden", false) }
        }
        override fun onClose(code: NanoWSD.WebSocketFrame.CloseCode?, reason: String?, remote: Boolean) = Unit
        override fun onMessage(message: NanoWSD.WebSocketFrame?) = Unit
        override fun onPong(pong: NanoWSD.WebSocketFrame?) = Unit
        override fun onException(exception: IOException?) = Unit
    }

    /** Récepteur unique : tout second client est refusé poliment (RECEIVER_FULL). */
    private inner class Client(handshake: NanoHTTPD.IHTTPSession) : NanoWSD.WebSocket(handshake) {
        @Volatile var lastPong: Long = System.currentTimeMillis()

        override fun onOpen() {
            if (active != null) {
                Log.w(TAG, "WS second récepteur → RECEIVER_FULL + close 1008")
                runCatching { send(WireCodec.encode(WireMessage.Error(StreamingErrors.RECEIVER_FULL))) }
                runCatching { close(NanoWSD.WebSocketFrame.CloseCode.PolicyViolation, "receiver_full", false) }
                return
            }
            active = this
            lastPong = System.currentTimeMillis()
            Log.i(TAG, "WS récepteur actif (onOpen)")
        }

        override fun onMessage(message: NanoWSD.WebSocketFrame) {
            if (message.opCode != NanoWSD.WebSocketFrame.OpCode.Text) {
                Log.d(TAG, "WS reçu: trame non-texte opCode=${message.opCode} (ignorée)")
                return
            }
            val raw = message.textPayload
            val m = WireCodec.decode(raw)
            if (m == null) {
                Log.w(TAG, "WS reçu: décodage ÉCHEC (${raw.length}o): ${raw.take(80)}")
                return
            }
            Log.d(TAG, "WS reçu: ${brief(m)}")
            when (m) {
                is WireMessage.Hello -> listener.onHello(m.agent)
                else -> listener.onMessage(m)
            }
        }

        override fun onPong(pong: NanoWSD.WebSocketFrame?) {
            lastPong = System.currentTimeMillis()
            Log.d(TAG, "WS pong reçu")
        }

        override fun onClose(code: NanoWSD.WebSocketFrame.CloseCode?, reason: String?, remote: Boolean) {
            Log.i(TAG, "WS onClose code=$code reason=$reason remote=$remote")
            if (active === this) {
                active = null
                listener.onClosed()
            }
        }

        override fun onException(exception: IOException?) {
            // RFC 6455 : 1005/1006/1015 réservés — jamais émis. On ferme avec un code valide.
            Log.w(TAG, "WS onException: ${exception?.javaClass?.simpleName} ${exception?.message}")
            runCatching { close(NanoWSD.WebSocketFrame.CloseCode.GoingAway, "io", false) }
        }
    }

    companion object {
        private const val TAG = "OvigestWs"
    }
}