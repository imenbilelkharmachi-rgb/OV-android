package com.ovigest.feature.screenstreaming.control

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.ovigest.feature.screenstreaming.ControlMode
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.signaling.WireMessage

/**
 * Exécution des commandes validées.
 * APP : MotionEvent/InputConnection dans la PROPRE fenêtre OVIGEST (aucune permission,
 * aucune autre application touchée). GLOBAL : service d'accessibilité officiel.
 */
class RemoteControlDispatcher(
    private val activityProvider: () -> Activity?,
    private val onGestureFailure: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    /** null = exécuté (ou planifié) ; sinon clé d'erreur immédiate. */
    fun dispatch(mode: ControlMode, m: WireMessage.Input): String? {
        ControlCommand.validate(mode, m)?.let { return it }
        return when (mode) {
            ControlMode.OFF -> StreamingErrors.ACCESSIBILITY_REQUIRED
            ControlMode.APP -> dispatchApp(m)
            ControlMode.GLOBAL ->
                RemoteControlAccessibilityService.instance?.dispatch(m)
                    ?: StreamingErrors.ACCESSIBILITY_REQUIRED
        }
    }

    // ==================== Mode APP (fenêtre OVIGEST uniquement) ====================

    private fun dispatchApp(m: WireMessage.Input): String? {
        val activity = activityProvider() ?: return StreamingErrors.NO_ACTIVITY
        if (activity is ComponentActivity &&
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            return StreamingErrors.NO_ACTIVITY
        }
        if (m.action == "key" && m.key != "back") return StreamingErrors.UNSUPPORTED_IN_APP
        main.post {
            runCatching { performApp(activity, m) }.onFailure { onGestureFailure() }
        }
        return null
    }

    private fun performApp(a: Activity, m: WireMessage.Input) {
        val view = a.window.decorView
        val w = view.width
        val h = view.height
        check(w > 0 && h > 0) { "window not laid out" }
        fun px(v: Double): Float = (v.coerceIn(0.0, 1.0) * (w - 1)).toFloat()
        fun py(v: Double): Float = (v.coerceIn(0.0, 1.0) * (h - 1)).toFloat()

        fun inject(action: Int, x: Float, y: Float, downTime: Long) {
            val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            a.dispatchTouchEvent(ev)
            ev.recycle()
        }

        fun tap(x: Float, y: Float) {
            val dt = SystemClock.uptimeMillis()
            inject(MotionEvent.ACTION_DOWN, x, y, dt)
            inject(MotionEvent.ACTION_UP, x, y, dt)
        }

        when (m.action) {
            "tap" -> tap(px(m.x!!), py(m.y!!))

            "doubleTap" -> {
                val x = px(m.x!!); val y = py(m.y!!)
                tap(x, y)
                main.postDelayed(
                    { runCatching { tap(x, y) }.onFailure { onGestureFailure() } },
                    ViewConfiguration.getDoubleTapTimeout().toLong(),
                )
            }

            "longPress" -> {
                val x = px(m.x!!); val y = py(m.y!!)
                val dt = SystemClock.uptimeMillis()
                inject(MotionEvent.ACTION_DOWN, x, y, dt)
                main.postDelayed(
                    { runCatching { inject(MotionEvent.ACTION_UP, x, y, dt) }.onFailure { onGestureFailure() } },
                    ControlCommand.LONG_PRESS_MS,
                )
            }

            "swipe" -> {
                val x1 = px(m.x!!); val y1 = py(m.y!!)
                val x2 = px(m.x2!!); val y2 = py(m.y2!!)
                val duration = (m.durationMs ?: ControlCommand.DEFAULT_SWIPE_MS)
                    .coerceIn(ControlCommand.MIN_SWIPE_MS, ControlCommand.MAX_SWIPE_MS)
                val steps = (duration / 16).coerceAtLeast(2)
                val dt = SystemClock.uptimeMillis()
                inject(MotionEvent.ACTION_DOWN, x1, y1, dt)
                for (i in 1..steps) {
                    val t = i.toFloat() / steps
                    main.postDelayed(
                        {
                            runCatching {
                                val action = if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                                inject(action, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, dt)
                            }.onFailure { onGestureFailure() }
                        },
                        i * 16L,
                    )
                }
            }

            "text" -> {
                val focus = a.currentFocus ?: error("no focused view")
                val ic = focus.onCreateInputConnection(EditorInfo()) ?: error("no input connection")
                ic.commitText(m.text!!, 1)
            }

            "key" -> when (m.key) {
                "back" -> if (a is ComponentActivity) a.onBackPressedDispatcher.onBackPressed()
                else @Suppress("DEPRECATION") a.onBackPressed()
                else -> onGestureFailure()
            }
        }
    }
}