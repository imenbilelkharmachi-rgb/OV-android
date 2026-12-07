package com.ovigest.feature.screenstreaming.control

import com.ovigest.feature.screenstreaming.ControlMode
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.signaling.WireMessage

/** Validation PURE des commandes (testée JVM). Coordonnées normalisées 0..1. */
object ControlCommand {

    val ACTIONS = setOf("tap", "doubleTap", "longPress", "swipe", "pinch", "text", "key")
    val KEYS = setOf("back", "home", "recents")
    const val MAX_TEXT = 500
    const val MIN_SWIPE_MS = 50
    const val MAX_SWIPE_MS = 3000
    const val DEFAULT_SWIPE_MS = 300
    const val LONG_PRESS_MS = 600L
    const val MIN_SCALE = 0.2
    const val MAX_SCALE = 5.0

    /** null = valide ; sinon clé d'erreur. */
    fun validate(mode: ControlMode, m: WireMessage.Input): String? {
        if (mode == ControlMode.OFF) return StreamingErrors.ACCESSIBILITY_REQUIRED
        if (m.action !in ACTIONS) return StreamingErrors.GESTURE_FAILED
        if (m.action == "pinch" && mode == ControlMode.APP) return StreamingErrors.UNSUPPORTED_IN_APP

        fun ok(v: Double?): Boolean = v != null && v.isFinite() && v in 0.0..1.0

        when (m.action) {
            "tap", "doubleTap", "longPress" ->
                if (!ok(m.x) || !ok(m.y)) return StreamingErrors.GESTURE_FAILED

            "swipe" -> {
                if (!ok(m.x) || !ok(m.y) || !ok(m.x2) || !ok(m.y2)) return StreamingErrors.GESTURE_FAILED
                val d = m.durationMs
                if (d != null && d !in MIN_SWIPE_MS..MAX_SWIPE_MS) return StreamingErrors.GESTURE_FAILED
            }

            "pinch" -> {
                if (!ok(m.x) || !ok(m.y)) return StreamingErrors.GESTURE_FAILED
                val s = m.scale
                if (s == null || !s.isFinite() || s < MIN_SCALE || s > MAX_SCALE) {
                    return StreamingErrors.GESTURE_FAILED
                }
            }

            "text" -> {
                val t = m.text
                if (t == null || t.isBlank() || t.length > MAX_TEXT) return StreamingErrors.GESTURE_FAILED
            }

            "key" -> if (m.key !in KEYS) return StreamingErrors.GESTURE_FAILED
        }
        return null
    }
}