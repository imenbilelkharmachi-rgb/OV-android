package com.ovigest.core.common.interop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLinksTest {

    @Test fun youTubeAppUri_validatesId() {
        assertEquals("vnd.youtube:dQw4w9WgXcQ", AppLinks.youTubeAppUri("dQw4w9WgXcQ"))
        assertNull(AppLinks.youTubeAppUri("tropCourt"))
        assertNull(AppLinks.youTubeAppUri("dQw4w9WgXcQ!"))
        assertNull(AppLinks.youTubeAppUri(""))
    }

    @Test fun youTubeSearch_encodesSpacesAndUnicode() {
        assertEquals(
            "https://www.youtube.com/results?search_query=vaccination%20des%20ovins",
            AppLinks.youTubeSearchUrl("  vaccination des ovins  "),
        )
        val ar = AppLinks.youTubeSearchUrl("تربية الأغنام")
        assertEquals("https://www.youtube.com/results?search_query=%D8%AA%D8%B1%D8%A8%D9%8A%D8%A9%20%D8%A7%D9%84%D8%A3%D8%BA%D9%86%D8%A7%D9%85", ar)
        assertNull(AppLinks.youTubeSearchUrl("   "))
        assertNull(AppLinks.youTubeSearchUrl("x".repeat(AppLinks.MAX_QUERY_LENGTH + 1)))
    }

    @Test fun mapsSearch_geoAndWeb() {
        assertEquals("geo:0,0?q=v%C3%A9t%C3%A9rinaire", AppLinks.mapsSearchGeoUri("vétérinaire"))
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=veterinarian",
            AppLinks.mapsSearchWebUrl("veterinarian"),
        )
        assertNull(AppLinks.mapsSearchGeoUri(""))
        assertNull(AppLinks.mapsSearchWebUrl("x".repeat(AppLinks.MAX_QUERY_LENGTH + 1)))
    }

    @Test fun navigation_asciiCoordinates() {
        assertEquals("google.navigation:q=36.806500,10.181500", AppLinks.navigationUri(36.8065, 10.1815))
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=36.806500,10.181500",
            AppLinks.directionsWebUrl(36.8065, 10.1815),
        )
        assertNull(AppLinks.navigationUri(91.0, 10.0))
        assertNull(AppLinks.navigationUri(36.0, 181.0))
        assertNull(AppLinks.directionsWebUrl(0.0, 0.0))
    }

    @Test fun mailto_variants() {
        assertEquals("mailto:", AppLinks.mailtoUri(null, null, null))
        assertEquals("mailto:vet%40example.com", AppLinks.mailtoUri("vet@example.com", null, null))
        assertEquals(
            "mailto:vet%40example.com?subject=Dossier%20sanitaire",
            AppLinks.mailtoUri("vet@example.com", " Dossier sanitaire ", null),
        )
        assertEquals(
            "mailto:?subject=OVIGEST&body=Bonjour%0A%0ACordialement",
            AppLinks.mailtoUri(null, "OVIGEST", "Bonjour\n\nCordialement"),
        )
        assertEquals("mailto:vet%40example.com", AppLinks.mailtoUri("vet@example.com", "  ", ""))
    }
}