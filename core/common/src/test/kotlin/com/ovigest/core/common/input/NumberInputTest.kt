package com.ovigest.core.common.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Verrouillage de l'anomalie critique « saisie non finie ». */
class NumberInputTest {

    @Test
    fun decimal_acceptsCommaGroupingAndEdgeForms() {
        assertEquals(12.5, NumberInput.decimal("12,5")!!, 1e-9)
        assertEquals(1234.5, NumberInput.decimal("1 234,5")!!, 1e-9)
        assertEquals(1234.5, NumberInput.decimal("1\u00A0234,5")!!, 1e-9)
        assertEquals(0.5, NumberInput.decimal(".5")!!, 1e-9)
        assertEquals(5.0, NumberInput.decimal("5.")!!, 1e-9)
        assertEquals(5.0, NumberInput.decimal("  5  ")!!, 1e-9)
        assertEquals(1000.0, NumberInput.decimal("1E3")!!, 1e-9)
    }

    @Test
    fun decimal_rejectsNonFiniteAndJavaLiterals() {
        assertNull(NumberInput.decimal("NaN"))
        assertNull(NumberInput.decimal("Infinity"))
        assertNull(NumberInput.decimal("-Infinity"))
        assertNull(NumberInput.decimal("1e999"))   // dépassement -> infini
        assertNull(NumberInput.decimal("1e9999"))  // exposant trop long
        assertNull(NumberInput.decimal("5f"))
        assertNull(NumberInput.decimal("5d"))
        assertNull(NumberInput.decimal("0x1p3"))
        assertNull(NumberInput.decimal(""))
        assertNull(NumberInput.decimal("   "))
        assertNull(NumberInput.decimal(null))
        assertNull(NumberInput.decimal("abc"))
    }

    @Test
    fun positive_rejectsZeroNegativeAndNaN() {
        assertNull(NumberInput.positive("NaN"))
        assertNull(NumberInput.positive("0"))
        assertNull(NumberInput.positive("-1"))
        assertNull(NumberInput.positive("Infinity"))
        assertEquals(3.2, NumberInput.positive("3,2")!!, 1e-9)
    }

    @Test
    fun nonNegative_acceptsZero_rejectsNegativeAndNaN() {
        assertEquals(0.0, NumberInput.nonNegative("0")!!, 1e-9)
        assertNull(NumberInput.nonNegative("-5"))
        assertNull(NumberInput.nonNegative("NaN"))
        assertEquals(120.0, NumberInput.nonNegative("120")!!, 1e-9)
    }

    @Test
    fun arabicDigitsAndSeparator_areNormalized() {
        assertEquals(35.5, NumberInput.decimal("٣٥٫٥")!!, 1e-9)
        assertEquals(35.5, NumberInput.decimal("۳۵٫۵")!!, 1e-9)
        assertEquals(1234.0, NumberInput.decimal("١٬٢٣٤")!!, 1e-9)
    }

    @Test
    fun inRange_boundsAreInclusive() {
        assertEquals(3.5, NumberInput.inRange("3,5", 0.0, 5.0)!!, 1e-9)
        assertEquals(0.0, NumberInput.inRange("0", 0.0, 5.0)!!, 1e-9)
        assertEquals(5.0, NumberInput.inRange("5", 0.0, 5.0)!!, 1e-9)
        assertNull(NumberInput.inRange("5,1", 0.0, 5.0))
        assertNull(NumberInput.inRange("NaN", 0.0, 5.0))
    }
}