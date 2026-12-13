package com.ovigest.core.common.interop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcUidTest {
    @Test fun format_handlesSignedBytesAndLeadingZeros() {
        assertEquals("04A200FF7B", NfcUid.format(byteArrayOf(0x04, 0xA2.toByte(), 0x00, 0xFF.toByte(), 0x7B)))
    }
    @Test fun normalize_acceptsCommonReaderFormats() {
        assertEquals("04A200FF7B", NfcUid.normalize("04:a2:00:ff:7b"))
        assertEquals("04A200FF7B", NfcUid.normalize("04 A2 00 FF 7B"))
        assertEquals("04A200FF7B", NfcUid.normalize("04-A2-00-FF-7B"))
        assertEquals("04A200FF7B", NfcUid.normalize("04a200ff7b"))
        assertEquals("04A200FF7B", NfcUid.normalize(" 04A200FF7B "))
    }
    @Test fun normalize_rejectsNonByteHex() {
        assertNull(NfcUid.normalize(null)); assertNull(NfcUid.normalize("   "))
        assertNull(NfcUid.normalize("ABC")); assertNull(NfcUid.normalize("0G:11")); assertNull(NfcUid.normalize("12345"))
    }
    @Test fun matches_hexFormsAreEquivalent() {
        assertTrue(NfcUid.matches("04:a2:00:ff:7b", "04A200FF7B"))
        assertTrue(NfcUid.matches("04A200FF7B", "04 a2 00 ff 7b"))
        assertFalse(NfcUid.matches("04A200FF7C", "04A200FF7B"))
    }
    @Test fun matches_decimalFallbackIsExactAndCaseInsensitive() {
        assertTrue(NfcUid.matches("123456789", "123456789"))
        assertTrue(NfcUid.matches(" abc-123 ", "ABC-123"))
        assertFalse(NfcUid.matches("123456789", "12345678"))
        assertFalse(NfcUid.matches(null, "04A200FF7B"))
        assertFalse(NfcUid.matches("", "04A200FF7B"))
        assertFalse(NfcUid.matches("04A200FF7B", "  "))
    }
    @Test fun format_thenMatches_isStable() {
        val uid = byteArrayOf(0x00, 0x01, 0x7F, 0x80.toByte())
        assertTrue(NfcUid.matches(NfcUid.format(uid), NfcUid.format(uid)))
    }
}