package com.ovigest.core.common.interop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinksTest {
    @Test fun animal_roundTripUuid() {
        val id = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
        assertEquals("ovigest://animal/$id", DeepLinks.animal(id))
        assertEquals(id, DeepLinks.parseAnimalId(DeepLinks.animal(id)))
    }
    @Test fun animal_encodesSpecialCharacters() {
        val id = "id avec espace/interdit"
        assertEquals(id, DeepLinks.parseAnimalId(DeepLinks.animal(id)))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/a/b"))
    }
    @Test(expected = IllegalArgumentException::class) fun animal_rejectsBlankId() { DeepLinks.animal("  ") }
    @Test fun parse_rejectsForeignOrMalformedUris() {
        assertNull(DeepLinks.parseAnimalId("https://animal/abc"))
        assertNull(DeepLinks.parseAnimalId("ovigest://flock"))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/"))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/abc?x=1"))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/abc#frag"))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/%20"))
        assertNull(DeepLinks.parseAnimalId("ovigest://animal/%ZZ"))
    }
    @Test fun parse_schemeIsCaseInsensitive() { assertEquals("abc", DeepLinks.parseAnimalId("OVIGEST://animal/abc")) }
    @Test fun flock_encodesSearchQuery() {
        assertEquals("ovigest://flock", DeepLinks.flock(null))
        assertEquals("ovigest://flock", DeepLinks.flock("   "))
        assertEquals("ovigest://flock?search=Brebis+012", DeepLinks.flock("Brebis 012"))
        assertEquals("ovigest://flock?search=%C3%A9levage", DeepLinks.flock("élevage"))
    }
    @Test fun resources_uris() {
        assertEquals("ovigest://resources", DeepLinks.resources())
        assertEquals("ovigest://resources", DeepLinks.resources(null, "x"))
        assertEquals("ovigest://resources?ownerType=animal&ownerId=abc", DeepLinks.resources("animal", "abc"))
        assertEquals("ovigest://resources?ownerType=animal&ownerId=id%20avec%20espace", DeepLinks.resources("animal", "id avec espace"))
        assertEquals("ovigest://resources", DeepLinks.RESOURCES)
        assertEquals("ovigest://resources?ownerType={ownerType}&ownerId={ownerId}", DeepLinks.RESOURCES_PATTERN)
    }
    @Test fun fixedUris_matchNavigationPatterns() {
        assertEquals("ovigest://add-animal", DeepLinks.ADD_ANIMAL)
        assertEquals("ovigest://tasks", DeepLinks.TASKS)
        assertEquals("ovigest://reports", DeepLinks.REPORTS)
        assertEquals("ovigest://dashboard", DeepLinks.DASHBOARD)
        assertEquals("ovigest://animal/{animalId}", DeepLinks.ANIMAL_PATTERN)
        assertEquals("ovigest://flock?search={search}", DeepLinks.FLOCK_PATTERN)
    }
}