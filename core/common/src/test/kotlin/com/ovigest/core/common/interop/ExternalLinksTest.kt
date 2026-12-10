package com.ovigest.core.common.interop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalLinksTest {

    @Test fun normalize_acceptsBareHostsAndHttps() {
        assertEquals("https://youtube.com/watch?v=abc", ExternalLinks.normalizeUrl("youtube.com/watch?v=abc"))
        assertEquals("https://example.org/a", ExternalLinks.normalizeUrl("  https://example.org/a  "))
        assertEquals("https://example.org", ExternalLinks.normalizeUrl("//example.org"))
    }

    @Test fun normalize_refusesDangerousOrInvalid() {
        assertNull(ExternalLinks.normalizeUrl(null))
        assertNull(ExternalLinks.normalizeUrl("   "))
        assertNull(ExternalLinks.normalizeUrl("javascript:alert(1)"))
        assertNull(ExternalLinks.normalizeUrl("data:text/html,xxx"))
        assertNull(ExternalLinks.normalizeUrl("file:///etc/passwd"))
        assertNull(ExternalLinks.normalizeUrl("content://media/1"))
        assertNull(ExternalLinks.normalizeUrl("ovigest://animal/x"))
        assertNull(ExternalLinks.normalizeUrl("https://espace blanc.fr"))
        assertNull(ExternalLinks.normalizeUrl("36.8,10.1"))
        assertNull(ExternalLinks.normalizeUrl("pasunlien"))
    }

    @Test fun classify_youtubeHosts() {
        assertEquals(ExternalLinkKind.YOUTUBE, ExternalLinks.classify("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(ExternalLinkKind.YOUTUBE, ExternalLinks.classify("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(ExternalLinkKind.YOUTUBE, ExternalLinks.classify("https://m.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals(ExternalLinkKind.YOUTUBE, ExternalLinks.classify("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test fun classify_mapsHosts() {
        assertEquals(ExternalLinkKind.MAPS, ExternalLinks.classify("https://maps.google.com/?q=36.8,10.1"))
        assertEquals(ExternalLinkKind.MAPS, ExternalLinks.classify("https://maps.app.goo.gl/abc123"))
        assertEquals(ExternalLinkKind.MAPS, ExternalLinks.classify("https://www.google.com/maps/place/Tunis/@36.8,10.1,12z"))
        assertEquals(ExternalLinkKind.MAPS, ExternalLinks.classify("https://www.openstreetmap.org/#map=12/36.8/10.1"))
        assertEquals(ExternalLinkKind.MAPS, ExternalLinks.classify("geo:36.8,10.1"))
        assertEquals(ExternalLinkKind.WEB, ExternalLinks.classify("https://example.org/maps"))
    }

    @Test fun classify_webFallback() {
        assertEquals(ExternalLinkKind.WEB, ExternalLinks.classify("https://fao.org/publications"))
        assertEquals(ExternalLinkKind.WEB, ExternalLinks.classify("pas une url"))
    }

    @Test fun extract_fromSharedEmailBody() {
        val text = "Bonjour, voir la video https://youtu.be/dQw4w9WgXcQ. Et aussi (https://example.org/doc) merci!"
        assertEquals(listOf("https://youtu.be/dQw4w9WgXcQ", "https://example.org/doc"), ExternalLinks.extractUrls(text))
    }

    @Test fun extract_deduplicatesAndIgnoresJunk() {
        assertEquals(emptyList<String>(), ExternalLinks.extractUrls("rien a voir"))
        assertEquals(listOf("https://a.org/x"), ExternalLinks.extractUrls("https://a.org/x https://a.org/x"))
    }

    @Test fun youtubeId_allForms() {
        assertEquals("dQw4w9WgXcQ", ExternalLinks.youTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=30"))
        assertEquals("dQw4w9WgXcQ", ExternalLinks.youTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=xyz"))
        assertEquals("dQw4w9WgXcQ", ExternalLinks.youTubeVideoId("https://m.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ExternalLinks.youTubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ExternalLinks.youTubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
        assertNull(ExternalLinks.youTubeVideoId("https://www.youtube.com/watch?v=tropCourt"))
        assertNull(ExternalLinks.youTubeVideoId("https://example.org/watch?v=dQw4w9WgXcQ"))
        assertNull(ExternalLinks.youTubeVideoId("https://www.youtube.com/"))
    }

    @Test fun queryParam_decodes() {
        assertEquals("36.8,10.1", ExternalLinks.queryParam("https://maps.google.com/?q=36.8%2C10.1&z=12", "q"))
        assertNull(ExternalLinks.queryParam("https://x.fr/a", "q"))
    }

    @Test fun hostOf_stripsPrefixesAndPort() {
        assertEquals("example.org", ExternalLinks.hostOf("https://www.example.org:8080/a"))
        assertEquals("youtube.com", ExternalLinks.hostOf("https://m.youtube.com/watch"))
        assertNull(ExternalLinks.hostOf("geo:36.8,10.1"))
    }
}