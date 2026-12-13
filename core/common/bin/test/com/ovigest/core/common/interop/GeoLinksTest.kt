package com.ovigest.core.common.interop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class GeoLinksTest {

    @Test fun geoUri_plain() {
        val p = GeoLinks.parse("geo:36.8065,10.1815")!!
        assertEquals(36.8065, p.latitude, 1e-9)
        assertEquals(10.1815, p.longitude, 1e-9)
    }

    @Test fun geoUri_zeroWithQueryCoordinatesAndLabel() {
        val p = GeoLinks.parse("geo:0,0?q=36.8065,10.1815(Bergerie%20principale)&z=15")!!
        assertEquals(36.8065, p.latitude, 1e-9)
        assertEquals("Bergerie principale", p.label)
    }

    @Test fun geoUri_queryLabelOnly() {
        val p = GeoLinks.parse("geo:36.8,10.1?q=Marche%20a%20bestiaux")!!
        assertEquals("Marche a bestiaux", p.label)
    }

    @Test fun mapsUrl_atNotation() {
        val p = GeoLinks.parse("https://www.google.com/maps/place/Tunis/@36.8065,10.1815,12z")!!
        assertEquals(36.8065, p.latitude, 1e-9)
        assertEquals("Tunis", p.label)
    }

    @Test fun mapsUrl_dataNotation() {
        val p = GeoLinks.parse("https://www.google.com/maps/place/X/data=!3d36.5!4d10.2!16s")!!
        assertEquals(36.5, p.latitude, 1e-9)
        assertEquals(10.2, p.longitude, 1e-9)
    }

    @Test fun mapsUrl_queryParam() {
        val p = GeoLinks.parse("https://maps.google.com/?q=36.8065,10.1815")!!
        assertEquals(10.1815, p.longitude, 1e-9)
        val ll = GeoLinks.parse("https://maps.google.com/maps?ll=34.0,-6.0&z=10")!!
        assertEquals(34.0, ll.latitude, 1e-9)
    }

    @Test fun mapsUrl_placeCoordinates() {
        val p = GeoLinks.parse("https://www.google.com/maps/place/36.8065,10.1815/@36.8,10.1,15z")!!
        assertEquals(36.8065, p.latitude, 1e-9)
    }

    @Test fun barePair() {
        val p = GeoLinks.parse("36.8065, 10.1815")!!
        assertEquals(36.8065, p.latitude, 1e-9)
        assertNull(GeoLinks.parse("91.0,10.0"))
        assertNull(GeoLinks.parse("36.0,181.0"))
        assertNull(GeoLinks.parse("0,0"))
    }

    @Test fun shortLinksAndTextHaveNoCoordinates() {
        assertNull(GeoLinks.parse("https://maps.app.goo.gl/abc123"))
        assertNull(GeoLinks.parse("https://www.google.com/maps/place/Bergerie"))
        assertNull(GeoLinks.parse("rendez-vous a la bergerie"))
        assertNull(GeoLinks.parse(null))
    }

    @Test fun uriFor_isAsciiEvenInArabicLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar"))
            val uri = GeoLinks.uriFor(GeoPoint(36.8065, 10.1815, "Bergerie"))
            assertEquals("geo:36.806500,10.181500?q=36.806500,10.181500(Bergerie)", uri)
            assertEquals("geo:36.806500,10.181500", GeoLinks.uriFor(GeoPoint(36.8065, 10.1815)))
            assertEquals("https://www.google.com/maps?q=36.806500,10.181500", GeoLinks.webUrlFor(GeoPoint(36.8065, 10.1815)))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun roundTrip_uriForThenParse() {
        val original = GeoPoint(36.8065, 10.1815, "Paturage nord")
        val parsed = GeoLinks.parse(GeoLinks.uriFor(original))!!
        assertEquals(original.latitude, parsed.latitude, 1e-6)
        assertEquals(original.longitude, parsed.longitude, 1e-6)
        assertEquals("Paturage nord", parsed.label)
    }
}