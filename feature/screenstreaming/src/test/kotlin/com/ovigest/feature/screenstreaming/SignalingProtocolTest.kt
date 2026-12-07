package com.ovigest.feature.screenstreaming

import com.ovigest.feature.screenstreaming.signaling.WireCodec
import com.ovigest.feature.screenstreaming.signaling.WireMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalingProtocolTest {

    @Test fun roundTrip_allMessages() {
        val messages = listOf(
            WireMessage.Hello("Chrome / Windows"),
            WireMessage.Welcome(control = true, mode = "global", paused = false, width = 720, height = 1600),
            WireMessage.Offer("v=0..."),
            WireMessage.Answer("v=0..."),
            WireMessage.Ice("candidate:1 1 udp 2122260223 192.168.1.10 50000 typ host", "0", 0),
            WireMessage.Input("tap", x = 0.25, y = 0.75),
            WireMessage.Input("swipe", x = 0.1, y = 0.9, x2 = 0.1, y2 = 0.2, durationMs = 250),
            WireMessage.Input("pinch", x = 0.5, y = 0.5, scale = 1.8),
            WireMessage.Input("text", text = "Bonjour"),
            WireMessage.Input("key", key = "back"),
            WireMessage.State(control = false, mode = "off", paused = true),
            WireMessage.Bye("stopped"),
            WireMessage.Error(StreamingErrors.RECEIVER_FULL),
        )
        messages.forEach { assertEquals(it, WireCodec.decode(WireCodec.encode(it))) }
    }

    @Test fun input_defaults_areNull() {
        val decoded = WireCodec.decode(WireCodec.encode(WireMessage.Input("tap", x = 0.5, y = 0.5)))
        assertEquals(WireMessage.Input("tap", x = 0.5, y = 0.5), decoded)
    }

    @Test fun malformedOrUnknown_returnsNull_neverThrows() {
        assertNull(WireCodec.decode("not json"))
        assertNull(WireCodec.decode("{}"))
        assertNull(WireCodec.decode("{\"type\":\"unknown\"}"))
        assertNull(WireCodec.decode("{\"type\":\"input\"}")) // action manquant
    }

    @Test fun discriminator_isType() {
        assertEquals(true, WireCodec.encode(WireMessage.Hello("x")).contains("\"type\":\"hello\""))
    }
}