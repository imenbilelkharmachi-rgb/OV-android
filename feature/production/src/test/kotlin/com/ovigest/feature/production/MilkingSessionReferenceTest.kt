package com.ovigest.feature.production

import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT PILOTAGE LAITIER — référence de saisie de la feuille de traite (dernière séance réelle).
 * Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class MilkingSessionReferenceTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun milk(
        id: String, ewe: String, date: LocalDate, liters: Double,
        session: MilkSession?, deleted: Boolean = false,
    ) = MilkRecord(id, ewe, date, liters, null, null, null, null, e, e, if (deleted) e else null, session)

    @Test fun previousByEwe_lastSameSessionDayBeforeCurrent_sumsThatDay() {
        val records = listOf(
            milk("old", "m", today.minusDays(3), 0.9, MilkSession.MORNING),
            milk("lastA", "m", today.minusDays(1), 0.6, MilkSession.MORNING),
            milk("lastB", "m", today.minusDays(1), 0.4, MilkSession.MORNING), // même jour : cumul
            milk("evening", "m", today.minusDays(1), 2.0, MilkSession.EVENING), // autre session : ignorée
            milk("sameDay", "m", today, 5.0, MilkSession.MORNING), // jour courant : exclu
            milk("deleted", "m", today.minusDays(1), 9.0, MilkSession.MORNING, deleted = true),
        )
        val refs = MilkingSessionLogic.previousByEwe(records, MilkSession.MORNING, today)
        val ref = refs["m"]!!
        assertEquals(today.minusDays(1), ref.date)
        assertEquals(1.0, ref.liters, 1e-9)
    }

    @Test fun previousByEwe_legacyNullSession_neverMatches() {
        val records = listOf(milk("legacy", "m", today.minusDays(1), 1.0, null))
        assertTrue(MilkingSessionLogic.previousByEwe(records, MilkSession.MORNING, today).isEmpty())
        assertTrue(MilkingSessionLogic.previousByEwe(records, MilkSession.SINGLE, today).isEmpty())
    }

    @Test fun previousByEwe_noMatchingRecord_isAbsent() {
        val records = listOf(milk("e", "m", today.minusDays(1), 1.0, MilkSession.EVENING))
        assertNull(MilkingSessionLogic.previousByEwe(records, MilkSession.MORNING, today)["m"])
        assertTrue(MilkingSessionLogic.previousByEwe(emptyList(), MilkSession.MORNING, today).isEmpty())
    }

    @Test fun previousByEwe_multipleEwes_eachGetsOwnReference() {
        val records = listOf(
            milk("a1", "a", today.minusDays(2), 1.2, MilkSession.SINGLE),
            milk("b1", "b", today.minusDays(4), 0.8, MilkSession.SINGLE),
            milk("b2", "b", today.minusDays(1), 0.7, MilkSession.SINGLE),
        )
        val refs = MilkingSessionLogic.previousByEwe(records, MilkSession.SINGLE, today)
        assertEquals(today.minusDays(2), refs["a"]!!.date)
        assertEquals(1.2, refs["a"]!!.liters, 1e-9)
        assertEquals(today.minusDays(1), refs["b"]!!.date)
        assertEquals(0.7, refs["b"]!!.liters, 1e-9)
    }
}