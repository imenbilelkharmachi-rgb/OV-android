package com.ovigest.feature.growth

import com.ovigest.core.domain.model.BodyConditionScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT G4 — tests JVM de la logique de saisie NEC (parsing, brouillon, déjà-saisi). */
class BodyConditionLogicTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private val now: Instant = Instant.parse("2026-12-16T08:00:00Z")

    private fun score(id: String, animalId: String, date: LocalDate, value: Double, created: Instant = now, deleted: Boolean = false) =
        BodyConditionScore(
            id = id, animalId = animalId, lotId = null, scoreDate = date, score = value,
            notes = null, createdAt = created, updatedAt = created, deletedAt = if (deleted) now else null,
        )

    @Test fun parseScore_acceptsCommaAndBounds() {
        assertEquals(3.25, BodyConditionLogic.parseScore("3,25")!!, 1e-9)
        assertEquals(3.25, BodyConditionLogic.parseScore(" 3.25 ")!!, 1e-9)
        assertEquals(0.0, BodyConditionLogic.parseScore("0")!!, 1e-9)
        assertEquals(5.0, BodyConditionLogic.parseScore("5")!!, 1e-9)
    }

    @Test fun parseScore_rejectsInvalid() {
        assertNull(BodyConditionLogic.parseScore(""))
        assertNull(BodyConditionLogic.parseScore("abc"))
        assertNull(BodyConditionLogic.parseScore("-0.5"))
        assertNull(BodyConditionLogic.parseScore("5.5"))
        assertNull(BodyConditionLogic.parseScore("NaN"))
        assertNull(BodyConditionLogic.parseScore("Infinity"))
    }

    @Test fun buildDraft_skipsBlank_flagsInvalid() {
        val draft = BodyConditionLogic.buildDraft(
            mapOf("A1" to "3,0", "A2" to "", "A3" to "6", "A4" to "2.75"),
        )
        assertEquals(mapOf("A1" to 3.0, "A4" to 2.75), draft.scoresByAnimal)
        assertEquals(setOf("A3"), draft.invalidAnimalIds)
    }

    @Test fun buildDraft_emptyInputs() {
        val draft = BodyConditionLogic.buildDraft(emptyMap())
        assertTrue(draft.scoresByAnimal.isEmpty())
        assertTrue(draft.invalidAnimalIds.isEmpty())
    }

    @Test fun recordedByAnimal_latestOfDay_excludesDeletedAndOtherDates() {
        val scores = listOf(
            score("s1", "A1", today, 2.5, created = now.minusSeconds(60)),
            score("s2", "A1", today, 3.0, created = now),
            score("s3", "A1", today.minusDays(1), 4.0),
            score("s4", "A2", today, 3.5, deleted = true),
            score("s5", "A3", today, 9.0),
        )
        val recorded = BodyConditionLogic.recordedByAnimal(scores, today)
        assertEquals(mapOf("A1" to 3.0), recorded)
    }
}