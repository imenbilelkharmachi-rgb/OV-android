package com.ovigest.core.copilot

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** LOT COPILOT TRANSVERSAL — round-trip JSON de l'état persisté (contrat DataStore). */
class CopilotModelsTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun persistedStateRoundTrip() {
        val decision = CopilotDecision(
            trackingKey = "VACCINE_OVERDUE:IMMEDIATE:-:a1",
            kindName = "VACCINE_OVERDUE", horizonName = "IMMEDIATE", priorityName = "HIGH",
            domainName = "HEALTH", evidenceName = "ESTABLISHED",
            status = CopilotDecisionStatus.PLANNED, updatedAtEpochMillis = 123L,
            dueDateEpochDay = 20000L, snoozeUntilEpochDay = null, reason = null,
            planId = "p1", occurrenceId = "o1", animalIds = listOf("a1"), lotId = null,
            params = mapOf("count" to "1"),
        )
        val state = CopilotPersistedState(
            autoPopupEnabled = false, reminderEnabled = true, reminderHour = 9,
            baselineInitialized = true, lastPopupDismissAtEpochMillis = 42L,
            seenKeys = listOf("k1", "k2"),
            decisions = mapOf(decision.trackingKey to decision),
            history = listOf(
                CopilotHistoryEntry(
                    atEpochMillis = 123L, trackingKey = decision.trackingKey, kindName = decision.kindName,
                    action = CopilotHistoryAction.PLANNED, params = mapOf("count" to "1"),
                ),
            ),
        )
        val encoded = json.encodeToString(state)
        val decoded = json.decodeFromString<CopilotPersistedState>(encoded)
        assertEquals(state, decoded)
    }

    @Test
    fun unknownFieldsAreIgnoredForForwardCompatibility() {
        val raw = """{"autoPopupEnabled":true,"futureField":123}"""
        val decoded = json.decodeFromString<CopilotPersistedState>(raw)
        assertEquals(CopilotPersistedState().autoPopupEnabled, decoded.autoPopupEnabled)
        assertEquals(7, decoded.reminderHour)
    }
}