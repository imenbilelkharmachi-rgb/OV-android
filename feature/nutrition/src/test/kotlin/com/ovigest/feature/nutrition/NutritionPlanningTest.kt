package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.StockMovementType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT N2 — tests JVM purs de la planification Nutrition (pattern GrowthAnalyticsTest) :
 * autonomie, aperçu de distribution par effectif, valorisation, synthèse honnête.
 */
class NutritionPlanningTest {

    private val now: Instant = Instant.parse("2026-11-25T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 11, 25)

    private fun feed(id: String, price: Double? = null, dm: Double = 89.0) = Feedstuff(
        id = id, name = "Aliment $id", category = FeedCategory.FORAGE,
        dryMatterPct = dm, energyMeMjPerKgDm = 10.0, crudeProteinPctDm = 10.0,
        fiberNdfPctDm = null, calciumPctDm = null, phosphorusPctDm = null,
        pricePerKgAsFed = price, isPreloaded = false, notes = null,
        createdAt = now, updatedAt = now, deletedAt = null,
    )

    private fun stock(id: String, feedId: String, qty: Double, deleted: Boolean = false) = FeedStock(
        id = id, feedstuffId = feedId, locationId = null, quantityKg = qty, minThresholdKg = null,
        notes = null, createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private fun out(stockId: String, qty: Double, date: LocalDate, type: StockMovementType = StockMovementType.OUT, deleted: Boolean = false) =
        FeedStockMovement(
            id = "m-$stockId-$qty-$date-$type", feedStockId = stockId, type = type, quantityKg = qty,
            movementDate = date, unitCost = null, transactionId = null, notes = null,
            createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
        )

    private fun distribution(id: String, stockId: String?, qty: Double, date: LocalDate, deleted: Boolean = false) =
        FeedDistribution(
            id = id, rationId = null, feedStockId = stockId, lotId = "lot", animalId = null,
            distributionDate = date, quantityKg = qty, notes = null,
            createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
        )

    // ---- Autonomie ----

    @Test
    fun autonomy_averageOverWindow_andLevels() {
        val stocks = listOf(
            stock("s1", "f1", 100.0), // 60 kg OUT / 30 j = 2 kg/j -> 50 j -> OK
            stock("s2", "f1", 30.0),  // 60 kg OUT / 30 j = 2 kg/j -> 15 j -> LOW
            stock("s3", "f1", 10.0),  // 60 kg OUT / 30 j = 2 kg/j -> 5 j  -> CRITICAL
        )
        val movements = listOf(
            out("s1", 30.0, today.minusDays(5)),
            out("s1", 30.0, today.minusDays(20)),
            out("s2", 60.0, today.minusDays(1)),
            out("s3", 60.0, today),
        )
        val result = NutritionPlanning.stockAutonomies(stocks, movements, today).associateBy { it.stockId }
        assertEquals(2.0, result.getValue("s1").dailyUseKg!!, 1e-9)
        assertEquals(50.0, result.getValue("s1").daysLeft!!, 1e-9)
        assertEquals(AutonomyLevel.OK, result.getValue("s1").level)
        assertEquals(AutonomyLevel.LOW, result.getValue("s2").level)
        assertEquals(AutonomyLevel.CRITICAL, result.getValue("s3").level)
    }

    @Test
    fun autonomy_noConsumption_isUnknown() {
        val result = NutritionPlanning.stockAutonomies(listOf(stock("s1", "f1", 100.0)), emptyList(), today).single()
        assertNull(result.dailyUseKg)
        assertNull(result.daysLeft)
        assertEquals(AutonomyLevel.UNKNOWN, result.level)
    }

    @Test
    fun autonomy_excludesOtherTypesDeletedAndOutOfWindow() {
        val stocks = listOf(stock("s1", "f1", 100.0))
        val movements = listOf(
            out("s1", 500.0, today, type = StockMovementType.IN),
            out("s1", 500.0, today, type = StockMovementType.ADJUSTMENT),
            out("s1", 500.0, today, deleted = true),
            out("s1", 500.0, today.minusDays(30)), // hors fenêtre (fenêtre = 29 j en arrière)
            out("s1", 500.0, today.plusDays(1)),   // futur exclu
        )
        val result = NutritionPlanning.stockAutonomies(stocks, movements, today).single()
        assertEquals(AutonomyLevel.UNKNOWN, result.level)
    }

    @Test
    fun autonomy_deletedStocksExcluded() {
        val stocks = listOf(stock("s1", "f1", 100.0, deleted = true))
        assertTrue(NutritionPlanning.stockAutonomies(stocks, emptyList(), today).isEmpty())
    }

    // ---- Sélection du stock ----

    @Test
    fun bestStock_largestQuantity_thenId() {
        val stocks = listOf(
            stock("a", "f1", 30.0),
            stock("b", "f1", 100.0),
            stock("c", "f1", 100.0),
            stock("d", "f2", 999.0),
            stock("e", "f1", 500.0, deleted = true),
        )
        assertEquals("b", NutritionPlanning.bestStockFor("f1", stocks)!!.id)
        assertNull(NutritionPlanning.bestStockFor("f3", stocks))
    }

    // ---- Aperçu de distribution ----

    @Test
    fun batchPreview_totalsCostAndSufficiency() {
        val feeds = listOf(feed("f1", price = 0.6), feed("f2", price = 0.4, dm = 88.0))
        val stocks = listOf(stock("s1", "f1", 100.0), stock("s2", "f2", 50.0))
        val preview = NutritionPlanning.batchPreview(
            ingredients = listOf(BatchIngredient("f1", 0.5), BatchIngredient("f2", 1.0)),
            headCount = 10, feedstuffs = feeds, stocks = stocks, selectedStocks = emptyMap(),
        )!!
        assertEquals(2, preview.rows.size)
        assertEquals(5.0, preview.rows[0].totalKg, 1e-9)
        assertEquals(10.0, preview.rows[1].totalKg, 1e-9)
        assertEquals(15.0, preview.totalAsFedKg, 1e-9)
        assertEquals(5.0 * 0.89 + 10.0 * 0.88, preview.totalDmKg, 1e-9)
        assertEquals(5.0 * 0.6 + 10.0 * 0.4, preview.totalCost!!, 1e-9)
        assertEquals(preview.totalCost!! / 10.0, preview.costPerHead!!, 1e-9)
        assertTrue(preview.allSufficient)
    }

    @Test
    fun batchPreview_insufficientStock_flagged() {
        val feeds = listOf(feed("f1", price = 0.6))
        val stocks = listOf(stock("s1", "f1", 4.0)) // besoin 5 kg
        val preview = NutritionPlanning.batchPreview(
            listOf(BatchIngredient("f1", 0.5)), 10, feeds, stocks, emptyMap(),
        )!!
        assertFalse(preview.allSufficient)
        assertFalse(preview.rows.single().sufficient)
        assertEquals(4.0, preview.rows.single().availableKg!!, 1e-9)
    }

    @Test
    fun batchPreview_cumulativeSameFeed() {
        val feeds = listOf(feed("f1"))
        val stocks = listOf(stock("s1", "f1", 8.0)) // 0,5 + 0,5 = 1 kg/j x 10 = 10 kg > 8
        val preview = NutritionPlanning.batchPreview(
            listOf(BatchIngredient("f1", 0.5), BatchIngredient("f1", 0.5)), 10, feeds, stocks, emptyMap(),
        )!!
        assertFalse(preview.allSufficient)
        assertTrue(preview.rows.none { it.sufficient })
    }

    @Test
    fun batchPreview_overrideRespected_wrongFeedIgnored() {
        val feeds = listOf(feed("f1"), feed("f2"))
        val stocks = listOf(stock("s1", "f1", 100.0), stock("s2", "f2", 100.0))
        val ok = NutritionPlanning.batchPreview(
            listOf(BatchIngredient("f1", 0.5)), 10, feeds, stocks, mapOf("f1" to "s1"),
        )!!
        assertEquals("s1", ok.rows.single().stockId)
        val wrong = NutritionPlanning.batchPreview(
            listOf(BatchIngredient("f1", 0.5)), 10, feeds, stocks, mapOf("f1" to "s2"),
        )!!
        assertNull(wrong.rows.single().stockId)
        assertFalse(wrong.allSufficient)
    }

    @Test
    fun batchPreview_unpricedFeed_costNull() {
        val feeds = listOf(feed("f1", price = null))
        val stocks = listOf(stock("s1", "f1", 100.0))
        val preview = NutritionPlanning.batchPreview(
            listOf(BatchIngredient("f1", 0.5)), 10, feeds, stocks, emptyMap(),
        )!!
        assertNull(preview.totalCost)
        assertNull(preview.costPerHead)
        assertNull(preview.rows.single().cost)
    }

    @Test
    fun batchPreview_invalidInputs_null() {
        val feeds = listOf(feed("f1"))
        val stocks = listOf(stock("s1", "f1", 100.0))
        assertNull(NutritionPlanning.batchPreview(listOf(BatchIngredient("f1", 0.5)), 0, feeds, stocks, emptyMap()))
        assertNull(NutritionPlanning.batchPreview(emptyList(), 10, feeds, stocks, emptyMap()))
    }

    // ---- Valorisation & synthèse ----

    @Test
    fun distributionCost_pricedAndUnpriced() {
        val feeds = listOf(feed("f1", price = 0.6), feed("f2", price = null))
        val stocks = listOf(stock("s1", "f1", 100.0), stock("s2", "f2", 100.0))
        assertEquals(6.0, NutritionPlanning.distributionCost(distribution("d1", "s1", 10.0, today), stocks, feeds)!!, 1e-9)
        assertNull(NutritionPlanning.distributionCost(distribution("d2", "s2", 10.0, today), stocks, feeds))
        assertNull(NutritionPlanning.distributionCost(distribution("d3", null, 10.0, today), stocks, feeds))
    }

    @Test
    fun consumptionSummary_windowAndHonestCosts() {
        val feeds = listOf(feed("f1", price = 0.6), feed("f2", price = null))
        val stocks = listOf(stock("s1", "f1", 100.0), stock("s2", "f2", 100.0))
        val distributions = listOf(
            distribution("d1", "s1", 10.0, today),                 // valorisée 6.0
            distribution("d2", "s2", 5.0, today.minusDays(29)),    // dans la fenêtre, non valorisée
            distribution("d3", "s1", 999.0, today.minusDays(30)),  // hors fenêtre
            distribution("d4", "s1", 999.0, today, deleted = true),// supprimée
        )
        val summary = NutritionPlanning.consumptionSummary(distributions, stocks, feeds, today)
        assertEquals(2, summary.distributionCount)
        assertEquals(1, summary.pricedCount)
        assertEquals(15.0, summary.totalAsFedKg, 1e-9)
        assertEquals(10.0 * 0.89 + 5.0 * 0.89, summary.totalDmKg, 1e-9)
        assertEquals(6.0, summary.valuedCost!!, 1e-9)
        assertNull(summary.costPerDay) // partiel -> pas de coût/jour trompeur
    }

    @Test
    fun consumptionSummary_fullyPriced_costPerDay() {
        val feeds = listOf(feed("f1", price = 0.6))
        val stocks = listOf(stock("s1", "f1", 100.0))
        val distributions = listOf(distribution("d1", "s1", 30.0, today))
        val summary = NutritionPlanning.consumptionSummary(distributions, stocks, feeds, today)
        assertEquals(18.0, summary.valuedCost!!, 1e-9)
        assertEquals(18.0 / 30.0, summary.costPerDay!!, 1e-9)
    }

    @Test
    fun consumptionSummary_emptyWindow() {
        val summary = NutritionPlanning.consumptionSummary(emptyList(), emptyList(), emptyList(), today)
        assertEquals(0, summary.distributionCount)
        assertNull(summary.valuedCost)
        assertNull(summary.costPerDay)
        assertEquals(today.minusDays(29), summary.from)
    }
}