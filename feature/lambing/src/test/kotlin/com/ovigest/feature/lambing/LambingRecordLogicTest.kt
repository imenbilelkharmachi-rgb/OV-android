package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.BirthType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Lot 1 — règles pures de la chaîne paternelle. ./gradlew :feature:lambing:testDebugUnitTest */
class LambingRecordLogicTest {

    private val e = Instant.EPOCH
    private val date = LocalDate.of(2026, 11, 30)

    private fun mating(id: String, matingDate: LocalDate, expected: LocalDate? = null, deleted: Boolean = false) =
        Mating(id, null, "ewe", "ram", MatingMethod.CONTROLLED, matingDate, expected, null, e, e, if (deleted) e else null)

    private fun kindling(id: String, kindlingDate: LocalDate, matingId: String? = null, deleted: Boolean = false) =
        Kindling(
            id, "ewe", null, matingId, kindlingDate, KindlingEase.NORMAL, BirthType.SINGLE,
            1, 0, 0, null, e, e, if (deleted) e else null,
        )

    private fun mother(category: AnimalCategory) =
        Animal(id = "ewe", internalCode = "E1", category = category, createdAt = e, updatedAt = e)

    @Test fun candidates_excludeConsumedDeletedAndFuture() {
        val matings = listOf(
            mating("m1", date.minusDays(150)),
            mating("m2", date.minusDays(160)),
            mating("m3", date.minusDays(140), deleted = true),
            mating("m4", date.plusDays(1)),
        )
        val kindlings = listOf(kindling("k", date.minusDays(300), matingId = "m2"))
        val candidates = LambingRecordLogic.candidateMatings(matings, kindlings, date)
        assertEquals(listOf("m1"), candidates.map { it.id })
    }

    @Test fun candidates_sortedByMatingDateDesc() {
        val matings = listOf(mating("old", date.minusDays(200)), mating("recent", date.minusDays(150)))
        assertEquals(
            listOf("recent", "old"),
            LambingRecordLogic.candidateMatings(matings, emptyList(), date).map { it.id },
        )
    }

    @Test fun suggestion_prefersClosestExpectedDate() {
        val candidates = listOf(
            mating("far", date.minusDays(170), expected = date.minusDays(20)),
            mating("close", date.minusDays(150), expected = date.plusDays(2)),
        )
        assertEquals("close", LambingRecordLogic.suggestMating(candidates, date))
    }

    @Test fun suggestion_empty_null() {
        assertNull(LambingRecordLogic.suggestMating(emptyList(), date))
    }

    @Test fun warning_youngMother() {
        val warnings = LambingRecordLogic.warnings(mother(AnimalCategory.EWE_LAMB), emptyList(), date, null)
        assertTrue(warnings.contains(RecordWarning.YOUNG_MOTHER))
    }

    @Test fun warning_shortInterval() {
        val kindlings = listOf(kindling("k", date.minusDays(200)))
        val warnings = LambingRecordLogic.warnings(mother(AnimalCategory.BREEDING_EWE), kindlings, date, null)
        assertTrue(warnings.contains(RecordWarning.SHORT_INTERVAL))
    }

    @Test fun noWarning_normalInterval() {
        val kindlings = listOf(kindling("k", date.minusDays(300)))
        val warnings = LambingRecordLogic.warnings(mother(AnimalCategory.BREEDING_EWE), kindlings, date, null)
        assertTrue(warnings.isEmpty())
    }

    @Test fun warning_gestationGap() {
        val mating = mating("m", date.minusDays(150), expected = date.minusDays(12))
        val warnings = LambingRecordLogic.warnings(mother(AnimalCategory.BREEDING_EWE), emptyList(), date, mating)
        assertTrue(warnings.contains(RecordWarning.GESTATION_GAP))
    }

    @Test fun noWarning_gestationWithinTolerance() {
        val mating = mating("m", date.minusDays(150), expected = date.plusDays(5))
        val warnings = LambingRecordLogic.warnings(mother(AnimalCategory.BREEDING_EWE), emptyList(), date, mating)
        assertTrue(warnings.isEmpty())
    }
}