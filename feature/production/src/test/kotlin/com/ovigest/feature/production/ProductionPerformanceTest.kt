package com.ovigest.feature.production

import com.ovigest.core.domain.model.BirthType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT PILOTAGE LAITIER — classement des brebis, repérage faible production, bilan lait,
 * persistance et jour du pic. Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class ProductionPerformanceTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun milk(
        id: String, ewe: String, date: LocalDate, liters: Double,
        deleted: Boolean = false, session: MilkSession? = null,
    ) = MilkRecord(id, ewe, date, liters, null, null, null, null, e, e, if (deleted) e else null, session)

    private fun kindling(id: String, mother: String, date: LocalDate) =
        Kindling(
            id, mother, null, null, date, KindlingEase.NORMAL, BirthType.SINGLE,
            1, 0, 0, null, e, e, null,
        )

    private fun delivery(id: String, liters: Double, amount: Double, deleted: Boolean = false) =
        MilkDelivery(
            id = id, deliveryDate = today, partnerId = null, liters = liters,
            fatPct = null, proteinPct = null, basePricePerLiter = 1.0,
            fatBonusPerPoint = null, proteinBonusPerPoint = null,
            pricePerLiter = if (liters > 0) amount / liters else 1.0, amount = amount, currency = "TND",
            transactionId = null, notes = null, createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
        )

    // ---- Classement ----
    @Test fun ewePerformance_totalsDistinctDaysShareAndSort() {
        val records = listOf(
            milk("a1", "a", today.minusDays(2), 1.0),
            milk("a2", "a", today.minusDays(2), 0.5), // même jour : cumul
            milk("a3", "a", today.minusDays(1), 1.5),
            milk("a4", "a", today, 1.0),
            milk("b1", "b", today, 1.0),
            milk("del", "c", today, 9.0, deleted = true),
        )
        val rows = ProductionAnalytics.ewePerformance(records)
        assertEquals(listOf("a", "b"), rows.map { it.animalId }) // a : 4 L / 3 j = 1.33 > b : 1.0
        val a = rows.first()
        assertEquals(4.0, a.totalLiters, 1e-9)
        assertEquals(3, a.recordedDays)
        assertEquals(4.0 / 3.0, a.averagePerRecordedDayLiters, 1e-9)
        assertEquals(80.0, a.sharePercent!!, 1e-9) // 4 / 5
        assertTrue(a.qualified)
        assertFalse(rows[1].qualified) // b : 1 seul jour
        assertEquals(1.5, a.bestDay!!.liters, 1e-9)
    }

    @Test fun ewePerformance_empty_isEmpty() {
        assertTrue(ProductionAnalytics.ewePerformance(emptyList()).isEmpty())
        assertTrue(ProductionAnalytics.ewePerformance(listOf(milk("z", "a", today, 0.0))).isEmpty())
    }

    // ---- Médiane & faible production ----
    @Test fun lowProducers_belowHalfMedian_withMinSample() {
        val records = buildList {
            listOf("a", "b", "c").forEach { ewe ->
                (0..2).forEach { d -> add(milk("$ewe$d", ewe, today.minusDays(d.toLong()), 2.0)) }
            }
            (0..2).forEach { d -> add(milk("low$d", "low", today.minusDays(d.toLong()), 0.5)) }
        }
        val rows = ProductionAnalytics.ewePerformance(records)
        assertEquals(4, rows.count { it.qualified })
        assertEquals(2.0, ProductionAnalytics.qualifiedMedianAverage(rows)!!, 1e-9) // [0.5, 2, 2, 2] → (2+2)/2
        assertEquals(setOf("low"), ProductionAnalytics.lowProducerIds(rows))
    }

    @Test fun lowProducers_smallSample_isEmpty() {
        val records = buildList {
            (0..2).forEach { d -> add(milk("a$d", "a", today.minusDays(d.toLong()), 2.0)) }
            (0..2).forEach { d -> add(milk("b$d", "b", today.minusDays(d.toLong()), 0.5)) }
        }
        val rows = ProductionAnalytics.ewePerformance(records)
        assertTrue(ProductionAnalytics.lowProducerIds(rows).isEmpty()) // 2 brebis fiables < 3
    }

    @Test fun median_oddAndEvenSamples() {
        val odd = listOf(1.0, 3.0, 2.0).mapIndexed { i, v ->
            EweMilkPerformance("e$i", v, 3, v, null, null, true)
        }
        assertEquals(2.0, ProductionAnalytics.qualifiedMedianAverage(odd)!!, 1e-9)
        val even = listOf(1.0, 3.0).mapIndexed { i, v ->
            EweMilkPerformance("e$i", v, 3, v, null, null, true)
        }
        assertEquals(2.0, ProductionAnalytics.qualifiedMedianAverage(even)!!, 1e-9)
        assertNull(ProductionAnalytics.qualifiedMedianAverage(emptyList()))
    }

    // ---- Bilan lait ----
    @Test fun milkBalance_gapCoverageAndExcess() {
        val milk = listOf(milk("m1", "a", today, 60.0), milk("m2", "b", today, 40.0))
        val deliveries = listOf(delivery("d1", 80.0, 96.0))
        val balance = ProductionAnalytics.milkBalance(milk, deliveries)!!
        assertEquals(100.0, balance.recordedLiters, 1e-9)
        assertEquals(80.0, balance.deliveredLiters, 1e-9)
        assertEquals(20.0, balance.gapLiters, 1e-9)
        assertEquals(80.0, balance.coveragePercent!!, 1e-9)
        assertFalse(balance.deliveredAboveRecorded)

        val excess = ProductionAnalytics.milkBalance(milk, listOf(delivery("d2", 120.0, 144.0)))!!
        assertTrue(excess.deliveredAboveRecorded)
        assertEquals(-20.0, excess.gapLiters, 1e-9)
    }

    @Test fun milkBalance_noRecords_nullCoverage_orNull() {
        assertNull(ProductionAnalytics.milkBalance(emptyList(), emptyList()))
        val onlyDelivery = ProductionAnalytics.milkBalance(emptyList(), listOf(delivery("d", 10.0, 12.0)))!!
        assertNull(onlyDelivery.coveragePercent)
        assertTrue(onlyDelivery.deliveredAboveRecorded)
        val deletedExcluded = ProductionAnalytics.milkBalance(
            listOf(milk("m", "a", today, 50.0, deleted = true)),
            listOf(delivery("d", 10.0, 12.0, deleted = true)),
        )
        assertNull(deletedExcluded)
    }

    // ---- Persistance & jour du pic ----
    @Test fun currentLactation_peakDayAndPersistency() {
        val start = today.minusDays(100)
        val kindlings = listOf(kindling("k", "m", start))
        val records = listOf(
            milk("r1", "m", start.plusDays(10), 1.0),
            milk("r2", "m", start.plusDays(20), 2.0), // pic réel à J20
            milk("r3", "m", today.minusDays(2), 1.2),
            milk("r4", "m", today.minusDays(1), 1.4),
            milk("r5", "m", today, 1.4),
        )
        val detail = ProductionAnalytics.currentLactation(kindlings, records, today)!!
        assertEquals(20, detail.peakDay)
        // Fenêtre 30 j : 3 derniers jours → (1.2 + 1.4 + 1.4) / 3 / 2.0 × 100
        assertEquals((1.2 + 1.4 + 1.4) / 3.0 / 2.0 * 100.0, detail.persistencyPercent!!, 1e-9)
        assertTrue(detail.persistencyPercent!! <= 100.0)
    }

    @Test fun persistency_needsTwoDaysInWindow_andPeak() {
        val start = today.minusDays(100)
        val kindlings = listOf(kindling("k", "m", start))
        val single = ProductionAnalytics.currentLactation(
            kindlings, listOf(milk("r1", "m", today, 1.0)), today,
        )!!
        assertNull(single.persistencyPercent) // 1 seul jour dans la fenêtre
        assertEquals(100, single.peakDay)
        val empty = ProductionAnalytics.currentLactation(kindlings, emptyList(), today)!!
        assertNull(empty.persistencyPercent)
        assertNull(empty.peakDay)
    }
}