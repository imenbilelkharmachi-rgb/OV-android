package com.ovigest.feature.production

import com.ovigest.core.domain.model.AlertSeverity
import com.ovigest.core.domain.model.Animal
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
 * LOT PILOTAGE LAITIER — exactitude de la vigilance traite (détection pure des chutes).
 * Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class MilkWatchLogicTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun ewe(id: String, status: PhysiologicalStatus = PhysiologicalStatus.LACTATING) =
        Animal(
            id = id, internalCode = id, sex = Sex.FEMALE,
            physiologicalStatus = status, createdAt = e, updatedAt = e,
        )

    private fun milk(
        id: String, eweId: String, date: LocalDate, liters: Double,
        session: MilkSession? = MilkSession.SINGLE, deleted: Boolean = false,
    ) = MilkRecord(id, eweId, date, liters, null, null, null, null, e, e, if (deleted) e else null, session)

    private fun baseline(eweId: String, liters: Double = 1.0, session: MilkSession? = MilkSession.SINGLE) = listOf(
        milk("b1", eweId, today.minusDays(3), liters, session),
        milk("b2", eweId, today.minusDays(2), liters, session),
        milk("b3", eweId, today.minusDays(1), liters, session),
    )

    @Test fun drop25Percent_isWarning() {
        val records = baseline("m") + milk("last", "m", today, 0.75)
        val signal = MilkWatchLogic.detectForEwe("m", records, today)!!
        assertEquals(25.0, signal.dropPercent, 1e-9)
        assertEquals(AlertSeverity.WARNING, signal.severity)
        assertEquals(1.0, signal.baselineLiters, 1e-9)
        assertEquals(3, signal.baselineDays)
        assertEquals(today, signal.lastDate)
        assertEquals(0.75, signal.lastLiters, 1e-9)
    }

    @Test fun drop50Percent_isCritical() {
        val records = baseline("m") + milk("last", "m", today, 0.5)
        val signal = MilkWatchLogic.detectForEwe("m", records, today)!!
        assertEquals(50.0, signal.dropPercent, 1e-9)
        assertEquals(AlertSeverity.CRITICAL, signal.severity)
    }

    @Test fun dropBelowThreshold_isNull() {
        val records = baseline("m") + milk("last", "m", today, 0.9)
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
    }

    @Test fun differentSessionSignature_isNeverCompared() {
        // Référence : journées complètes (matin + soir). Dernier jour : matin seul → pas de comparaison.
        val full = listOf(
            milk("f1a", "m", today.minusDays(3), 1.0, MilkSession.MORNING),
            milk("f1b", "m", today.minusDays(3), 1.0, MilkSession.EVENING),
            milk("f2a", "m", today.minusDays(2), 1.0, MilkSession.MORNING),
            milk("f2b", "m", today.minusDays(2), 1.0, MilkSession.EVENING),
            milk("f3a", "m", today.minusDays(1), 1.0, MilkSession.MORNING),
            milk("f3b", "m", today.minusDays(1), 1.0, MilkSession.EVENING),
        )
        val lastMorningOnly = milk("last", "m", today, 0.8, MilkSession.MORNING)
        assertNull(MilkWatchLogic.detectForEwe("m", full + lastMorningOnly, today))
    }

    @Test fun sameFullDaySignature_sumsSessionsAndDetects() {
        val full = listOf(
            milk("f1a", "m", today.minusDays(2), 0.6, MilkSession.MORNING),
            milk("f1b", "m", today.minusDays(2), 0.4, MilkSession.EVENING),
            milk("f2a", "m", today.minusDays(1), 0.6, MilkSession.MORNING),
            milk("f2b", "m", today.minusDays(1), 0.4, MilkSession.EVENING),
        )
        val last = listOf(
            milk("la", "m", today, 0.4, MilkSession.MORNING),
            milk("lb", "m", today, 0.35, MilkSession.EVENING),
        )
        val signal = MilkWatchLogic.detectForEwe("m", full + last, today)!!
        assertEquals(25.0, signal.dropPercent, 1e-9) // 0.75 vs 1.0
        assertEquals(2, signal.baselineDays)
    }

    @Test fun lessThanTwoBaselineDays_isNull() {
        val records = listOf(
            milk("b1", "m", today.minusDays(1), 1.0),
            milk("last", "m", today, 0.5),
        )
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
    }

    @Test fun staleLastRecord_isNull() {
        val records = baseline("m") + milk("last", "m", today.minusDays(5), 0.5)
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
    }

    @Test fun baselineOutside14DayWindow_isNull() {
        val records = listOf(
            milk("old1", "m", today.minusDays(40), 1.0),
            milk("old2", "m", today.minusDays(39), 1.0),
            milk("last", "m", today, 0.5),
        )
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
    }

    @Test fun tinyBaselineVolume_isNull() {
        val records = baseline("m", liters = 0.1) + milk("last", "m", today, 0.05)
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
    }

    @Test fun deletedAndInvalidRecords_areExcluded() {
        val records = listOf(
            milk("b1", "m", today.minusDays(2), 1.0, deleted = true),
            milk("b2", "m", today.minusDays(1), 1.0, deleted = true),
            milk("last", "m", today, 0.5),
        )
        assertNull(MilkWatchLogic.detectForEwe("m", records, today))
        assertNull(MilkWatchLogic.detectForEwe("m", emptyList(), today))
    }

    @Test fun recovery_afterNewNormalRecord_isNull() {
        val dropped = baseline("m") + milk("last", "m", today, 0.5)
        assertEquals(AlertSeverity.CRITICAL, MilkWatchLogic.detectForEwe("m", dropped, today)!!.severity)
        // Nouvelle traite normale le lendemain : la chute n'est plus le dernier jour → plus de signal.
        val tomorrow = today.plusDays(1)
        val recovered = dropped + milk("new", "m", tomorrow, 1.0)
        assertNull(MilkWatchLogic.detectForEwe("m", recovered, tomorrow))
    }

    @Test fun detect_onlyLactatingEwes_worstFirst() {
        val animals = listOf(
            ewe("a"),
            ewe("b"),
            ewe("dry", PhysiologicalStatus.DRY),
        )
        val records = baseline("a") + milk("la", "a", today, 0.75) + // −25 %
            baseline("b") + milk("lb", "b", today, 0.5) + // −50 %
            baseline("dry") + milk("ld", "dry", today, 0.5)
        val signals = MilkWatchLogic.detect(animals, records, today)
        assertEquals(listOf("b", "a"), signals.map { it.animalId })
        assertTrue(signals.all { it.animalId != "dry" })
    }

    @Test fun baselineUsesOnlyLastThreeSameSignatureDays() {
        val records = listOf(
            milk("b0", "m", today.minusDays(4), 10.0), // ancien jour fort : hors des 3 retenus
            milk("b1", "m", today.minusDays(3), 1.0),
            milk("b2", "m", today.minusDays(2), 1.0),
            milk("b3", "m", today.minusDays(1), 1.0),
            milk("last", "m", today, 0.5),
        )
        val signal = MilkWatchLogic.detectForEwe("m", records, today)!!
        assertEquals(3, signal.baselineDays)
        assertEquals(1.0, signal.baselineLiters, 1e-9)
        assertEquals(50.0, signal.dropPercent, 1e-9)
    }
}