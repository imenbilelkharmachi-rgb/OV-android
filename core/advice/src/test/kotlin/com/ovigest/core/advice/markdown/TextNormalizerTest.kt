package com.ovigest.core.advice.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Parité de l'empreinte de déduplication et tolérance de la recherche (arabe, chiffres, casse). */
class TextNormalizerTest {

    @Test
    fun fingerprint_ignoresCaseSpacesAndUnicodeForms() {
        assertEquals(
            TextNormalizer.fingerprint("  Eau   propre ", "Ligne\nunique"),
            TextNormalizer.fingerprint("eau PROPRE", "Ligne  unique"),
        )
    }

    @Test
    fun fingerprint_keepsDistinctContentDistinct() {
        assertNotEquals(
            TextNormalizer.fingerprint("Eau : 3 L/j", "Brebis tarie"),
            TextNormalizer.fingerprint("Eau : 6 L/j", "Brebis allaitante"),
        )
    }

    @Test
    fun searchFold_stripsArabicDiacriticsAndTatweel() {
        assertEquals(
            TextNormalizer.searchFold("المَاء"),
            TextNormalizer.searchFold("الماء"),
        )
        assertEquals(
            TextNormalizer.searchFold("مـــاء"),
            TextNormalizer.searchFold("ماء"),
        )
    }

    @Test
    fun searchFold_unifiesArabicIndicDigits() {
        assertEquals(TextNormalizer.searchFold("٣٠"), TextNormalizer.searchFold("30"))
        assertEquals(TextNormalizer.searchFold("۳۰"), TextNormalizer.searchFold("30"))
    }

    @Test
    fun searchFold_unifiesAlefAndTaMarbuta() {
        assertEquals(TextNormalizer.searchFold("أحمد"), TextNormalizer.searchFold("احمد"))
        assertEquals(TextNormalizer.searchFold("مدرسة"), TextNormalizer.searchFold("مدرسه"))
    }
}