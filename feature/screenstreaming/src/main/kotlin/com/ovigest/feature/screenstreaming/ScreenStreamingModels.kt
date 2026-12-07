package com.ovigest.feature.screenstreaming

/** Phase de session. IDLE = aucune session ; WAITING = serveur prêt, récepteur attendu. */
enum class StreamPhase { IDLE, STARTING, WAITING, STREAMING, PAUSED, STOPPING }

/** Mode de contrôle distant. GLOBAL = service d'accessibilité activé par l'utilisateur. */
enum class ControlMode { OFF, APP, GLOBAL }

/** Qualité vidéo : côté long de la capture (aspect conservé) + plafond de bitrate. */
enum class VideoResolution(val longSidePx: Int, val maxBitrateBps: Int) {
    SD(640, 1_200_000),
    HD(1280, 2_500_000),
    FHD(1920, 5_000_000);

    /** Adapte la résolution à l'écran réel : jamais d'upscale, dimensions paires (encodeur). */
    fun fit(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0) { "invalid screen size" }
        val longSide = maxOf(width, height)
        val scale = if (longSide <= longSidePx) 1.0 else longSidePx.toDouble() / longSide
        fun even(v: Double): Int = ((v.toInt()) / 2 * 2).coerceAtLeast(2)
        return even(width * scale) to even(height * scale)
    }
}

enum class FrameRate(val fps: Int) { FPS_15(15), FPS_24(24), FPS_30(30) }

/** Statistiques réelles (null = inconnu → « — » à l'affichage, jamais de valeur inventée). */
data class StreamStats(
    val kbps: Int? = null,
    val rttMs: Int? = null,
    val fps: Int? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
)

data class DiscoveredDevice(val name: String, val host: String, val port: Int)

data class ScreenStreamingState(
    val phase: StreamPhase = StreamPhase.IDLE,
    val resolution: VideoResolution = VideoResolution.HD,
    val frameRate: FrameRate = FrameRate.FPS_24,
    val controlMode: ControlMode = ControlMode.OFF,
    val shareUrl: String? = null,
    val receiverConnected: Boolean = false,
    val receiverName: String? = null,
    val captureWidth: Int = 0,
    val captureHeight: Int = 0,
    val stats: StreamStats = StreamStats(),
    val errorKey: String? = null,
    val messageKey: String? = null,
) {
    val isActive: Boolean
        get() = phase == StreamPhase.STARTING || phase == StreamPhase.WAITING ||
            phase == StreamPhase.STREAMING || phase == StreamPhase.PAUSED
}

/** Clés d'erreur stables → chaînes locales du module (fr/en/ar). */
object StreamingErrors {
    const val CAPTURE_FAILED = "screen_streaming_error_capture"
    const val RECEIVER_FULL = "screen_streaming_error_receiver_full"
    const val ACCESSIBILITY_REQUIRED = "screen_streaming_error_accessibility"
    const val NO_ACTIVITY = "screen_streaming_error_no_activity"
    const val UNSUPPORTED_IN_APP = "screen_streaming_error_unsupported_app"
    const val GESTURE_FAILED = "screen_streaming_error_gesture"
    const val SESSION_ACTIVE = "screen_streaming_error_session_active"
    const val NO_NETWORK = "screen_streaming_error_no_network"
    const val SERVER_FAILED = "screen_streaming_error_server"
    const val STREAM_FAILED = "screen_streaming_error_stream"
}

object StreamingMessages {
    const val RECEIVER_CONNECTED = "screen_streaming_msg_receiver_connected"
    const val RECEIVER_LEFT = "screen_streaming_msg_receiver_left"
    const val PROJECTION_REVOKED = "screen_streaming_msg_projection_revoked"
}