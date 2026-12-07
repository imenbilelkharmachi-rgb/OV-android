package com.ovigest.feature.economics

import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.zootech.DateRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT E1/E2 — exactitude du noyau analytique : ledger, marges liées, gain vif,
 * prix réalisés joints aux ventes réelles, estimation /kg bornée à 30 j, planchers gardés.
 * ./gradlew :feature:economics:testDebugUnitTest
 */
class EconomicsAnalyticsTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)
    private val range = DateRange(today.withDayOfMonth(1), today)

    private fun tx(
        id: String,
        type: TransactionType,
        category: TransactionCategory,
        amount: Double,
        date: LocalDate = today,
        animal: String? = null,
        lot: String? = null,
        partner: String? = null,
        deleted: Boolean = false,
    ) = FinancialTransaction(
        id, type, category, date, amount, "TND", id, partnerId = partner, animalId = animal, lotId = lot,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun partner(id: String) = Partner(id, id, PartnerType.CLIENT, createdAt = e, updatedAt = e)

    private fun weighing(id: String, animal: String, date: LocalDate, kg: Double, deleted: Boolean = false) =
        Weighing(id, animal, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, if (deleted) e else null)

    private fun shearing(id: String, kg: Double, saleTx: String? = null, date: LocalDate = today, deleted: Boolean = false) =
        ShearingRecord(id, "a", date, kg, WoolQuality.MEDIUM, null, null, e, e, if (deleted) e else null, saleTx)

    private fun delivery(id: String, liters: Double, amount: Double, saleTx: String? = null, deleted: Boolean = false) =
        MilkDelivery(
            id, today, null, liters, null, null, 1.0, null, null,
            if (liters > 0) amount / liters else 1.0, amount, "TND", saleTx, null, e, e, if (deleted) e else null,
        )

    // ---- E1 : ledger ----
    @Test fun ledger_fluxNotReceivables_deletedExcluded_orderKept() {
        val txs = listOf(
            tx("s1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1200.0, partner = "p1"),
            tx("b1", TransactionType.EXPENSE, TransactionCategory.FEED, 300.0, partner = "p1"),
            tx("del", TransactionType.EXPENSE, TransactionCategory.FEED, 999.0, partner = "p1", deleted = true),
        )
        val ledgers = EconomicsAnalytics.partnerLedgers(listOf(partner("p1"), partner("p2")), txs)
        assertEquals(listOf("p1", "p2"), ledgers.map { it.partnerId })
        val p1 = ledgers.first()
        assertEquals(1200.0, p1.income, 1e-9)
        assertEquals(300.0, p1.expenses, 1e-9)
        assertEquals(900.0, p1.net, 1e-9)
        assertEquals(2, p1.transactionCount)
        assertEquals(today, p1.lastTransactionDate)
        val p2 = ledgers[1]
        assertEquals(0.0, p2.net, 1e-9)
        assertNull(p2.lastTransactionDate)
    }

    // ---- E1 : marges liées ----
    @Test fun animalMargins_linkedOnly_worstFirst_negativeIsValid() {
        val txs = listOf(
            tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1000.0, animal = "a1"),
            tx("buy", TransactionType.EXPENSE, TransactionCategory.ANIMAL_PURCHASE, 1200.0, animal = "a1"),
            tx("feed2", TransactionType.EXPENSE, TransactionCategory.FEED, 100.0, animal = "a2"),
            tx("free", TransactionType.EXPENSE, TransactionCategory.FEED, 500.0), // non liée : exclue
        )
        val rows = EconomicsAnalytics.animalMargins(txs)
        assertEquals(listOf("a1", "a2"), rows.map { it.subjectId })
        assertEquals(-200.0, rows.first().margin, 1e-9)
        assertEquals(2, rows.first().transactionCount)
    }

    @Test fun lotMargins_groupedAndLimited() {
        val txs = (1..12).map { tx("t$it", TransactionType.EXPENSE, TransactionCategory.FEED, it.toDouble(), lot = "l$it") }
        assertEquals(10, EconomicsAnalytics.lotMargins(txs).size)
        assertEquals("l1", EconomicsAnalytics.lotMargins(txs).first().subjectId)
    }

    // ---- E2 : gain vif ----
    @Test fun herdGain_distinctDates_perAnimal_summed() {
        val w = listOf(
            weighing("w1", "a1", today.minusDays(20), 20.0),
            weighing("w2", "a1", today.minusDays(20), 21.0), // même jour : dernière retenue
            weighing("w3", "a1", today, 31.0),               // gain 10
            weighing("w4", "a2", today.minusDays(10), 30.0),
            weighing("w5", "a2", today, 28.0),               // perte −2 (valide)
            weighing("w6", "a3", today, 15.0),               // 1 point : exclu
            weighing("w7", "a4", today.minusDays(60), 10.0), // hors période
            weighing("w8", "a4", today, 40.0),
        )
        val gain = EconomicsAnalytics.herdLiveGainKg(w, range)
        assertEquals(8.0, gain.totalGainKg!!, 1e-9)
        assertEquals(2, gain.animalSample)
    }

    @Test fun herdGain_noEligibleAnimal_isNull() {
        val gain = EconomicsAnalytics.herdLiveGainKg(listOf(weighing("w", "a", today, 20.0)), range)
        assertNull(gain.totalGainKg)
        assertEquals(0, gain.animalSample)
    }

    // ---- E2 : prix réalisés ----
    @Test fun realizedWool_joinsLinkedShearingsOnly() {
        val txs = listOf(
            tx("sale1", TransactionType.INCOME, TransactionCategory.WOOL_SALE, 30.0),
            tx("sale2", TransactionType.INCOME, TransactionCategory.WOOL_SALE, 99.0), // sans tonte liée : exclue
        )
        val shearings = listOf(
            shearing("s1", 2.0, saleTx = "sale1"),
            shearing("s2", 3.0, saleTx = "sale1"),
            shearing("s3", 9.0, saleTx = null),                 // non vendue : exclue
            shearing("s4", 9.0, saleTx = "sale1", deleted = true),
        )
        val realized = EconomicsAnalytics.realizedWoolPrice(txs, shearings)!!
        assertEquals(30.0, realized.amount, 1e-9)
        assertEquals(5.0, realized.quantity, 1e-9)
        assertEquals(6.0, realized.pricePerUnit, 1e-9)
        assertEquals(1, realized.operationCount)
    }

    @Test fun realizedWool_noLinkedSale_isNull() {
        assertNull(EconomicsAnalytics.realizedWoolPrice(emptyList(), listOf(shearing("s", 2.0))))
    }

    @Test fun realizedMilk_soldDeliveriesOnly() {
        val deliveries = listOf(
            delivery("d1", 100.0, 120.0, saleTx = "tx1"),
            delivery("d2", 50.0, 50.0, saleTx = null),      // transformation : exclue
            delivery("d3", 10.0, 10.0, saleTx = "tx2", deleted = true),
        )
        val realized = EconomicsAnalytics.realizedMilkPrice(deliveries)!!
        assertEquals(1.2, realized.pricePerUnit, 1e-9)
        assertEquals(1, realized.operationCount)
        assertNull(EconomicsAnalytics.realizedMilkPrice(emptyList()))
    }

    // ---- E2 : prix /kg estimé ----
    @Test fun saleEstimate_nearestWeighingWithin30Days() {
        val txs = listOf(tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1200.0, animal = "a1"))
        val w = listOf(
            weighing("old", "a1", today.minusDays(40), 30.0),
            weighing("near", "a1", today.minusDays(10), 40.0),
            weighing("after", "a1", today.plusDays(1), 99.0), // postérieure : exclue
        )
        val estimates = EconomicsAnalytics.estimatedSalePrices(txs, w)
        assertEquals(1, estimates.size)
        val est = estimates.first()
        assertEquals(40.0, est.weightKg, 1e-9)
        assertEquals(30.0, est.pricePerKg, 1e-9)
        assertEquals(10L, est.daysBeforeSale)
    }

    @Test fun saleEstimate_windowBoundary_andNoWeighing() {
        val txs = listOf(tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1000.0, animal = "a1"))
        val at30 = listOf(weighing("w", "a1", today.minusDays(30), 40.0))
        assertEquals(1, EconomicsAnalytics.estimatedSalePrices(txs, at30).size)
        val at31 = listOf(weighing("w", "a1", today.minusDays(31), 40.0))
        assertTrue(EconomicsAnalytics.estimatedSalePrices(txs, at31).isEmpty())
        assertTrue(EconomicsAnalytics.estimatedSalePrices(txs, emptyList()).isEmpty())
    }

    // ---- E2 : assemblage & garde-fous du moteur ----
    @Test fun profitability_nominal_activatesEngine() {
        val txs = listOf(
            tx("feed", TransactionType.EXPENSE, TransactionCategory.FEED, 600.0),
            tx("vet", TransactionType.EXPENSE, TransactionCategory.VETERINARY, 300.0),
            tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1200.0, animal = "a1"),
        )
        val w = listOf(
            weighing("w1", "a1", today.minusDays(20), 20.0),
            weighing("w2", "a1", today, 40.0), // gain 20 kg
        )
        val p = EconomicsAnalytics.profitability(
            periodTransactions = txs, expenses = 900.0,
            expenseByCategory = listOf(CategoryTotal(TransactionCategory.FEED, 600.0), CategoryTotal(TransactionCategory.VETERINARY, 300.0)),
            weighings = w, allShearings = listOf(shearing("s", 5.0)),
            milkInPeriod = emptyList(), deliveriesInPeriod = emptyList(), range = range,
        )
        assertEquals(30.0, p.feedCostPerKgGain!!, 1e-9)   // 600 / 20 (feedCostPerKgGain activé)
        assertEquals(45.0, p.breakEvenLivePerKg!!, 1e-9)  // 900 / 20 (breakEvenPricePerKg activé)
        assertEquals(180.0, p.breakEvenWoolPerKg!!, 1e-9) // 900 / 5
        assertNull(p.breakEvenMilkPerLiter)               // 0 L → « — »
        assertNull(p.realizedWool)                        // tonte non vendue
        assertEquals(1, p.saleEstimates.size)
    }

    @Test fun profitability_zeroOrNegativeGain_floorsAreNull() {
        val flat = listOf(
            weighing("w1", "a1", today.minusDays(10), 30.0),
            weighing("w2", "a1", today, 30.0),
        )
        val loss = listOf(
            weighing("w1", "a1", today.minusDays(10), 30.0),
            weighing("w2", "a1", today, 28.0),
        )
        fun build(w: List<Weighing>) = EconomicsAnalytics.profitability(
            emptyList(), 500.0, listOf(CategoryTotal(TransactionCategory.FEED, 500.0)),
            w, emptyList(), emptyList(), emptyList(), range,
        )
        assertNull(build(flat).feedCostPerKgGain)
        assertNull(build(flat).breakEvenLivePerKg)
        assertNull(build(loss).feedCostPerKgGain)
        assertNull(build(loss).breakEvenLivePerKg)
        assertEquals(-2.0, build(loss).gain.totalGainKg!!, 1e-9) // perte = résultat valide affiché
    }
}