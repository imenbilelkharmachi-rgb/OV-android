package com.ovigest.feature.production

import com.ovigest.core.domain.model.BirthType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.WoolQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT FINAL — exactitude des analyses Production (lactations, TB/TP pondérés, campagne laine,
 * stock non vendu, échéances de tonte, registre de livraisons).
 * Exécution : ./gradlew :feature:production:testDebugUnitTest
 */
class ProductionAnalyticsTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun kindling(id: String, mother: String, date: LocalDate, alive: Int = 1, deleted: Boolean = false) =
        Kindling(
            id, mother, null, null, date, KindlingEase.NORMAL, BirthType.SINGLE,
            alive, 0, 0, null, e, e, if (deleted) e else null,
        )

    private fun milk(
        id: String, ewe: String, date: LocalDate, liters: Double,
        fat: Double? = null, protein: Double? = null,
        deleted: Boolean = false, session: MilkSession? = null,
    ) = MilkRecord(id, ewe, date, liters, fat, protein, null, null, e, e, if (deleted) e else null, session)

    private fun shearing(
        id: String, animal: String, date: LocalDate, kg: Double,
        quality: WoolQuality = WoolQuality.MEDIUM,
        deleted: Boolean = false, saleTransactionId: String? = null,
    ) = ShearingRecord(id, animal, date, kg, quality, null, null, e, e, if (deleted) e else null, saleTransactionId)

    private fun delivery(
        id: String, liters: Double, amount: Double,
        fat: Double? = null, protein: Double? = null, deleted: Boolean = false,
    ) = MilkDelivery(
        id = id, deliveryDate = today, partnerId = null, liters = liters,
        fatPct = fat, proteinPct = protein, basePricePerLiter = 1.0,
        fatBonusPerPoint = null, proteinBonusPerPoint = null,
        pricePerLiter = if (liters > 0) amount / liters else 1.0, amount = amount, currency = "TND",
        transactionId = null, notes = null, createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    // ---- Lactation dérivée ----
    @Test fun lactationDay_usesLatestKindlingWithLiveLamb() {
        val kindlings = listOf(
            kindling("k1", "m", today.minusDays(400), alive = 2),
            kindling("k2", "m", today.minusDays(100), alive = 1),
            kindling("k3", "m", today.minusDays(50), alive = 0), // mort-né : ne démarre PAS une lactation
        )
        assertEquals(100, ProductionAnalytics.lactationDay(kindlings, today))
        assertEquals(0, ProductionAnalytics.lactationDay(kindlings, today.minusDays(100)))
    }

    @Test fun lactationDay_beforeAnyKindling_orUnknown_isNull() {
        assertNull(ProductionAnalytics.lactationDay(emptyList(), today))
        assertNull(ProductionAnalytics.lactationDay(listOf(kindling("k", "m", today)), today.minusDays(1)))
    }

    @Test fun lactationStarts_rankedAndDeletedExcluded() {
        val starts = ProductionAnalytics.lactationStarts(
            listOf(
                kindling("k2", "m", today.minusDays(100)),
                kindling("k1", "m", today.minusDays(400)),
                kindling("kx", "m", today.minusDays(200), deleted = true),
            ),
        )
        assertEquals(listOf(1, 2), starts.map { it.rank })
        assertEquals(listOf("k1", "k2"), starts.map { it.kindlingId })
    }

    // ---- TB/TP pondérés ----
    @Test fun weightedPct_isLiterWeighted_notMeanOfPercents() {
        val records = listOf(
            milk("a", "m", today, 1.0, fat = 6.0),
            milk("b", "m", today, 3.0, fat = 8.0),
        )
        val w = ProductionAnalytics.weightedPct(records) { it.fatPct }!!
        assertEquals(7.5, w.percent, 1e-9) // (1×6 + 3×8) / 4, PAS (6+8)/2
        assertEquals(2, w.sampleCount)
        assertEquals(4.0, w.sampleLiters, 1e-9)
    }

    @Test fun weightedPct_noMeasurement_isNull_andInvalidOrDeletedExcluded() {
        assertNull(ProductionAnalytics.weightedPct(listOf(milk("a", "m", today, 2.0))) { it.fatPct })
        assertNull(ProductionAnalytics.weightedPct(listOf(milk("a", "m", today, 2.0, fat = 120.0))) { it.fatPct })
        assertNull(ProductionAnalytics.weightedPct(listOf(milk("a", "m", today, 2.0, fat = 7.0, deleted = true))) { it.fatPct })
    }

    // ---- KPI période ----
    @Test fun milkKpis_recordedDaysDistinct_andHonestAverage() {
        val records = listOf(
            milk("a", "m1", today, 1.0, session = MilkSession.MORNING),
            milk("b", "m1", today, 0.5, session = MilkSession.EVENING),
            milk("c", "m2", today.minusDays(1), 2.0),
            milk("d", "m2", today.minusDays(2), 9.0, deleted = true),
        )
        val kpis = ProductionAnalytics.milkPeriodKpis(records)!!
        assertEquals(3.5, kpis.totalLiters, 1e-9)
        assertEquals(2, kpis.recordedDays)
        assertEquals(1.75, kpis.averagePerRecordedDayLiters, 1e-9)
        assertEquals(2, kpis.recordedEwes)
    }

    @Test fun milkKpis_empty_isNull() {
        assertNull(ProductionAnalytics.milkPeriodKpis(emptyList()))
        assertNull(ProductionAnalytics.milkPeriodKpis(listOf(milk("a", "m", today, 0.0))))
    }

    // ---- Lactation courante & historique ----
    @Test fun currentLactation_peakCurveAndExclusionBeforeStart() {
        val kindlings = listOf(kindling("k1", "m", today.minusDays(300)), kindling("k2", "m", today.minusDays(20)))
        val records = listOf(
            milk("old", "m", today.minusDays(25), 9.0), // lactation précédente : exclue
            milk("a", "m", today.minusDays(10), 1.0),
            milk("b", "m", today.minusDays(10), 0.5),
            milk("c", "m", today.minusDays(5), 2.0),
        )
        val detail = ProductionAnalytics.currentLactation(kindlings, records, today)!!
        assertEquals(2, detail.rank)
        assertEquals(20, detail.dayToday)
        assertEquals(3.5, detail.totalLiters, 1e-9)
        assertEquals(2, detail.recordedDays)
        assertEquals(1.5, detail.curve.first().liters, 1e-9) // cumul journalier
        assertEquals(2.0, detail.peak!!.liters, 1e-9)
        assertEquals(today.minusDays(5), detail.lastRecordDate)
    }

    @Test fun currentLactation_noKindling_isNull_startedWithoutRecords_hasNullAverage() {
        assertNull(ProductionAnalytics.currentLactation(emptyList(), listOf(milk("a", "m", today, 1.0)), today))
        val detail = ProductionAnalytics.currentLactation(listOf(kindling("k", "m", today.minusDays(5))), emptyList(), today)!!
        assertNull(detail.averagePerRecordedDayLiters)
        assertNull(detail.peak)
        assertEquals(0.0, detail.totalLiters, 1e-9)
        assertEquals(5, detail.dayToday)
    }

    @Test fun lactationHistory_windowsAreExclusiveAndRecentFirst() {
        val kindlings = listOf(kindling("k1", "m", today.minusDays(300)), kindling("k2", "m", today.minusDays(20)))
        val records = listOf(
            milk("a", "m", today.minusDays(250), 4.0),
            milk("b", "m", today.minusDays(20), 1.0), // jour du départ 2 → lactation 2
            milk("c", "m", today.minusDays(5), 2.0),
        )
        val history = ProductionAnalytics.lactationHistory(kindlings, records)
        assertEquals(listOf(2, 1), history.map { it.rank })
        assertEquals(3.0, history[0].totalLiters, 1e-9)
        assertEquals(4.0, history[1].totalLiters, 1e-9)
    }

    // ---- Campagne laine ----
    @Test fun woolByQuality_totalsSharesAndDeletedExcluded() {
        val rows = ProductionAnalytics.woolByQuality(
            listOf(
                shearing("a", "x", today, 2.0, WoolQuality.FINE),
                shearing("b", "y", today, 3.0, WoolQuality.MEDIUM),
                shearing("c", "z", today, 9.0, WoolQuality.COARSE, deleted = true),
            ),
        )
        assertEquals(2, rows.size)
        assertEquals(40.0, rows.first { it.quality == WoolQuality.FINE }.sharePercent!!, 1e-9)
        assertEquals(2.5, rows.first { it.quality == WoolQuality.MEDIUM }.averageKg, 1e-9)
    }

    @Test fun unsoldShearings_excludesSoldDeletedAndInvalid() {
        val rows = ProductionAnalytics.unsoldShearings(
            listOf(
                shearing("free", "a", today, 2.0),
                shearing("sold", "a", today.minusDays(1), 3.0, saleTransactionId = "tx1"),
                shearing("del", "a", today.minusDays(2), 4.0, deleted = true),
                shearing("zero", "a", today.minusDays(3), 0.0),
            ),
        )
        assertEquals(listOf("free"), rows.map { it.id })
    }

    // ---- Tontes à prévoir ----
    @Test fun shearingDue_lastPlus12Months_horizonAndAliveOnly() {
        val all = listOf(
            shearing("old", "a", today.minusMonths(13), 2.0),
            shearing("recent", "a", today.minusMonths(11), 2.0), // dernière réelle → due dans 1 mois
            shearing("b", "b", today.minusMonths(2), 2.0), // due dans 10 mois → hors fenêtre
            shearing("dead", "c", today.minusMonths(13), 2.0), // animal non vivant → exclu
        )
        val due = ProductionAnalytics.shearingDue(all, setOf("a", "b"), today)
        assertEquals(1, due.size)
        assertEquals("a", due.first().animalId)
        assertEquals("recent", due.first().lastShearingId)
        assertEquals(today.minusMonths(11).plusMonths(12), due.first().dueDate)
        assertTrue(!due.first().overdue)
    }

    @Test fun shearingDue_overdueFlag_andNeverShornExcluded() {
        val due = ProductionAnalytics.shearingDue(
            listOf(shearing("s", "a", today.minusMonths(14), 2.0)), setOf("a", "never"), today,
        )
        assertEquals(1, due.size)
        assertTrue(due.first().overdue)
    }

    // ---- Registre de livraisons ----
    @Test fun deliveryKpis_totalsMeanPriceAndWeightedRates() {
        val kpis = ProductionAnalytics.deliveryKpis(
            listOf(
                delivery("d1", 100.0, 120.0, fat = 7.0, protein = 5.5),
                delivery("d2", 50.0, 50.0, fat = 5.0),
                delivery("d3", 999.0, 999.0, deleted = true),
            ),
        )!!
        assertEquals(2, kpis.count)
        assertEquals(150.0, kpis.totalLiters, 1e-9)
        assertEquals(170.0, kpis.totalAmount, 1e-9)
        assertEquals(170.0 / 150.0, kpis.averagePricePerLiter!!, 1e-9)
        assertEquals((100.0 * 7.0 + 50.0 * 5.0) / 150.0, kpis.fat!!.percent, 1e-9)
        assertEquals(2, kpis.fat!!.sampleCount)
        assertEquals(5.5, kpis.protein!!.percent, 1e-9) // un seul taux mesuré
        assertEquals(1, kpis.protein!!.sampleCount)
    }

    @Test fun deliveryKpis_empty_isNull() {
        assertNull(ProductionAnalytics.deliveryKpis(emptyList()))
        assertNull(ProductionAnalytics.deliveryKpis(listOf(delivery("d", 0.0, 0.0))))
    }
}