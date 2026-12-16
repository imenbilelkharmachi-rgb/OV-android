package com.ovigest.feature.growth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** LOT G5 — parsing strict et arrondi d'enregistrement. :feature:growth:testDebugUnitTest */
class BarymetryLogicTest {

    @Test
    fun parseGirth_nominal_commaAndSpaces() {
        assertEquals(84.0, BarymetryLogic.parseGirth("84")!!, 1e-9)
        assertEquals(84.5, BarymetryLogic.parseGirth("84,5")!!, 1e-9)
        assertEquals(84.5, BarymetryLogic.parseGirth("84.5")!!, 1e-9)
        assertEquals(1234.5, BarymetryLogic.parseGirth("1 234,5")!!, 1e-9)
    }

    @Test
    fun parseGirth_arabicIndicDigits_normalized() {
        assertEquals(84.0, BarymetryLogic.parseGirth("٨٤")!!, 1e-9)
        assertEquals(84.5, BarymetryLogic.parseGirth("٨٤٫٥")!!, 1e-9)
    }

    @Test
    fun parseGirth_destructiveForms_rejected() {
        assertNull(BarymetryLogic.parseGirth(""))
        assertNull(BarymetryLogic.parseGirth("   "))
        assertNull(BarymetryLogic.parseGirth("NaN"))
        assertNull(BarymetryLogic.parseGirth("Infinity"))
        assertNull(BarymetryLogic.parseGirth("1e999"))
        assertNull(BarymetryLogic.parseGirth("5f"))
        assertNull(BarymetryLogic.parseGirth("0x1p3"))
        assertNull(BarymetryLogic.parseGirth("-3"))
        assertNull(BarymetryLogic.parseGirth("0"))
    }

    @Test
    fun parseMeasuredWeight_sameStrictRules() {
        assertEquals(45.7, BarymetryLogic.parseMeasuredWeight("45,7")!!, 1e-9)
        assertNull(BarymetryLogic.parseMeasuredWeight("NaN"))
        assertNull(BarymetryLogic.parseMeasuredWeight("-45"))
    }

    @Test
    fun roundForRecord_tenthOfKg() {
        assertEquals(30.8, BarymetryLogic.roundForRecord(30.761), 1e-9)
        assertEquals(30.7, BarymetryLogic.roundForRecord(30.749), 1e-9)
        assertEquals(45.0, BarymetryLogic.roundForRecord(45.0), 1e-9)
    }

    @Test
    fun roundForRecord_invalidInput_passThrough() {
        assertEquals(0.0, BarymetryLogic.roundForRecord(0.0), 1e-9)
        assertEquals(-1.0, BarymetryLogic.roundForRecord(-1.0), 1e-9)
        assertEquals(Double.NaN, BarymetryLogic.roundForRecord(Double.NaN), 0.0)
    }

    @Test
    fun weightText_localeIndependent_oneDecimal() {
        assertEquals("30.8", BarymetryLogic.weightText(30.761))
        assertEquals("45.0", BarymetryLogic.weightText(45.0))
    }
}