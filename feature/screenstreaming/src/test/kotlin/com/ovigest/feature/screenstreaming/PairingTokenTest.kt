package com.ovigest.feature.screenstreaming

import com.ovigest.feature.screenstreaming.security.PairingToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTokenTest {

    @Test fun generate_format() {
        repeat(50) {
            val token = PairingToken.generate()
            assertEquals(PairingToken.LENGTH, token.length)
            assertTrue(PairingToken.isValidFormat(token))
        }
    }

    @Test fun generate_unique() {
        val tokens = (1..200).map { PairingToken.generate() }.toSet()
        assertEquals(200, tokens.size)
    }

    @Test fun matches_constantTimeSemantics() {
        val token = PairingToken.generate()
        assertTrue(PairingToken.matches(token, token))
        assertFalse(PairingToken.matches(token, null))
        assertFalse(PairingToken.matches(token, ""))
        assertFalse(PairingToken.matches(token, token.dropLast(1)))
        val altered = token.dropLast(1) + if (token.last() == 'a') "b" else "a"
        assertFalse(PairingToken.matches(token, altered))
    }

    @Test fun isValidFormat_rejectsMalformed() {
        assertFalse(PairingToken.isValidFormat(null))
        assertFalse(PairingToken.isValidFormat("short"))
        assertFalse(PairingToken.isValidFormat("x".repeat(23)))
        assertFalse(PairingToken.isValidFormat("!".repeat(22)))
    }

    @Test fun buildUrl_format() {
        val token = PairingToken.generate()
        assertEquals("http://192.168.1.10:38123/?t=$token", PairingToken.buildUrl("192.168.1.10", 38123, token))
    }
}