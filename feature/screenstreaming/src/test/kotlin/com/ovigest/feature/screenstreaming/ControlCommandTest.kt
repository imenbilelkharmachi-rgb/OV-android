package com.ovigest.feature.screenstreaming

import com.ovigest.feature.screenstreaming.control.ControlCommand
import com.ovigest.feature.screenstreaming.signaling.WireMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCommandTest {

    private fun input(
        action: String,
        x: Double? = 0.5,
        y: Double? = 0.5,
        x2: Double? = null,
        y2: Double? = null,
        durationMs: Int? = null,
        text: String? = null,
        key: String? = null,
        scale: Double? = null,
    ) = WireMessage.Input(action, x, y, x2, y2, durationMs, text, key, scale)

    @Test fun off_rejectsEverything() {
        ControlCommand.ACTIONS.forEach {
            assertEquals(StreamingErrors.ACCESSIBILITY_REQUIRED, ControlCommand.validate(ControlMode.OFF, input(it)))
        }
    }

    @Test fun unknownAction_rejected() {
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("hack")))
    }

    @Test fun tap_coordinatesBounds() {
        assertNull(ControlCommand.validate(ControlMode.APP, input("tap", x = 0.0, y = 1.0)))
        listOf(null, Double.NaN, Double.POSITIVE_INFINITY, -0.01, 1.01).forEach { bad ->
            assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("tap", x = bad)))
            assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("tap", y = bad)))
        }
    }

    @Test fun swipe_requiresEndAndValidDuration() {
        assertNull(ControlCommand.validate(ControlMode.APP, input("swipe", x2 = 0.9, y2 = 0.1)))
        assertNull(ControlCommand.validate(ControlMode.APP, input("swipe", x2 = 0.9, y2 = 0.1, durationMs = 3000)))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("swipe")))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("swipe", x2 = 0.9, y2 = 0.1, durationMs = 49)))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("swipe", x2 = 0.9, y2 = 0.1, durationMs = 3001)))
    }

    @Test fun pinch_globalOnly_scaleBounded() {
        assertNull(ControlCommand.validate(ControlMode.GLOBAL, input("pinch", scale = 2.0)))
        assertEquals(StreamingErrors.UNSUPPORTED_IN_APP, ControlCommand.validate(ControlMode.APP, input("pinch", scale = 2.0)))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("pinch")))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("pinch", scale = 0.1)))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("pinch", scale = 5.1)))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("pinch", scale = Double.NaN)))
    }

    @Test fun text_nonBlankAndBounded() {
        assertNull(ControlCommand.validate(ControlMode.APP, input("text", text = "Bonjour")))
        assertNull(ControlCommand.validate(ControlMode.APP, input("text", text = "x".repeat(500))))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("text")))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("text", text = "   ")))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.APP, input("text", text = "x".repeat(501))))
    }

    @Test fun key_whitelist() {
        ControlCommand.KEYS.forEach {
            assertNull(ControlCommand.validate(ControlMode.GLOBAL, input("key", key = it)))
        }
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("key", key = "power")))
        assertEquals(StreamingErrors.GESTURE_FAILED, ControlCommand.validate(ControlMode.GLOBAL, input("key")))
    }
}