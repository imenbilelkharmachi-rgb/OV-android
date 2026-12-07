package com.ovigest.feature.production

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT FINAL — tarissement : 30 j avant la mise bas PRÉVUE (conseil sourcé production.dry_off),
 * fenêtre 45 j, uniquement des brebis encore en lactation avec diagnostic positif réel.
 * Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class DryOffLogicTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun ewe(
        id: String,
        status: PhysiologicalStatus = PhysiologicalStatus.LACTATING,
        sex: Sex = Sex.FEMALE,
        life: LifeStatus = LifeStatus.ALIVE,
        deleted: Boolean = false,
    ) = Animal(
        id = id, internalCode = id, sex = sex, physiologicalStatus = status, lifeStatus = life,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun check(
        id: String, animalId: String, expected: LocalDate?,
        result: PregnancyResult = PregnancyResult.DOUBLE, deleted: Boolean = false,
    ) = PregnancyCheck(
        id, animalId, null, today.minusDays(60), result, null, expected, null, e, e, if (deleted) e else null,
    )

    @Test fun constants_areSourced() {
        assertEquals(30L, DryOffLogic.DRY_OFF_DAYS_BEFORE_KINDLING)
        assertEquals(45L, DryOffLogic.HORIZON_DAYS)
    }

    @Test fun candidate_lactatingWithPositiveCheck_dryOff30DaysBefore() {
        val expected = today.plusDays(40)
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")), listOf(check("c1", "m1", expected)), today,
        )
        assertEquals(1, candidates.size)
        val c = candidates.first()
        assertEquals("m1", c.animalId)
        assertEquals(expected, c.expectedKindlingDate)
        assertEquals(expected.minusDays(30), c.dryOffDate)
        assertEquals(10L, c.daysUntilDryOff)
        assertTrue(!c.overdue)
    }

    @Test fun candidate_overdue_whenDryOffDateAlreadyPassed() {
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")), listOf(check("c1", "m1", today.plusDays(10))), today,
        )
        assertEquals(1, candidates.size)
        assertTrue(candidates.first().overdue)
        assertEquals(-20L, candidates.first().daysUntilDryOff)
    }

    @Test fun candidate_alreadyDryOrNotLactating_isExcluded() {
        val expected = today.plusDays(40)
        val candidates = DryOffLogic.candidates(
            listOf(
                ewe("dry", status = PhysiologicalStatus.DRY),
                ewe("pregnant", status = PhysiologicalStatus.PREGNANT),
                ewe("ram", sex = Sex.MALE),
                ewe("dead", life = LifeStatus.DEAD),
                ewe("del", deleted = true),
            ),
            listOf(
                check("c1", "dry", expected), check("c2", "pregnant", expected),
                check("c3", "ram", expected), check("c4", "dead", expected), check("c5", "del", expected),
            ),
            today,
        )
        assertTrue(candidates.isEmpty())
    }

    @Test fun candidate_negativeUnknownOrDeletedCheck_isExcluded() {
        val expected = today.plusDays(40)
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")),
            listOf(
                check("c1", "m1", expected, result = PregnancyResult.NEGATIVE),
                check("c2", "m1", expected, result = PregnancyResult.UNKNOWN),
                check("c3", "m1", expected, deleted = true),
            ),
            today,
        )
        assertTrue(candidates.isEmpty())
    }

    @Test fun candidate_noExpectedDate_orPastExpected_isExcluded() {
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")),
            listOf(check("c1", "m1", null), check("c2", "m1", today), check("c3", "m1", today.minusDays(5))),
            today,
        )
        assertTrue(candidates.isEmpty())
    }

    @Test fun candidate_beyondHorizon_isExcluded() {
        // Mise bas dans 100 j → tarissement dans 70 j > fenêtre 45 j.
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")), listOf(check("c1", "m1", today.plusDays(100))), today,
        )
        assertTrue(candidates.isEmpty())
    }

    @Test fun candidate_exactlyAtHorizon_isIncluded() {
        // Tarissement dans 45 j pile → mise bas dans 75 j.
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")), listOf(check("c1", "m1", today.plusDays(75))), today,
        )
        assertEquals(1, candidates.size)
        assertEquals(45L, candidates.first().daysUntilDryOff)
    }

    @Test fun candidate_multipleChecks_keepsNearestKindling() {
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1")),
            listOf(check("far", "m1", today.plusDays(70)), check("near", "m1", today.plusDays(35))),
            today,
        )
        assertEquals(1, candidates.size)
        assertEquals(today.plusDays(35), candidates.first().expectedKindlingDate)
    }

    @Test fun candidates_sortedByDryOffDate() {
        val candidates = DryOffLogic.candidates(
            listOf(ewe("m1"), ewe("m2"), ewe("m3")),
            listOf(
                check("c1", "m1", today.plusDays(60)),
                check("c2", "m2", today.plusDays(15)),
                check("c3", "m3", today.plusDays(40)),
            ),
            today,
        )
        assertEquals(listOf("m2", "m3", "m1"), candidates.map { it.animalId })
        assertEquals(candidates.map { it.dryOffDate }, candidates.map { it.dryOffDate }.sorted())
    }

    @Test fun emptyInputs_returnEmpty() {
        assertTrue(DryOffLogic.candidates(emptyList(), emptyList(), today).isEmpty())
        assertTrue(DryOffLogic.candidates(listOf(ewe("m1")), emptyList(), today).isEmpty())
    }
}