package com.ovigest.feature.screenstreaming.rtc

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.util.Log
import com.ovigest.feature.screenstreaming.StreamStats
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.net.LanAddress
import com.ovigest.feature.screenstreaming.signaling.WireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Moteur WebRTC LAN : capture d'écran → piste vidéo sendonly, ICE host-only (aucun STUN/TURN,
 * 100 % hors ligne). Pause = piste désactivée + encodage bridé ; projection jamais détruite.
 *
 * ICE : NetworkMonitor Android désactivé (un VPN/cellulaire actif masquerait le Wi-Fi) ;
 * interfaces via getifaddrs, cellulaire/VPN/loopback ignorés, SEULS les candidats de l'IP LAN
 * (celle du lien partagé) sont transmis.
 *
 * Négociation (RFC 8829 §5.10 / W3C) : la piste est ajoutée via addTrack() et NON
 * addTransceiver(). Un transceiver créé par addTransceiver() n'est JAMAIS associé à une
 * m-section d'un offer distant → l'offer recvonly du récepteur créait un transceiver sans
 * piste → answer "a=inactive" (aucune vidéo). addTrack() garantit l'association → answer
 * sendonly. Un offer arrivé avant la fin de start() est mis en attente puis rejoué.
 *
 * Journalisation : tag "OvigestRtc" (adb logcat -s OvigestRtc:V OvigestWs:V).
 */
class WebRtcEngine(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onAnswer(sdp: String)
        fun onIce(candidate: WireMessage.Ice)
        fun onConnected()
        fun onDisconnected()
        fun onStats(stats: StreamStats)
        fun onCaptureStopped()
        fun onFailure(errorKey: String)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var surfaceHelper: SurfaceTextureHelper? = null
    private var capturer: ScreenCapturerAndroid? = null
    private var source: VideoSource? = null
    @Volatile private var track: VideoTrack? = null
    private var pc: PeerConnection? = null
    private var transceiver: RtpTransceiver? = null
    private var statsJob: Job? = null

    private var maxBitrateBps = 2_500_000
    private var maxFps = 24
    private var paused = false
    private var connectedSent = false
    private var lastBytes = 0L
    private var lastTs = 0L

    private var lanIp: String? = null
    private var lanCandidates = 0

    private val offerLock = Any()
    private var pendingOffer: String? = null

    /** Résumé SDP pour les traces : direction, msid, setup, m-lines, candidats, codecs. */
    private fun sdpBrief(sdp: String): String {
        val lines = sdp.split("\r\n")
        val dir = lines.firstOrNull {
            it == "a=sendonly" || it == "a=recvonly" || it == "a=sendrecv" || it == "a=inactive"
        } ?: "a=?"
        val msid = lines.any { it.startsWith("a=msid:") }
        val setup = lines.firstOrNull { it.startsWith("a=setup:") } ?: "a=setup:?"
        val codecs = lines.filter { it.startsWith("a=rtpmap:") }
            .map { it.substringAfter(' ').substringBefore('/') }.distinct().joinToString(",")
        val m = lines.count { it.startsWith("m=") }
        val cand = lines.count { it.startsWith("a=candidate:") }
        return "dir=$dir msid=${if (msid) "oui" else "NON"} $setup m=$m cand=$cand codecs=[$codecs]"
    }

    fun start(projectionResult: Intent, width: Int, height: Int, fps: Int, bitrateBps: Int): Boolean {
        Log.i(TAG, "start: demandé ${width}x${height}@$fps bitrate=$bitrateBps")
        return try {
            synchronized(initLock) {
                if (!factoryInitialized) {
                    PeerConnectionFactory.initialize(
                        PeerConnectionFactory.InitializationOptions.builder(context)
                            .createInitializationOptions(),
                    )
                    factoryInitialized = true
                }
            }
            maxBitrateBps = bitrateBps
            maxFps = fps
            lanIp = runCatching { LanAddress.current() }.getOrNull()
            Log.i(TAG, "start: IP LAN=$lanIp")
            egl = EglBase.create()
            val eglContext = egl!!.eglBaseContext
            val options = PeerConnectionFactory.Options().apply {
                disableNetworkMonitor = true
                networkIgnoreMask = PeerConnectionFactory.Options.ADAPTER_TYPE_CELLULAR or
                    PeerConnectionFactory.Options.ADAPTER_TYPE_VPN or
                    PeerConnectionFactory.Options.ADAPTER_TYPE_LOOPBACK
            }
            factory = PeerConnectionFactory.builder()
                .setOptions(options)
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglContext))
                .createPeerConnectionFactory()
            Log.d(TAG, "start: factory créée (disableNetworkMonitor=true, ignore CELL|VPN|LO)")

            capturer = ScreenCapturerAndroid(
                projectionResult,
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.w(TAG, "MediaProjection.onStop (révoquée par le système)")
                        scope.launch { listener.onCaptureStopped() }
                    }
                },
            )
            surfaceHelper = SurfaceTextureHelper.create("ovigest-capture", eglContext)
            source = factory!!.createVideoSource(true /* screencast */)
            capturer!!.initialize(surfaceHelper, context, source!!.capturerObserver)
            capturer!!.startCapture(width, height, fps)
            track = factory!!.createVideoTrack("ovigest-screen", source!!)
            Log.i(TAG, "start: piste créée id=${track?.id()} enabled=${track?.enabled()} state=${track?.state()}")
            val pending = synchronized(offerLock) { pendingOffer.also { pendingOffer = null } }
            if (pending != null) {
                Log.i(TAG, "start: piste prête → rejeu de l'offer en attente")
                handleOffer(pending)
            }
            Log.i(TAG, "start: OK")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "start: ÉCHEC", t)
            stop()
            false
        }
    }

    fun handleOffer(sdp: String) {
        Log.i(TAG, "WS reçu: offer (${sdp.length}o) ${sdpBrief(sdp)}")
        synchronized(offerLock) {
            if (track == null) {
                Log.w(TAG, "offer reçu AVANT la piste → mis en attente (sera rejoué à start())")
                pendingOffer = sdp
                return
            }
        }
        val p = ensurePeer() ?: run { Log.e(TAG, "handleOffer: ensurePeer=null"); return }
        p.setRemoteDescription(
            object : SdpAdapter() {
                override fun onSetSuccess() {
                    Log.d(TAG, "setRemoteDescription(offer) OK → createAnswer")
                    p.createAnswer(
                        object : SdpAdapter() {
                            override fun onCreateSuccess(answer: SessionDescription?) {
                                if (answer == null) { Log.e(TAG, "createAnswer: null"); return }
                                Log.i(TAG, "answer créé (${answer.description.length}o) ${sdpBrief(answer.description)}")
                                p.setLocalDescription(
                                    object : SdpAdapter() {
                                        override fun onSetSuccess() {
                                            val out = lanOnlySdp(answer.description)
                                            Log.i(TAG, "setLocalDescription(answer) OK → envoi (${out.length}o) ${sdpBrief(out)}")
                                            listener.onAnswer(out)
                                        }
                                        override fun onSetFailure(error: String?) {
                                            Log.e(TAG, "setLocalDescription(answer) ÉCHEC: $error")
                                        }
                                    },
                                    answer,
                                )
                            }
                            override fun onCreateFailure(error: String?) {
                                Log.e(TAG, "createAnswer ÉCHEC: $error")
                            }
                        },
                        MediaConstraints(),
                    )
                }
                override fun onSetFailure(error: String?) {
                    Log.e(TAG, "setRemoteDescription(offer) ÉCHEC: $error")
                }
            },
            SessionDescription(SessionDescription.Type.OFFER, sdp),
        )
    }

    fun handleIce(message: WireMessage.Ice) {
        val p = pc
        if (p == null) {
            Log.w(TAG, "WS reçu: ice mais pc=null (ignoré): ${message.candidate}")
            return
        }
        val ok = runCatching {
            p.addIceCandidate(IceCandidate(message.mid, message.index, message.candidate))
        }.isSuccess
        Log.d(TAG, "WS reçu: ice appliqué=$ok mid=${message.mid} idx=${message.index} ${message.candidate}")
    }

    fun resetPeer() {
        Log.i(TAG, "resetPeer (récepteur parti / renégociation)")
        statsJob?.cancel()
        statsJob = null
        runCatching { pc?.close() }
        runCatching { pc?.dispose() }
        pc = null
        transceiver = null
        connectedSent = false
        lastBytes = 0L
        lastTs = 0L
    }

    fun setPaused(value: Boolean) {
        Log.i(TAG, "setPaused=$value")
        paused = value
        track?.setEnabled(!value)
        applyEncodings()
    }

    fun applyLiveQuality(bitrateBps: Int, fps: Int) {
        Log.i(TAG, "applyLiveQuality bitrate=$bitrateBps fps=$fps")
        maxBitrateBps = bitrateBps
        maxFps = fps
        applyEncodings()
    }

    private fun applyEncodings() {
        val t = transceiver ?: return
        val params = t.sender.parameters
        params.encodings.forEach {
            it.active = true
            it.maxBitrateBps = if (paused) 150_000 else maxBitrateBps
            it.maxFramerate = if (paused) 1 else maxFps
        }
        params.degradationPreference =
            org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
        val ok = t.sender.setParameters(params)
        Log.d(TAG, "applyEncodings: setParameters=$ok active=true bitrate=${if (paused) 150_000 else maxBitrateBps} fps=${if (paused) 1 else maxFps}")
    }

    private fun candidateIp(sdp: String): String? = sdp.split(' ').getOrNull(4)

    private fun isLan(candidateSdp: String): Boolean {
        val ip = lanIp ?: return true
        return candidateIp(candidateSdp) == ip
    }

    private fun lanOnlySdp(sdp: String): String {
        val ip = lanIp ?: return sdp
        return sdp.split("\r\n").filter { line ->
            !line.startsWith("a=candidate:") || candidateIp(line) == ip
        }.joinToString("\r\n")
    }

    private fun ensurePeer(): PeerConnection? {
        pc?.let { return it }
        val f = factory ?: run { Log.e(TAG, "ensurePeer: factory=null"); return null }
        val t = track ?: run { Log.e(TAG, "ensurePeer: track=null (JAMAIS de PC sans piste)"); return null }
        lanCandidates = 0
        val config = PeerConnection.RTCConfiguration(emptyList()).apply {
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val created = f.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {
                Log.d(TAG, "signalingState=$state")
            }
            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                Log.i(TAG, "connectionState=$newState")
            }
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.i(TAG, "iceConnectionState=$state")
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED,
                    -> if (!connectedSent) {
                        connectedSent = true
                        listener.onConnected()
                        startStats()
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED,
                    -> if (connectedSent) {
                        connectedSent = false
                        statsJob?.cancel()
                        listener.onDisconnected()
                    }
                    else -> Unit
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {
                Log.d(TAG, "iceReceiving=$receiving")
            }
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
                Log.i(TAG, "iceGathering=$state candidatsLAN=$lanCandidates")
                if (state == PeerConnection.IceGatheringState.COMPLETE &&
                    lanCandidates == 0 && lanIp != null
                ) {
                    Log.w(TAG, "AUCUN candidat ICE sur l'IP LAN $lanIp (Wi-Fi non énuméré ?)")
                    listener.onFailure(STREAM_FAILED_KEY)
                }
            }
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
                if (!isLan(candidate.sdp)) {
                    Log.d(TAG, "ICE ignoré (hors LAN $lanIp): ${candidate.sdp}")
                    return
                }
                lanCandidates++
                Log.i(TAG, "ICE LAN → envoi: ${candidate.sdp}")
                listener.onIce(WireMessage.Ice(candidate.sdp, candidate.sdpMid ?: "", candidate.sdpMLineIndex))
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() { Log.d(TAG, "onRenegotiationNeeded") }
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) = Unit
        }) ?: run { Log.e(TAG, "createPeerConnection=null"); return null }
        pc = created
        // CORRECTIF RACINE — addTrack() et NON addTransceiver().
        // RFC 8829 (JSEP) §5.10 / W3C : un transceiver créé par addTransceiver() n'est JAMAIS
        // associé à une m-section d'un offer distant ; seul un transceiver créé par addTrack()
        // peut l'être (m-section sendrecv/recvonly). Avec addTransceiver(), l'offer recvonly du
        // récepteur créait un transceiver SANS piste → answer "a=inactive" (aucune vidéo), msid
        // absent, et le transceiver sendonly orphelin (mid=null) déclenchait onRenegotiationNeeded
        // après l'answer. addTrack() garantit l'association → answer "a=sendonly" + msid.
        val sender = created.addTrack(t, listOf("ovigest-screen"))
        transceiver = created.transceivers.firstOrNull { it.sender.track()?.id() == t.id() }
            ?: created.transceivers.lastOrNull()
        // Émetteur pur : sendonly (négocié sendonly face à l'offer recvonly du récepteur).
        transceiver?.direction = RtpTransceiver.RtpTransceiverDirection.SEND_ONLY
        Log.i(TAG, "transceiver ajouté (addTrack): dir=${transceiver?.direction} mid=${transceiver?.mid} senderTrack=${transceiver?.sender?.track()?.id()} sender=${sender.track()?.id()}")
        applyEncodings()
        return created
    }

    private fun startStats() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                val p = pc ?: break
                runCatching {
                    p.getStats { report ->
                        var bytes: Long? = null
                        var fps: Int? = null
                        var w: Int? = null
                        var h: Int? = null
                        var rtt: Int? = null
                        var framesEncoded: Long? = null
                        var framesSent: Long? = null
                        var srcFps: Int? = null
                        var srcW: Int? = null
                        var srcH: Int? = null
                        var dtls: String? = null
                        var pairState: String? = null
                        var transportBytes: Long? = null
                        report.statsMap.values.forEach { s ->
                            when (s.type) {
                                "outbound-rtp" -> if (s.members["kind"] == "video") {
                                    bytes = (s.members["bytesSent"] as? Number)?.toLong()
                                    fps = (s.members["framesPerSecond"] as? Number)?.toInt()
                                    w = (s.members["frameWidth"] as? Number)?.toInt()
                                    h = (s.members["frameHeight"] as? Number)?.toInt()
                                    framesEncoded = (s.members["framesEncoded"] as? Number)?.toLong()
                                    framesSent = (s.members["framesSent"] as? Number)?.toLong()
                                }
                                "media-source" -> if (s.members["kind"] == "video") {
                                    srcFps = (s.members["framesPerSecond"] as? Number)?.toInt()
                                    srcW = (s.members["width"] as? Number)?.toInt()
                                    srcH = (s.members["height"] as? Number)?.toInt()
                                }
                                "candidate-pair" -> if (s.members["nominated"] == true) {
                                    rtt = (s.members["currentRoundTripTime"] as? Number)
                                        ?.toDouble()?.times(1000)?.toInt()
                                    pairState = s.members["state"] as? String
                                }
                                "transport" -> {
                                    dtls = s.members["dtlsState"] as? String
                                    transportBytes = (s.members["bytesSent"] as? Number)?.toLong()
                                }
                            }
                        }
                        val now = System.currentTimeMillis()
                        val kbps = if (bytes != null && lastBytes > 0 && now > lastTs) {
                            ((bytes!! - lastBytes) * 8 / (now - lastTs)).toInt().coerceAtLeast(0)
                        } else null
                        if (bytes != null) { lastBytes = bytes!!; lastTs = now }
                        Log.d(TAG, "stats: srcFps=$srcFps src=${srcW}x$srcH framesEncoded=$framesEncoded framesSent=$framesSent bytesSent=$bytes kbps=$kbps fps=$fps ${w}x$h dtls=$dtls pair=$pairState rtt=$rtt transportBytes=$transportBytes")
                        listener.onStats(StreamStats(kbps, rtt, fps, w, h))
                    }
                }
                delay(2_000)
            }
        }
    }

    fun stop() {
        Log.i(TAG, "stop")
        resetPeer()
        synchronized(offerLock) { pendingOffer = null }
        runCatching { capturer?.stopCapture() }
        runCatching { capturer?.dispose() }
        runCatching { surfaceHelper?.dispose() }
        runCatching { track?.dispose() }
        runCatching { source?.dispose() }
        runCatching { factory?.dispose() }
        runCatching { egl?.release() }
        capturer = null; surfaceHelper = null; track = null; source = null; factory = null; egl = null
        scope.cancel()
    }

    private open class SdpAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    companion object {
        private const val TAG = "OvigestRtc"
        private val initLock = Any()
        @Volatile private var factoryInitialized = false
        val STREAM_FAILED_KEY = StreamingErrors.STREAM_FAILED
    }
}