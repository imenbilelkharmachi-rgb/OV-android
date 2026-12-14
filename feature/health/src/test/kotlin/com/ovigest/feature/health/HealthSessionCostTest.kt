package com.ovigest.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LOT H4 — tests JVM du parsing pur du coût de session.
 * Garanties NF-1 : fini, >= 0, virgule décimale, vide = null (jamais un montant inventé).
 */
class HealthSessionCostTest {

    @Test
    fun blank_means_no_cost() {
        assertNull(HealthSessionCost.parseOptionalCost(""))
        assertNull(HealthSessionCost.parseOptionalCost("   "))
        assertFalse(HealthSessionCost.isInvalid(""))
        assertFalse(HealthSessionCost.isInvalid("   "))
    }

    @Test
    fun comma_decimal_accepted() {
        assertEquals(12.5, HealthSessionCost.parseOptionalCost("12,5")!!, 0.0)
    }

    @Test
    fun dot_decimal_accepted() {
        assertEquals(12.5, HealthSessionCost.parseOptionalCost("12.5")!!, 0.0)
    }

    @Test
    fun surrounding_whitespace_trimmed() {
        assertEquals(3.0, HealthSessionCost.parseOptionalCost(" 3 ")!!, 0.0)
    }

    @Test
    fun zero_is_valid_but_not_invalid_flag() {
        assertEquals(0.0, HealthSessionCost.parseOptionalCost("0")!!, 0.0)
        assertFalse(HealthSessionCost.isInvalid("0"))
    }

    @Test
    fun negative_rejected() {
        assertNull(HealthSessionCost.parseOptionalCost("-1"))
        assertTrue(HealthSessionCost.isInvalid("-1"))
    }

    @Test
    fun garbage_rejected() {
        assertNull(HealthSessionCost.parseOptionalCost("abc"))
        assertTrue(HealthSessionCost.isInvalid("abc"))
    }

    @Test
    fun nan_rejected() {
        // Kotlin parse "NaN" en Double.NaN : le garde isFinite est indispensable.
        assertNull(HealthSessionCost.parseOptionalCost("NaN"))
        assertTrue(HealthSessionCost.isInvalid("NaN"))
    }

    @Test
    fun infinity_rejected() {
        assertNull(HealthSessionCost.parseOptionalCost("Infinity"))
        assertTrue(HealthSessionCost.isInvalid("Infinity"))
    }
}