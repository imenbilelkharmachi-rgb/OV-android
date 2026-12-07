package com.ovigest.feature.growth

import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT G1 — feuille de pesée : parsing, déjà-saisi, brouillon. :feature:growth:testDebugUnitTest */
class GrowthSessionLogicTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 12, 1)

    private fun weighing(
        id: String, animal: String?, date: LocalDate, kg: Double,
        lot: String? = null, deleted: Boolean = false,
    ) = Weighing(id, animal, lot, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, if (deleted) e else null)

    @Test fun parseWeight_commaOrPoint_positiveFiniteOnly() {
        assertEquals(32.5, GrowthSessionLogic.parseWeight("32,5")!!, 1e-9)
        assertEquals(32.5, GrowthSessionLogic.parseWeight(" 32.5 ")!!, 1e-9)
        assertNull(GrowthSessionLogic.parseWeight("0"))
        assertNull(GrowthSessionLogic.parseWeight("-1"))
        assertNull(GrowthSessionLogic.parseWeight("abc"))
        assertNull(GrowthSessionLogic.parseWeight(""))
        assertNull(GrowthSessionLogic.parseWeight("NaN"))
        assertNull(GrowthSessionLogic.parseWeight("Infinity"))
    }

    @Test fun recordedByAnimal_lastOfDay_onlySameDate_activeIndividualRows() {
        val weighings = listOf(
            weighing("w1", "a1", today, 30.0),
            weighing("w2", "a1", today, 31.0),                 // même jour : dernière retenue
            weighing("w3", "a2", today.minusDays(1), 28.0),    // autre jour : exclue
            weighing("w4", "a3", today, 25.0, deleted = true), // supprimée : exclue
            weighing("w5", null, today, 90.0, lot = "lot1"),   // pesée collective sans animal : exclue
        )
        val recorded = GrowthSessionLogic.recordedByAnimal(weighings, today)
        assertEquals(31.0, recorded["a1"]!!, 1e-9)
        assertNull(recorded["a2"])
        assertNull(recorded["a3"])
        assertEquals(1, recorded.size)
    }

    @Test fun buildDraft_blankSkipped_invalidFlagged_validParsed() {
        val draft = GrowthSessionLogic.buildDraft(
            mapOf("a1" to "32,5", "a2" to "", "a3" to "abc", "a4" to "0", "a5" to "28"),
        )
        assertEquals(mapOf("a1" to 32.5, "a5" to 28.0), draft.weightsByAnimal)
        assertEquals(setOf("a3", "a4"), draft.invalidAnimalIds)
    }

    @Test fun buildDraft_allBlank_isEmpty() {
        val draft = GrowthSessionLogic.buildDraft(mapOf("a1" to " ", "a2" to ""))
        assertTrue(draft.weightsByAnimal.isEmpty())
        assertTrue(draft.invalidAnimalIds.isEmpty())
    }
}