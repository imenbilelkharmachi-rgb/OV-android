package com.ovigest.feature.economics

import com.ovigest.core.domain.model.*
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.FeedCostValuation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT E8 — exactitude de la comptabilité analytique par lot : marge réelle, garde
 * anti-double-comptage (achats en stock), repli journal FEED, aliment non tracé →
 * marge null + partielle, gain gardé, tri pires d'abord, rapprochement achats/conso.
 * ./gradlew :feature:economics:testDebugUnitTest
 */
class EconomicsCostAccountingTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 12, 18)
    private val range = DateRange(today.withDayOfMonth(1), today)

    private fun animal(id: String, lot: String?, status: LifeStatus = LifeStatus.ALIVE) = Animal(
        id, id, null, null, null, Species.SHEEP, null, Sex.MALE, null, null,
        AnimalCategory.FATTENING, PhysiologicalStatus.FATTENING, status, null, null, lot, null, null, e, e, null,
    )

    private fun lot(id: String) = Lot(id, id, LotPurpose.FATTENING, null, null, null, e, e, null)

    private fun tx(
        id: String, type: TransactionType, category: TransactionCategory, amount: Double,
        animal: String? = null, lot: String? = null, date: LocalDate = today, deleted: Boolean = false,
    ) = FinancialTransaction(
        id, type, category, date, amount, "TND", id, animalId = animal, lotId = lot,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun weighing(id: String, animal: String, date: LocalDate, kg: Double) =
        Weighing(id, animal, null, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, e, e, null)

    private fun feed(id: String, catalog: Double?) = Feedstuff(
        id = id, name = id, category = FeedCategory.ENERGY, dryMatterPct = 89.0,
        energyMeMjPerKgDm = 11.0, crudeProteinPctDm = 12.0, pricePerKgAsFed = catalog,
        createdAt = e, updatedAt = e,
    )

    private fun stock(id: String, feedId: String, qty: Double) =
        FeedStock(id = id, feedstuffId = feedId, quantityKg = qty, createdAt = e, updatedAt = e)

    private fun purchase(id: String, stockId: String, qty: Double, cost: Double, date: LocalDate, txId: String? = null) =
        FeedStockMovement(
            id = id, feedStockId = stockId, type = StockMovementType.IN, quantityKg = qty,
            movementDate = date, unitCost = cost, transactionId = txId, createdAt = e, updatedAt = e,
        )

    private fun dist(id: String, stockId: String, qty: Double, date: LocalDate, lot: String? = null, animal: String? = null) =
        FeedDistribution(
            id = id, feedStockId = stockId, lotId = lot, animalId = animal,
            distributionDate = date, quantityKg = qty, createdAt = e, updatedAt = e,
        )

    private fun feedSummary(
        movements: List<FeedStockMovement>, distributions: List<FeedDistribution>,
        catalog: Double? = 1.0, stockQty: Double = 500.0,
    ) = FeedCostValuation.summarize(
        feedstuffs = listOf(feed("f1", catalog)),
        stocks = listOf(stock("s1", "f1", stockQty)),
        valuedInMovements = movements, distributions = distributions, range = range, today = today,
    )

    @Test
    fun realMargin_subtractsValuedConsumption_andDirectCosts() {
        val movements = listOf(purchase("m1", "s1", 200.0, 1.5, LocalDate.of(2026, 12, 1), txId = "buy1"))
        val distributions = listOf(dist("d1", "s1", 200.0, LocalDate.of(2026, 12, 5), lot = "L1"))
        val feed = feedSummary(movements, distributions)
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(
                tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 1000.0, animal = "a1"),
                tx("vet", TransactionType.EXPENSE, TransactionCategory.VETERINARY, 100.0, lot = "L1"),
                tx("buy1", TransactionType.EXPENSE, TransactionCategory.FEED, 300.0),
            ),
            animals = listOf(animal("a1", "L1"), animal("a2", "L1")),
            lots = listOf(lot("L1")),
            weighings = listOf(
                weighing("w1", "a1", LocalDate.of(2026, 12, 1), 30.0),
                weighing("w2", "a1", LocalDate.of(2026, 12, 15), 50.0),
                weighing("w3", "a2", LocalDate.of(2026, 12, 1), 28.0),
                weighing("w4", "a2", LocalDate.of(2026, 12, 15), 48.0),
            ),
            feed = feed, movements = movements, range = range,
        )
        val row = s.rows.single()
        assertEquals(1000.0, row.income, 1e-9)
        assertEquals(100.0, row.directCosts, 1e-9)          // buy1 exclu (achat en stock)
        assertEquals(300.0, row.feedCost!!, 1e-9)           // 200 kg × CMP 1.5
        assertEquals(400.0, row.totalCost!!, 1e-9)
        assertEquals(600.0, row.margin!!, 1e-9)
        assertEquals(40.0, row.gainKg!!, 1e-9)
        assertEquals(7.5, row.feedCostPerKgGain!!, 1e-9)
        assertEquals(10.0, row.breakEvenPerKgGain!!, 1e-9)
        assertEquals(100.0, row.feedActualSharePercent!!, 1e-9)
        assertTrue(row.feedTraced)
        assertFalse(row.feedFromLedger)
        // Rapprochement : achats journal 300 − conso 300 = 0.
        assertEquals(300.0, s.feedPurchasesInPeriod, 1e-9)
        assertEquals(0.0, s.stockChangeIndicator!!, 1e-9)
    }

    @Test
    fun purchaseLinkedExpense_isNeverDoubleCounted_evenIfLotLinked() {
        val movements = listOf(purchase("m1", "s1", 100.0, 2.0, LocalDate.of(2026, 12, 1), txId = "buy1"))
        val feed = feedSummary(movements, listOf(dist("d1", "s1", 50.0, LocalDate.of(2026, 12, 5), lot = "L1")))
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(tx("buy1", TransactionType.EXPENSE, TransactionCategory.FEED, 200.0, lot = "L1")),
            animals = listOf(animal("a1", "L1")), lots = listOf(lot("L1")),
            weighings = emptyList(), feed = feed, movements = movements, range = range,
        )
        val row = s.rows.single()
        assertEquals(0.0, row.directCosts, 1e-9)
        assertEquals(100.0, row.feedCost!!, 1e-9) // 50 kg × 2.0, pas 200 + 100
    }

    @Test
    fun noDistribution_fallsBackToLinkedFeedExpenses_flagged() {
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(tx("feedDirect", TransactionType.EXPENSE, TransactionCategory.FEED, 200.0, lot = "L1")),
            animals = listOf(animal("a1", "L1")), lots = listOf(lot("L1")),
            weighings = emptyList(), feed = feedSummary(emptyList(), emptyList()),
            movements = emptyList(), range = range,
        )
        val row = s.rows.single()
        assertEquals(200.0, row.feedCost!!, 1e-9)
        assertTrue(row.feedFromLedger)
        assertFalse(row.feedTraced)
        assertEquals(0.0, row.directCosts, 1e-9)
    }

    @Test
    fun noFeedInformation_marginIsNull_partialMarginPublished() {
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(
                tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 900.0, animal = "a1"),
                tx("vet", TransactionType.EXPENSE, TransactionCategory.VETERINARY, 50.0, animal = "a1"),
            ),
            animals = listOf(animal("a1", "L1")), lots = listOf(lot("L1")),
            weighings = emptyList(), feed = feedSummary(emptyList(), emptyList()),
            movements = emptyList(), range = range,
        )
        val row = s.rows.single()
        assertNull(row.feedCost)
        assertNull(row.margin)
        assertNull(row.totalCost)
        assertEquals(850.0, row.partialMargin, 1e-9)
        assertEquals(1, s.untracedLotCount)
        assertTrue("gap_distributions" in s.dataGapKeys)
    }

    @Test
    fun negativeGain_isValid_ratiosGuardedToNull() {
        val movements = listOf(purchase("m1", "s1", 100.0, 1.0, LocalDate.of(2026, 12, 1)))
        val feed = feedSummary(movements, listOf(dist("d1", "s1", 50.0, LocalDate.of(2026, 12, 5), lot = "L1")))
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = emptyList(),
            animals = listOf(animal("a1", "L1")), lots = listOf(lot("L1")),
            weighings = listOf(
                weighing("w1", "a1", LocalDate.of(2026, 12, 1), 40.0),
                weighing("w2", "a1", LocalDate.of(2026, 12, 15), 38.0),
            ),
            feed = feed, movements = movements, range = range,
        )
        val row = s.rows.single()
        assertEquals(-2.0, row.gainKg!!, 1e-9)
        assertNull(row.feedCostPerKgGain)
        assertNull(row.breakEvenPerKgGain)
        assertEquals(-50.0, row.margin!!, 1e-9) // perte = résultat valide
    }

    @Test
    fun rowsSortedWorstFirst_emptyLotsOmitted_deadAnimalsExcluded() {
        val movements = listOf(purchase("m1", "s1", 200.0, 1.0, LocalDate.of(2026, 12, 1)))
        val feed = feedSummary(
            movements,
            listOf(
                dist("d1", "s1", 100.0, LocalDate.of(2026, 12, 5), lot = "L1"),
                dist("d2", "s1", 10.0, LocalDate.of(2026, 12, 5), lot = "L2"),
            ),
        )
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 500.0, lot = "L2")),
            animals = listOf(animal("a1", "L1"), animal("dead", "L2", LifeStatus.DEAD)),
            lots = listOf(lot("L1"), lot("L2"), lot("Lempty")),
            weighings = emptyList(), feed = feed, movements = movements, range = range,
        )
        assertEquals(listOf("L1", "L2"), s.rows.map { it.lotId })
        assertEquals(-100.0, s.rows[0].margin!!, 1e-9)
        assertEquals(490.0, s.rows[1].margin!!, 1e-9)
        assertEquals(0, s.rows[1].headCount) // animal DEAD exclu des membres
    }

    @Test
    fun unpricedConsumption_keepsMarginNull_neverZero() {
        val feed = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", null)),
            stocks = listOf(stock("s1", "f1", 100.0)),
            valuedInMovements = emptyList(),
            distributions = listOf(dist("d1", "s1", 50.0, LocalDate.of(2026, 12, 5), lot = "L1")),
            range = range, today = today,
        )
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = listOf(tx("sale", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 800.0, lot = "L1")),
            animals = listOf(animal("a1", "L1")), lots = listOf(lot("L1")),
            weighings = emptyList(), feed = feed, movements = emptyList(), range = range,
        )
        val row = s.rows.single()
        assertTrue(row.feedTraced)
        assertNull(row.feedCost)
        assertNull(row.margin)
        assertEquals(800.0, row.partialMargin, 1e-9)
        assertEquals(1, row.unpricedDistributions)
        assertNull(s.consumptionCost)
        assertNull(s.stockChangeIndicator)
        assertTrue("gap_feed_prices" in s.dataGapKeys)
    }

    @Test
    fun individualDistribution_followsTheAnimal_intoItsLot() {
        val movements = listOf(purchase("m1", "s1", 100.0, 2.0, LocalDate.of(2026, 12, 1)))
        val feed = feedSummary(movements, listOf(dist("d1", "s1", 20.0, LocalDate.of(2026, 12, 5), animal = "a1")))
        val s = EconomicsCostAccounting.summarize(
            periodTransactions = emptyList(),
            animals = listOf(animal("a1", "L1"), animal("a2", "L2")),
            lots = listOf(lot("L1"), lot("L2")),
            weighings = emptyList(), feed = feed, movements = movements, range = range,
        )
        assertEquals(40.0, s.rows.single { it.lotId == "L1" }.feedCost!!, 1e-9)
        assertTrue(s.rows.none { it.lotId == "L2" }) // aucun effectif actif ni activité → omis
    }
}