package com.ovigest.feature.screenstreaming.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.net.ScreenMetrics
import com.ovigest.feature.screenstreaming.signaling.WireMessage

/**
 * Service d'accessibilité officiel (activé par l'utilisateur dans les réglages système).
 * GARANTIE : aucun geste hors session active avec contrôle GLOBAL — sessionGate est posé
 * par ScreenStreamingManager et vérifié à CHAQUE commande. Le contenu des fenêtres n'est
 * jamais lu, sauf le champ de saisie focalisé pour l'insertion de texte demandée.
 */
class RemoteControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var sessionGate: Boolean = false
        @Volatile var instance: RemoteControlAccessibilityService? = null
        @Volatile var onFailure: (() -> Unit)? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** null = planifié ; sinon clé d'erreur. Appelé sur le thread principal (dispatcher). */
    fun dispatch(m: WireMessage.Input): String? {
        if (!sessionGate) return StreamingErrors.ACCESSIBILITY_REQUIRED
        val (w, h) = ScreenMetrics.size(this)
        if (w <= 0 || h <= 0) return StreamingErrors.GESTURE_FAILED
        fun px(v: Double): Float = (v.coerceIn(0.0, 1.0) * (w - 1)).toFloat()
        fun py(v: Double): Float = (v.coerceIn(0.0, 1.0) * (h - 1)).toFloat()

        return when (m.action) {
            "tap", "doubleTap", "longPress" -> {
                val x = px(m.x!!); val y = py(m.y!!)
                val duration = if (m.action == "longPress") ControlCommand.LONG_PRESS_MS else 1L
                fun tapStroke(): GestureDescription.StrokeDescription =
                    GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, duration)
                gesture(listOf(tapStroke())) {
                    if (m.action == "doubleTap") gesture(listOf(tapStroke()))
                }
                null
            }

            "swipe" -> {
                val path = Path().apply {
                    moveTo(px(m.x!!), py(m.y!!))
                    lineTo(px(m.x2!!), py(m.y2!!))
                }
                val duration = (m.durationMs ?: ControlCommand.DEFAULT_SWIPE_MS)
                    .coerceIn(ControlCommand.MIN_SWIPE_MS, ControlCommand.MAX_SWIPE_MS).toLong()
                gesture(listOf(GestureDescription.StrokeDescription(path, 0, duration)))
                null
            }

            "pinch" -> {
                val cx = px(m.x!!); val cy = py(m.y!!)
                val r0 = minOf(w, h) * 0.15f
                val r1 = (r0 * m.scale!!.toFloat()).coerceIn(4f, minOf(w, h) * 0.45f)
                fun clampX(v: Float) = v.coerceIn(0f, (w - 1).toFloat())
                fun clampY(v: Float) = v.coerceIn(0f, (h - 1).toFloat())
                val p1 = Path().apply {
                    moveTo(clampX(cx - r0), clampY(cy - r0))
                    lineTo(clampX(cx - r1), clampY(cy - r1))
                }
                val p2 = Path().apply {
                    moveTo(clampX(cx + r0), clampY(cy + r0))
                    lineTo(clampX(cx + r1), clampY(cy + r1))
                }
                gesture(
                    listOf(
                        GestureDescription.StrokeDescription(p1, 0, 300),
                        GestureDescription.StrokeDescription(p2, 0, 300),
                    ),
                )
                null
            }

            "text" -> {
                val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    ?: return StreamingErrors.GESTURE_FAILED
                try {
                    val existing = node.text?.toString().orEmpty()
                    val args = Bundle().apply {
                        putCharSequence(
                            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            (existing + m.text!!).take(2_000),
                        )
                    }
                    if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                        return StreamingErrors.GESTURE_FAILED
                    }
                } finally {
                    node.recycle()
                }
                null
            }

            "key" -> {
                val action = when (m.key) {
                    "back" -> GLOBAL_ACTION_BACK
                    "home" -> GLOBAL_ACTION_HOME
                    "recents" -> GLOBAL_ACTION_RECENTS
                    else -> return StreamingErrors.GESTURE_FAILED
                }
                if (!performGlobalAction(action)) StreamingErrors.GESTURE_FAILED else null
            }

            else -> StreamingErrors.GESTURE_FAILED
        }
    }

    private fun gesture(
        strokes: List<GestureDescription.StrokeDescription>,
        onDone: (() -> Unit)? = null,
    ) {
        val builder = GestureDescription.Builder()
        strokes.forEach { builder.addStroke(it) }
        val dispatched = dispatchGesture(
            builder.build(),
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { onDone?.invoke() }
                override fun onCancelled(gestureDescription: GestureDescription?) { onFailure?.invoke() }
            },
            null,
        )
        if (!dispatched) onFailure?.invoke()
    }
}