package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.RationIngredient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT N3 — tests JVM purs du bilan d'alimentation et du réapprovisionnement
 * (pattern NutritionPlanningTest) : besoins, couverture, déficits, coûts honnêtes.
 */
class FeedBudgetTest {

    private val now: Instant = Instant.parse("2026-12-01T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun feed(id: String, price: Double?, dm: Double = 89.0, deleted: Boolean = false) = Feedstuff(
        id = id, name = "Aliment $id", category = FeedCategory.FORAGE,
        dryMatterPct = dm, energyMeMjPerKgDm = 10.0, crudeProteinPctDm = 10.0,
        fiberNdfPctDm = null, calciumPctDm = null, phosphorusPctDm = null,
        pricePerKgAsFed = price, isPreloaded = false, notes = null,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private fun stock(id: String, feedId: String, qty: Double, deleted: Boolean = false) = FeedStock(
        id = id, feedstuffId = feedId, locationId = null, quantityKg = qty, minThresholdKg = null,
        notes = null, createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private fun ingredient(id: String, feedId: String, qty: Double, deleted: Boolean = false) = RationIngredient(
        id = id, rationId = "r1", feedstuffId = feedId, quantityKgPerDay = qty,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    @Test
    fun compute_needsCoverageDeficitsAndCosts() {
        val feeds = listOf(feed("f1", 0.25), feed("f2", 0.55))
        val stocks = listOf(stock("s1", "f1", 200.0), stock("s2", "f2", 50.0))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0), ingredient("i2", "f2", 0.3)),
            headCount = 10, days = 30, today = today, feedstuffs = feeds, stocks = stocks,
        )!!
        assertEquals(2, summary.lines.size)
        // Tri : déficit décroissant → f1 (100 kg) avant f2 (40 kg).
        val f1 = summary.lines[0]
        assertEquals("f1", f1.feedstuffId)
        assertEquals(10.0, f1.dailyNeedKg, 1e-9)
        assertEquals(300.0, f1.horizonNeedKg, 1e-9)
        assertEquals(200.0, f1.availableKg, 1e-9)
        assertEquals(20.0, f1.coverageDays!!, 1e-9)
        assertEquals(today.plusDays(20), f1.shortageDate)
        assertEquals(100.0, f1.deficitKg, 1e-9)
        assertEquals(25.0, f1.deficitCost!!, 1e-9)
        val f2 = summary.lines[1]
        assertEquals(40.0, f2.deficitKg, 1e-9)
        assertEquals(22.0, f2.deficitCost!!, 1e-9)
        assertEquals(today.plusDays(16), f2.shortageDate) // floor(50/3) = 16
        // MS : besoin = (1,0 + 0,3) × 0,89 × 10 × 30 ; disponible = (200 + 50) × 0,89.
        assertEquals(1.3 * 0.89 * 10 * 30, summary.totalDmNeedKg, 1e-6)
        assertEquals(250.0 * 0.89, summary.totalDmAvailableKg, 1e-6)
        assertEquals(250.0 * 0.89 / (1.3 * 0.89 * 10 * 30) * 100.0, summary.dmCoveragePercent!!, 1e-6)
        assertTrue(summary.dmResolved)
        assertEquals(47.0, summary.totalDeficitCost!!, 1e-9)
        assertEquals(2, summary.deficitLineCount)
        assertEquals(2, summary.pricedDeficitCount)
        assertFalse(summary.fullyCovered)
    }

    @Test
    fun compute_duplicateFeedIngredients_merged() {
        val feeds = listOf(feed("f1", 0.25))
        val stocks = listOf(stock("s1", "f1", 1000.0))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 0.5), ingredient("i2", "f1", 0.5)),
            headCount = 1, days = 10, today = today, feedstuffs = feeds, stocks = stocks,
        )!!
        assertEquals(1, summary.lines.size)
        assertEquals(1.0, summary.lines.single().perHeadKgPerDay, 1e-9)
        assertEquals(10.0, summary.lines.single().horizonNeedKg, 1e-9)
    }

    @Test
    fun compute_fullyCovered_noDeficitNoShortageDate() {
        val feeds = listOf(feed("f1", 0.25))
        val stocks = listOf(stock("s1", "f1", 1000.0))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0)),
            headCount = 1, days = 30, today = today, feedstuffs = feeds, stocks = stocks,
        )!!
        assertTrue(summary.fullyCovered)
        assertEquals(0.0, summary.totalDeficitCost!!, 1e-9)
        assertEquals(0, summary.deficitLineCount)
        assertNull(summary.lines.single().shortageDate) // couverture 1000 j > horizon
        assertEquals(1000.0, summary.lines.single().coverageDays!!, 1e-9)
        assertEquals(0.0, summary.lines.single().deficitKg, 1e-9)
    }

    @Test
    fun compute_unpricedDeficit_honestPartialCost() {
        val feeds = listOf(feed("f1", 0.25), feed("f2", null))
        val stocks = listOf(stock("s1", "f1", 0.0), stock("s2", "f2", 0.0))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0), ingredient("i2", "f2", 1.0)),
            headCount = 1, days = 10, today = today, feedstuffs = feeds, stocks = stocks,
        )!!
        assertNull(summary.lines.first { it.feedstuffId == "f2" }.deficitCost)
        assertNull(summary.totalDeficitCost)
        assertEquals(2, summary.deficitLineCount)
        assertEquals(1, summary.pricedDeficitCount)
    }

    @Test
    fun compute_deletedStocksAndIngredients_excluded() {
        val feeds = listOf(feed("f1", 0.25))
        val stocks = listOf(stock("s1", "f1", 500.0, deleted = true))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0), ingredient("i2", "f1", 99.0, deleted = true)),
            headCount = 1, days = 10, today = today, feedstuffs = feeds, stocks = stocks,
        )!!
        assertEquals(0.0, summary.lines.single().availableKg, 1e-9)
        assertEquals(10.0, summary.lines.single().horizonNeedKg, 1e-9)
    }

    @Test
    fun compute_unresolvedFeed_dmPartial() {
        val feeds = listOf(feed("f1", 0.25))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0), ingredient("i2", "ghost", 1.0)),
            headCount = 1, days = 10, today = today, feedstuffs = feeds, stocks = emptyList(),
        )!!
        assertFalse(summary.dmResolved)
        assertNull(summary.dmCoveragePercent)
        assertEquals("—", summary.lines.first { it.feedstuffId == "ghost" }.feedName)
        // MS du seul aliment résolu : 1,0 × 0,89 × 1 × 10.
        assertEquals(0.89 * 10, summary.totalDmNeedKg, 1e-6)
    }

    @Test
    fun compute_invalidInputs_null() {
        val feeds = listOf(feed("f1", 0.25))
        val ingredients = listOf(ingredient("i1", "f1", 1.0))
        assertNull(FeedBudget.compute(ingredients, 0, 30, today, feeds, emptyList()))
        assertNull(FeedBudget.compute(ingredients, 1, 0, today, feeds, emptyList()))
        assertNull(FeedBudget.compute(ingredients, 1, FeedBudget.MAX_HORIZON_DAYS + 1, today, feeds, emptyList()))
        assertNull(FeedBudget.compute(emptyList(), 1, 30, today, feeds, emptyList()))
        assertNull(FeedBudget.compute(listOf(ingredient("i1", "f1", 0.0)), 1, 30, today, feeds, emptyList()))
    }

    @Test
    fun compute_deletedFeed_lineKeptButDmPartial() {
        val feeds = listOf(feed("f1", 0.25, deleted = true))
        val summary = FeedBudget.compute(
            ingredients = listOf(ingredient("i1", "f1", 1.0)),
            headCount = 1, days = 10, today = today, feedstuffs = feeds, stocks = emptyList(),
        )!!
        assertFalse(summary.dmResolved)
        assertNull(summary.lines.single().deficitCost) // prix introuvable (aliment supprimé)
        assertEquals("—", summary.lines.single().feedName)
    }

    // ==================== Réapprovisionnement ====================

    @Test
    fun reorder_suggestionFromObservedUse() {
        val feeds = listOf(feed("f1", 0.25))
        val suggestion = FeedBudget.reorderSuggestion(stock("s1", "f1", 30.0), 2.0, feeds)!!
        assertEquals("s1", suggestion.stockId)
        assertEquals(30.0, suggestion.quantityKg, 1e-9) // 2 × 30 − 30
        assertEquals(7.5, suggestion.estimatedCost!!, 1e-9)
    }

    @Test
    fun reorder_roundedUpToWholeKg() {
        val feeds = listOf(feed("f1", 0.25))
        val suggestion = FeedBudget.reorderSuggestion(stock("s1", "f1", 30.2), 2.0, feeds)!!
        assertEquals(30.0, suggestion.quantityKg, 1e-9) // ceil(29.8)
    }

    @Test
    fun reorder_noSuggestion_whenCoveredUnknownOrTiny() {
        val feeds = listOf(feed("f1", 0.25))
        assertNull(FeedBudget.reorderSuggestion(stock("s1", "f1", 100.0), 2.0, feeds)) // déjà couvert
        assertNull(FeedBudget.reorderSuggestion(stock("s1", "f1", 30.0), null, feeds)) // conso inconnue
        assertNull(FeedBudget.reorderSuggestion(stock("s1", "f1", 30.0), 0.0, feeds))
        assertNull(FeedBudget.reorderSuggestion(stock("s1", "f1", 59.9), 2.0, feeds)) // besoin 0,1 kg < seuil
        assertNull(FeedBudget.reorderSuggestion(stock("s1", "f1", 30.0, deleted = true), 2.0, feeds))
    }

    @Test
    fun reorder_unpricedFeed_costNull() {
        val feeds = listOf(feed("f1", null))
        val suggestion = FeedBudget.reorderSuggestion(stock("s1", "f1", 30.0), 2.0, feeds)!!
        assertEquals(30.0, suggestion.quantityKg, 1e-9)
        assertNull(suggestion.estimatedCost)
    }
}