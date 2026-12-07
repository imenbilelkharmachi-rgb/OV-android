package com.ovigest.feature.communication

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareComposerTest {

    @Test fun sanitize_stripsAccentsAndUnsafeChars() {
        assertEquals("dossier-ae123-b456", ShareComposer.sanitizeFileName("Dossier Aé123 / B456!"))
    }

    @Test fun sanitize_fallbackWhenEmptyOrNonLatin() {
        assertEquals("dossier", ShareComposer.sanitizeFileName("///"))
        assertEquals("dossier", ShareComposer.sanitizeFileName("ملف"))
    }

    @Test fun sanitize_isBounded() {
        assertEquals(60, ShareComposer.sanitizeFileName("x".repeat(200)).length)
    }

    @Test fun mime_homogeneous() {
        assertEquals("application/pdf", ShareComposer.mimeFor(listOf("application/pdf")))
    }

    @Test fun mime_allImages() {
        assertEquals("image/*", ShareComposer.mimeFor(listOf("image/jpeg", "image/png")))
    }

    @Test fun mime_mixed() {
        assertEquals("*/*", ShareComposer.mimeFor(listOf("application/pdf", "image/jpeg")))
        assertEquals("*/*", ShareComposer.mimeFor(emptyList()))
    }

    @Test fun subject_capsCodeList() {
        assertEquals("Dossier — A, B, C (+2)", ShareComposer.subject("Dossier", listOf("A", "B", "C", "D", "E")))
        assertEquals("Dossier", ShareComposer.subject("Dossier", emptyList()))
    }
}