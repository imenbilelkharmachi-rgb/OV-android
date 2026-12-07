package com.ovigest.feature.production

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT FINAL — règles de la feuille de traite (éligibilité, anti-doublon par session, parsing).
 * Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class MilkingSessionLogicTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        status: PhysiologicalStatus = PhysiologicalStatus.LACTATING,
        life: LifeStatus = LifeStatus.ALIVE,
        deleted: Boolean = false,
    ) = Animal(
        id = id, internalCode = id, sex = sex, physiologicalStatus = status, lifeStatus = life,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun milk(
        id: String, ewe: String, date: LocalDate, liters: Double,
        session: MilkSession?, deleted: Boolean = false,
    ) = MilkRecord(id, ewe, date, liters, null, null, null, null, e, e, if (deleted) e else null, session)

    @Test fun eligible_lactatingAliveFemalesOnly_sortedByCode() {
        val eligible = MilkingSessionLogic.eligibleEwes(
            listOf(
                animal("B02"), animal("B01"),
                animal("ram", sex = Sex.MALE),
                animal("dry", status = PhysiologicalStatus.DRY),
                animal("pregnant", status = PhysiologicalStatus.PREGNANT),
                animal("dead", life = LifeStatus.DEAD),
                animal("del", deleted = true),
            ),
        )
        assertEquals(listOf("B01", "B02"), eligible.map { it.id })
    }

    @Test fun eligible_empty_isEmpty() {
        assertTrue(MilkingSessionLogic.eligibleEwes(emptyList()).isEmpty())
    }

    @Test fun recordedByEwe_sumsSameDayAndSameSession_only() {
        val records = listOf(
            milk("a", "m1", today, 1.0, MilkSession.MORNING),
            milk("b", "m1", today, 0.5, MilkSession.MORNING),
            milk("c", "m1", today, 9.0, MilkSession.EVENING), // autre session : exclue
            milk("d", "m1", today.minusDays(1), 9.0, MilkSession.MORNING), // autre jour : exclu
            milk("e", "m2", today, 2.0, MilkSession.MORNING, deleted = true),
            milk("f", "m3", today, 3.0, null), // session non précisée : exclue
        )
        val morning = MilkingSessionLogic.recordedByEwe(records, today, MilkSession.MORNING)
        assertEquals(1.5, morning["m1"]!!, 1e-9)
        assertNull(morning["m2"])
        assertNull(morning["m3"])
    }

    @Test fun recordedByEwe_eveningIsIndependentFromMorning() {
        val records = listOf(
            milk("a", "m1", today, 1.0, MilkSession.MORNING),
            milk("b", "m1", today, 0.7, MilkSession.EVENING),
        )
        assertEquals(0.7, MilkingSessionLogic.recordedByEwe(records, today, MilkSession.EVENING)["m1"]!!, 1e-9)
        assertEquals(1.0, MilkingSessionLogic.recordedByEwe(records, today, MilkSession.MORNING)["m1"]!!, 1e-9)
    }

    @Test fun parseLiters_commaOrPoint_positiveOnly() {
        assertEquals(1.25, MilkingSessionLogic.parseLiters("1,25")!!, 1e-9)
        assertEquals(1.25, MilkingSessionLogic.parseLiters(" 1.25 ")!!, 1e-9)
        assertNull(MilkingSessionLogic.parseLiters("0"))
        assertNull(MilkingSessionLogic.parseLiters("-1"))
        assertNull(MilkingSessionLogic.parseLiters("abc"))
        assertNull(MilkingSessionLogic.parseLiters(""))
    }

    @Test fun parsePct_blankIsNull_rangeChecked() {
        assertNull(MilkingSessionLogic.parsePct(""))
        assertEquals(7.0, MilkingSessionLogic.parsePct("7,0")!!, 1e-9)
        assertEquals(0.0, MilkingSessionLogic.parsePct("0")!!, 1e-9)
        assertEquals(100.0, MilkingSessionLogic.parsePct("100")!!, 1e-9)
        assertNull(MilkingSessionLogic.parsePct("101"))
        assertNull(MilkingSessionLogic.parsePct("-0,5"))
    }

    @Test fun parseBonus_zeroAllowed_negativeRejected() {
        assertNull(MilkingSessionLogic.parseBonus(""))
        assertEquals(0.0, MilkingSessionLogic.parseBonus("0")!!, 1e-9)
        assertEquals(0.05, MilkingSessionLogic.parseBonus("0,05")!!, 1e-9)
        assertNull(MilkingSessionLogic.parseBonus("-0,05"))
    }

    @Test fun buildDraft_blankSkipped_invalidFlagged_validParsed() {
        val draft = MilkingSessionLogic.buildDraft(
            mapOf("m1" to "1,5", "m2" to "", "m3" to "abc", "m4" to "0"),
        )
        assertEquals(mapOf("m1" to 1.5), draft.litersByEwe)
        assertEquals(setOf("m3", "m4"), draft.invalidEweIds)
    }

    @Test fun buildDraft_allBlank_isEmpty() {
        val draft = MilkingSessionLogic.buildDraft(mapOf("m1" to " ", "m2" to ""))
        assertTrue(draft.litersByEwe.isEmpty())
        assertTrue(draft.invalidEweIds.isEmpty())
    }
}