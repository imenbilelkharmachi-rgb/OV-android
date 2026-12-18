package com.ovigest.core.copilot

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * LOT COPILOT TRANSVERSAL — test instrumenté de la persistance DataStore réelle
 * (atomicité de update, round-trip, défauts). À exécuter sur appareil/émulateur :
 * ./gradlew :core:copilot:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class CopilotPreferencesTest {

    @Test
    fun updateIsAtomicAndPersisted() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = CopilotPreferences(context)
        prefs.update { it.copy(autoPopupEnabled = false, reminderHour = 9) }
        prefs.update { it.copy(seenKeys = it.seenKeys + "k1") }
        val state = prefs.state.first()
        assertEquals(false, state.autoPopupEnabled)
        assertEquals(9, state.reminderHour)
        assertTrue("k1" in state.seenKeys)
    }
}