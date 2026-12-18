package com.ovigest.core.zootech

import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.StockMovementType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT E8 — exactitude de la valorisation réelle : CMP glissant pondéré, hiérarchie
 * ACTUAL → CATALOG → UNPRICED, stocks non résolus comptés, supprimés exclus,
 * totaux null dès qu'une ligne n'est pas valorisable (jamais de total inventé).
 * ./gradlew :core:zootech:test
 */
class FeedCostValuationTest {
    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 12, 18)
    private val range = DateRange(today.withDayOfMonth(1), today)

    private fun feed(id: String, catalog: Double? = null) = Feedstuff(
        id = id, name = id, category = FeedCategory.ENERGY,
        dryMatterPct = 89.0, energyMeMjPerKgDm = 11.0, crudeProteinPctDm = 12.0,
        pricePerKgAsFed = catalog, createdAt = e, updatedAt = e,
    )

    private fun stock(id: String, feedId: String, qty: Double, deleted: Boolean = false) = FeedStock(
        id = id, feedstuffId = feedId, quantityKg = qty,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun inMove(
        id: String, stockId: String, qty: Double, cost: Double?, date: LocalDate,
        deleted: Boolean = false, type: StockMovementType = StockMovementType.IN,
    ) = FeedStockMovement(
        id = id, feedStockId = stockId, type = type, quantityKg = qty, movementDate = date,
        unitCost = cost, createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun dist(
        id: String, stockId: String?, qty: Double, date: LocalDate,
        lot: String? = null, animal: String? = null, deleted: Boolean = false,
    ) = FeedDistribution(
        id = id, feedStockId = stockId, lotId = lot, animalId = animal,
        distributionDate = date, quantityKg = qty,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    @Test
    fun rollingWeightedAverage_isQuantityWeighted_andDateBounded() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 9.9)),
            stocks = listOf(stock("s1", "f1", 150.0)),
            valuedInMovements = listOf(
                inMove("m1", "s1", 100.0, 1.0, LocalDate.of(2026, 11, 1)),
                inMove("m2", "s1", 100.0, 2.0, LocalDate.of(2026, 12, 5)),
            ),
            distributions = listOf(
                dist("d1", "s1", 50.0, LocalDate.of(2026, 12, 2), lot = "L1"),
                dist("d2", "s1", 50.0, LocalDate.of(2026, 12, 10), lot = "L1"),
            ),
            range = range, today = today,
        )
        // Avant le 2e achat : CMP = 1.0 ; après : (100×1 + 100×2)/200 = 1.5.
        assertEquals(50.0, s.valuedDistributions[0].cost!!, 1e-9)
        assertEquals(FeedCostValuation.CostBasis.ACTUAL, s.valuedDistributions[0].basis)
        assertEquals(75.0, s.valuedDistributions[1].cost!!, 1e-9)
        assertEquals(125.0, s.consumptionCostTotal!!, 1e-9)
        assertEquals(1.5, s.purchases.single().averageCostPerKg, 1e-9)
        // Stock 150 kg × CMP 1.5.
        assertEquals(225.0, s.totalStockValue!!, 1e-9)
        assertEquals(FeedCostValuation.CostBasis.ACTUAL, s.stockValuations.single().basis)
    }

    @Test
    fun noPriorPurchase_fallsBackToCatalog_flaggedEstimated() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 1.2)),
            stocks = listOf(stock("s1", "f1", 80.0)),
            valuedInMovements = listOf(inMove("m1", "s1", 100.0, 2.0, LocalDate.of(2026, 12, 10))),
            distributions = listOf(dist("d1", "s1", 10.0, LocalDate.of(2026, 12, 2))),
            range = range, today = today,
        )
        assertEquals(FeedCostValuation.CostBasis.CATALOG, s.valuedDistributions.single().basis)
        assertEquals(12.0, s.valuedDistributions.single().cost!!, 1e-9)
        assertEquals(12.0, s.consumptionCatalogCost, 1e-9)
        assertEquals(0.0, s.consumptionActualCost, 1e-9)
    }

    @Test
    fun noPriceAnywhere_isUnpriced_neverInvented() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = null)),
            stocks = listOf(stock("s1", "f1", 80.0)),
            valuedInMovements = emptyList(),
            distributions = listOf(dist("d1", "s1", 10.0, LocalDate.of(2026, 12, 2))),
            range = range, today = today,
        )
        assertNull(s.valuedDistributions.single().cost)
        assertEquals(FeedCostValuation.CostBasis.UNPRICED, s.valuedDistributions.single().basis)
        assertNull(s.consumptionCostTotal)
        assertNull(s.totalStockValue)
        assertEquals(1, s.unpricedStockCount)
        assertEquals(0.0, s.valuedStockValue, 1e-9)
    }

    @Test
    fun unresolvedStock_isCounted_notValued() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 1.0)),
            stocks = listOf(stock("s1", "f1", 80.0, deleted = true)),
            valuedInMovements = listOf(inMove("m1", "s1", 100.0, 1.0, LocalDate.of(2026, 12, 1))),
            distributions = listOf(dist("d1", "s1", 10.0, LocalDate.of(2026, 12, 2)), dist("d2", null, 5.0, LocalDate.of(2026, 12, 3))),
            range = range, today = today,
        )
        assertEquals(2, s.unresolvedCount)
        assertEquals(1, s.unresolvedMovementCount)
        assertTrue(s.purchases.isEmpty())
        assertNull(s.consumptionCostTotal)
    }

    @Test
    fun deletedAndInvalidInputs_areExcluded() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 1.0)),
            stocks = listOf(stock("s1", "f1", 100.0)),
            valuedInMovements = listOf(
                inMove("m1", "s1", 100.0, 1.0, LocalDate.of(2026, 12, 1)),
                inMove("m2", "s1", 500.0, 9.0, LocalDate.of(2026, 12, 2), deleted = true),
                inMove("m3", "s1", 500.0, 9.0, LocalDate.of(2026, 12, 2), type = StockMovementType.OUT),
                inMove("m4", "s1", Double.NaN, 1.0, LocalDate.of(2026, 12, 2)),
                inMove("m5", "s1", 10.0, Double.POSITIVE_INFINITY, LocalDate.of(2026, 12, 2)),
            ),
            distributions = listOf(
                dist("d1", "s1", 10.0, LocalDate.of(2026, 12, 3)),
                dist("d2", "s1", 10.0, LocalDate.of(2026, 11, 30)), // hors fenêtre
                dist("d3", "s1", 10.0, LocalDate.of(2026, 12, 3), deleted = true),
            ),
            range = range, today = today,
        )
        assertEquals(1, s.purchases.single().purchaseCount)
        assertEquals(1, s.distributionCount)
        assertEquals(10.0, s.consumptionCostTotal!!, 1e-9)
    }

    @Test
    fun zeroCostIsAValidActualPrice_freeFarmFeed() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 1.0)),
            stocks = listOf(stock("s1", "f1", 100.0)),
            valuedInMovements = listOf(inMove("m1", "s1", 100.0, 0.0, LocalDate.of(2026, 12, 1))),
            distributions = listOf(dist("d1", "s1", 10.0, LocalDate.of(2026, 12, 2))),
            range = range, today = today,
        )
        assertEquals(FeedCostValuation.CostBasis.ACTUAL, s.valuedDistributions.single().basis)
        assertEquals(0.0, s.consumptionCostTotal!!, 1e-9)
        assertEquals(0.0, s.totalStockValue!!, 1e-9)
    }

    @Test
    fun driftVersusCatalog_isPublishedOnlyWhenCatalogKnown() {
        val s = FeedCostValuation.summarize(
            feedstuffs = listOf(feed("f1", catalog = 1.0), feed("f2", catalog = null)),
            stocks = listOf(stock("s1", "f1", 10.0), stock("s2", "f2", 10.0)),
            valuedInMovements = listOf(
                inMove("m1", "s1", 100.0, 1.3, LocalDate.of(2026, 12, 1)),
                inMove("m2", "s2", 100.0, 1.3, LocalDate.of(2026, 12, 1)),
            ),
            distributions = emptyList(), range = range, today = today,
        )
        assertEquals(30.0, s.purchases.first { it.feedstuffId == "f1" }.driftPercent!!, 1e-9)
        assertNull(s.purchases.first { it.feedstuffId == "f2" }.driftPercent)
    }

    @Test
    fun emptyInputs_produceZeroesNotNullTotals() {
        val s = FeedCostValuation.summarize(emptyList(), emptyList(), emptyList(), emptyList(), range, today)
        assertEquals(0.0, s.consumptionCostTotal!!, 1e-9)
        assertEquals(0.0, s.totalStockValue!!, 1e-9)
        assertTrue(s.purchases.isEmpty())
        assertTrue(s.stockValuations.isEmpty())
    }
}