package com.ovigest.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Noyau pur des Réglages : normalisation, validation, règle de changement de devise. */
class SettingsLogicTest {

    @Test fun normalizeFarmName_trimsEdges() {
        assertEquals("Ferme El Fellah", SettingsLogic.normalizeFarmName("  Ferme El Fellah  "))
        assertEquals("", SettingsLogic.normalizeFarmName("   "))
    }

    @Test fun ownerOrNull_blankIsNull_trimmedOtherwise() {
        assertNull(SettingsLogic.ownerOrNull(""))
        assertNull(SettingsLogic.ownerOrNull("   "))
        assertEquals("Ali", SettingsLogic.ownerOrNull("  Ali  "))
    }

    @Test fun farmNameErrorKey_stableKeyOnlyWhenBlank() {
        assertEquals("error_farm_name_required", SettingsLogic.farmNameErrorKey(""))
        assertEquals("error_farm_name_required", SettingsLogic.farmNameErrorKey("  "))
        assertNull(SettingsLogic.farmNameErrorKey("Ferme"))
        assertNull(SettingsLogic.farmNameErrorKey("  Ferme  "))
    }

    @Test fun isCurrencyChange_exactCodeComparison() {
        assertFalse(SettingsLogic.isCurrencyChange("TND", "TND"))
        assertTrue(SettingsLogic.isCurrencyChange("TND", "EUR"))
        assertTrue(SettingsLogic.isCurrencyChange("DZD", "MAD"))
    }

    @Test fun decimalsOf_catalogValues_andUnknownNull() {
        assertEquals(3, SettingsLogic.decimalsOf("TND"))
        assertEquals(2, SettingsLogic.decimalsOf("DZD"))
        assertEquals(2, SettingsLogic.decimalsOf("MAD"))
        assertEquals(2, SettingsLogic.decimalsOf("EUR"))
        assertEquals(2, SettingsLogic.decimalsOf("USD"))
        assertNull(SettingsLogic.decimalsOf("XXX"))
    }
}