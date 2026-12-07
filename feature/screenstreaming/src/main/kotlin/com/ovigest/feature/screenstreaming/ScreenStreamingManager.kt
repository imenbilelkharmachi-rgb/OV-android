package com.ovigest.feature.screenstreaming

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.ovigest.feature.screenstreaming.capture.ScreenStreamingService
import com.ovigest.feature.screenstreaming.control.RemoteControlAccessibilityService
import com.ovigest.feature.screenstreaming.control.RemoteControlDispatcher
import com.ovigest.feature.screenstreaming.discovery.NsdDiscovery
import com.ovigest.feature.screenstreaming.net.LanAddress
import com.ovigest.feature.screenstreaming.net.ScreenMetrics
import com.ovigest.feature.screenstreaming.rtc.WebRtcEngine
import com.ovigest.feature.screenstreaming.security.PairingToken
import com.ovigest.feature.screenstreaming.signaling.SignalingServer
import com.ovigest.feature.screenstreaming.signaling.WireMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrateur de session (singleton process). Machine à états :
 * IDLE → STARTING → WAITING → STREAMING ⇄ PAUSED → (stop) → IDLE.
 * Tout le travail moteur est confiné au thread principal ; l'état est un StateFlow thread-safe.
 * Aucune référence forte à une Activity (WeakReference) → pas de fuite.
 */
@Singleton
class ScreenStreamingManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ScreenStreamingState())
    val state: StateFlow<ScreenStreamingState> = _state.asStateFlow()

    private val discovery = NsdDiscovery(context)
    val discovered: StateFlow<List<DiscoveredDevice>> = discovery.devices

    private var activityRef: WeakReference<Activity>? = null
    private var engine: WebRtcEngine? = null
    private var server: SignalingServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var startWatchdog: Job? = null

    private val dispatcher = RemoteControlDispatcher(
        activityProvider = { activityRef?.get() },
        onGestureFailure = { sendWireError(StreamingErrors.GESTURE_FAILED) },
    )

    init {
        RemoteControlAccessibilityService.onFailure = { sendWireError(StreamingErrors.GESTURE_FAILED) }
    }

    fun bindActivity(activity: Activity?) {
        activityRef = activity?.let { WeakReference(it) }
    }

    fun accessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val component = ComponentName(context, RemoteControlAccessibilityService::class.java)
        return enabled.contains(component.flattenToString()) ||
            enabled.contains(component.flattenToShortString())
    }

    fun setResolution(resolution: VideoResolution) {
        if (_state.value.phase != StreamPhase.IDLE) return
        _state.update { it.copy(resolution = resolution) }
    }

    fun setFrameRate(frameRate: FrameRate) {
        if (_state.value.phase != StreamPhase.IDLE) return
        _state.update { it.copy(frameRate = frameRate) }
    }

    fun setControlMode(mode: ControlMode) {
        _state.update { it.copy(controlMode = mode) }
        updateGate()
        broadcastState()
    }

    fun clearError() = _state.update { it.copy(errorKey = null) }
    fun clearMessage() = _state.update { it.copy(messageKey = null) }

    /** Démarrage après consentement système (résultat MediaProjection, usage unique). */
    fun start(resultCode: Int, projectionResult: Intent) {
        if (_state.value.phase != StreamPhase.IDLE) {
            setError(StreamingErrors.SESSION_ACTIVE)
            return
        }
        scope.launch {
            _state.update {
                it.copy(
                    phase = StreamPhase.STARTING, errorKey = null, messageKey = null,
                    stats = StreamStats(), receiverConnected = false, receiverName = null,
                )
            }
            val ip = withContext(Dispatchers.IO) { LanAddress.current() }
            if (ip == null) { fail(StreamingErrors.NO_NETWORK); return@launch }

            val token = PairingToken.generate()
            val srv = SignalingServer(context, token, serverListener)
            if (!withContext(Dispatchers.IO) { srv.start() }) {
                srv.stop()
                fail(StreamingErrors.SERVER_FAILED)
                return@launch
            }
            server = srv

            val (sw, sh) = ScreenMetrics.size(context)
            if (sw <= 0 || sh <= 0) { fail(StreamingErrors.CAPTURE_FAILED); return@launch }
            val s = _state.value
            val (w, h) = s.resolution.fit(sw, sh)
            _state.update {
                it.copy(shareUrl = PairingToken.buildUrl(ip, srv.port, token), captureWidth = w, captureHeight = h)
            }

            discovery.register(srv.port)
            discovery.startDiscovery()
            acquireWifiLock()
            engine = WebRtcEngine(context, engineListener)

            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, ScreenStreamingService::class.java)
                        .putExtra(ScreenStreamingService.EXTRA_RESULT_CODE, resultCode)
                        .putExtra(ScreenStreamingService.EXTRA_DATA, projectionResult),
                )
            } catch (_: Exception) {
                fail(StreamingErrors.CAPTURE_FAILED)
                return@launch
            }
            startWatchdog = scope.launch {
                delay(10_000)
                if (_state.value.phase == StreamPhase.STARTING) {
                    stopInternal()
                    setError(StreamingErrors.CAPTURE_FAILED)
                }
            }
        }
    }

    /** Appelé par le FGS après startForeground (ordre Android 14 respecté). */
    fun onProjectionGranted(resultCode: Int, projectionResult: Intent) {
        scope.launch {
            startWatchdog?.cancel()
            val e = engine ?: return@launch
            val s = _state.value
            val ok = e.start(
                projectionResult, s.captureWidth, s.captureHeight,
                s.frameRate.fps, s.resolution.maxBitrateBps,
            )
            if (!ok) {
                stopInternal()
                setError(StreamingErrors.CAPTURE_FAILED)
            } else {
                _state.update { it.copy(phase = StreamPhase.WAITING) }
            }
        }
    }

    /** Pause sans destruction de la projection : image noire, reprise instantanée. */
    fun pause() {
        if (_state.value.phase != StreamPhase.STREAMING) return
        engine?.setPaused(true)
        _state.update { it.copy(phase = StreamPhase.PAUSED) }
        updateGate()
        broadcastState()
    }

    fun resume() {
        if (_state.value.phase != StreamPhase.PAUSED) return
        engine?.setPaused(false)
        _state.update { it.copy(phase = StreamPhase.STREAMING) }
        updateGate()
        broadcastState()
    }

    fun stop() {
        scope.launch { stopInternal() }
    }

    private fun stopInternal() {
        if (_state.value.phase == StreamPhase.IDLE) return
        val previous = _state.value
        _state.update { it.copy(phase = StreamPhase.STOPPING) }
        updateGate()
        startWatchdog?.cancel()
        runCatching { server?.send(WireMessage.Bye("stopped")) }
        engine?.stop()
        engine = null
        server?.stop()
        server = null
        discovery.stop()
        releaseWifiLock()
        runCatching { context.stopService(Intent(context, ScreenStreamingService::class.java)) }
        _state.value = ScreenStreamingState(
            resolution = previous.resolution,
            frameRate = previous.frameRate,
            controlMode = ControlMode.OFF, // confidentialité : le contrôle ne survit jamais à la session
        )
    }

    private fun fail(errorKey: String) {
        stopInternal()
        setError(errorKey)
    }

    private fun setError(key: String) = _state.update { it.copy(errorKey = key) }
    private fun setMessage(key: String) = _state.update { it.copy(messageKey = key) }
    private fun sendWireError(key: String) { server?.send(WireMessage.Error(key)) }

    private fun updateGate() {
        val s = _state.value
        RemoteControlAccessibilityService.sessionGate =
            s.phase == StreamPhase.STREAMING && s.controlMode == ControlMode.GLOBAL
    }

    private fun broadcastState() {
        val s = _state.value
        server?.send(
            WireMessage.State(
                control = s.controlMode != ControlMode.OFF,
                mode = s.controlMode.name.lowercase(),
                paused = s.phase == StreamPhase.PAUSED,
            ),
        )
    }

    private fun acquireWifiLock() {
        runCatching {
            @Suppress("DEPRECATION")
            wifiLock = context.getSystemService(WifiManager::class.java)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ovigest:stream")
                .apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseWifiLock() {
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wifiLock = null
    }

    // ==================== Callbacks moteur ====================

    private val engineListener = object : WebRtcEngine.Listener {
        override fun onAnswer(sdp: String) { server?.send(WireMessage.Answer(sdp)) }
        override fun onIce(candidate: WireMessage.Ice) { server?.send(candidate) }

        override fun onConnected() {
            scope.launch {
                val s = _state.value
                if (!s.isActive) return@launch
                _state.update {
                    it.copy(
                        phase = if (it.phase == StreamPhase.PAUSED) StreamPhase.PAUSED else StreamPhase.STREAMING,
                        receiverConnected = true,
                    )
                }
                setMessage(StreamingMessages.RECEIVER_CONNECTED)
                updateGate()
                broadcastState()
            }
        }

        override fun onDisconnected() {
            scope.launch {
                val s = _state.value
                if (s.phase == StreamPhase.STREAMING || s.phase == StreamPhase.PAUSED) {
                    engine?.resetPeer()
                    _state.update {
                        it.copy(phase = StreamPhase.WAITING, receiverConnected = false, stats = StreamStats())
                    }
                    setMessage(StreamingMessages.RECEIVER_LEFT)
                    updateGate()
                }
            }
        }

        override fun onStats(stats: StreamStats) {
            _state.update { it.copy(stats = stats) }
        }

        override fun onCaptureStopped() {
            scope.launch {
                stopInternal()
                setMessage(StreamingMessages.PROJECTION_REVOKED)
            }
        }

        override fun onFailure(errorKey: String) {
            scope.launch { setError(errorKey) }
        }
    }

    // ==================== Callbacks signalisation ====================

    private val serverListener = object : SignalingServer.Listener {
        override fun onHello(agent: String) {
            scope.launch {
                _state.update { it.copy(receiverName = agent, receiverConnected = true) }
                val s = _state.value
                server?.send(
                    WireMessage.Welcome(
                        control = s.controlMode != ControlMode.OFF,
                        mode = s.controlMode.name.lowercase(),
                        paused = s.phase == StreamPhase.PAUSED,
                        width = s.captureWidth,
                        height = s.captureHeight,
                    ),
                )
            }
        }

        override fun onMessage(message: WireMessage) {
            scope.launch {
                when (message) {
                    is WireMessage.Offer -> engine?.handleOffer(message.sdp)
                    is WireMessage.Ice -> engine?.handleIce(message)
                    is WireMessage.Input -> handleInput(message)
                    is WireMessage.Bye -> {
                        engine?.resetPeer()
                        if (_state.value.isActive) {
                            _state.update {
                                it.copy(
                                    phase = StreamPhase.WAITING, receiverConnected = false,
                                    receiverName = null, stats = StreamStats(),
                                )
                            }
                            setMessage(StreamingMessages.RECEIVER_LEFT)
                            updateGate()
                        }
                    }
                    else -> Unit
                }
            }
        }

        override fun onClosed() {
            scope.launch {
                engine?.resetPeer()
                val s = _state.value
                if (s.phase == StreamPhase.STREAMING || s.phase == StreamPhase.PAUSED) {
                    _state.update {
                        it.copy(
                            phase = StreamPhase.WAITING, receiverConnected = false,
                            receiverName = null, stats = StreamStats(),
                        )
                    }
                    setMessage(StreamingMessages.RECEIVER_LEFT)
                    updateGate()
                }
            }
        }
    }

    private fun handleInput(m: WireMessage.Input) {
        val s = _state.value
        if (s.phase != StreamPhase.STREAMING) {
            sendWireError(StreamingErrors.GESTURE_FAILED)
            return
        }
        dispatcher.dispatch(s.controlMode, m)?.let { sendWireError(it) }
    }
}