package com.ovigest.feature.communication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** LOT COMMUNICATION — logique PURE de sélection (confidentialité : rien sans choix explicite). */
class DossierSelectionTest {

    @Test fun toggleAnimal_addsThenRemoves() {
        val s = DossierSelection().toggleAnimal("a").toggleAnimal("b")
        assertEquals(setOf("a", "b"), s.animalIds)
        assertEquals(setOf("b"), s.toggleAnimal("a").animalIds)
    }

    @Test fun toggleMedia_isIdempotentPair() {
        val s = DossierSelection().toggleMedia("m1")
        assertTrue("m1" in s.mediaIds)
        assertFalse("m1" in s.toggleMedia("m1").mediaIds)
    }

    @Test fun invalid_whenNoAnimal() {
        assertFalse(DossierSelection().isValid())
    }

    @Test fun invalid_whenNoContentSection() {
        val s = DossierSelection(animalIds = setOf("a"), content = DossierContent(false, false, false, false, false, false))
        assertFalse(s.isValid())
    }

    @Test fun valid_withAnimalAndOneSection() {
        val s = DossierSelection(animalIds = setOf("a"), content = DossierContent(identity = true, treatments = false, vaccinations = false, observations = false, photos = false, notes = false))
        assertTrue(s.isValid())
    }
}