package com.ovigest.feature.economics

import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.repository.CategoryTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * E3 — exactitude des règles de planification (budget vs réel, projection gardée,
 * carnet de prix, parsing). Exécution : ./gradlew :feature:economics:testDebugUnitTest
 */
class EconomicsPlanningTest {
    private val today = LocalDate.of(2026, 11, 30)

    // ---- Parsing ----
    @Test fun parsePositive_commaOrPoint_positiveOnly() {
        assertEquals(12.5, EconomicsPlanning.parsePositive("12,5")!!, 1e-9)
        assertEquals(12.5, EconomicsPlanning.parsePositive(" 12.5 ")!!, 1e-9)
        assertNull(EconomicsPlanning.parsePositive("0"))
        assertNull(EconomicsPlanning.parsePositive("-1"))
        assertNull(EconomicsPlanning.parsePositive("abc"))
        assertNull(EconomicsPlanning.parsePositive(""))
        assertNull(EconomicsPlanning.parsePositive("NaN"))
        assertNull(EconomicsPlanning.parsePositive("Infinity"))
    }

    @Test fun parseNonNegative_zeroAllowed() {
        assertEquals(0.0, EconomicsPlanning.parseNonNegative("0")!!, 1e-9)
        assertEquals(500.0, EconomicsPlanning.parseNonNegative("500")!!, 1e-9)
        assertNull(EconomicsPlanning.parseNonNegative("-0,5"))
        assertNull(EconomicsPlanning.parseNonNegative(""))
    }

    // ---- Budget vs réel ----
    @Test fun budgetRows_overBudgetFirst_nullBudgetLast() {
        val budgets = mapOf(
            TransactionCategory.FEED to 500.0,
            TransactionCategory.VETERINARY to 200.0,
        )
        val actual = listOf(
            CategoryTotal(TransactionCategory.FEED, 600.0),
            CategoryTotal(TransactionCategory.OTHER, 50.0),
        )
        val rows = EconomicsPlanning.budgetRows(budgets, actual)
        assertEquals(3, rows.size)
        assertEquals(TransactionCategory.FEED, rows[0].category)
        assertTrue(rows[0].overBudget)
        assertEquals(120.0, rows[0].usagePercent!!, 1e-9)
        assertEquals(-100.0, rows[0].remaining!!, 1e-9)
        val vet = rows.first { it.category == TransactionCategory.VETERINARY }
        assertEquals(0.0, vet.spent, 1e-9)
        assertEquals(200.0, vet.remaining!!, 1e-9)
        assertFalse(vet.overBudget)
        val other = rows.first { it.category == TransactionCategory.OTHER }
        assertNull(other.monthlyBudget)
        assertNull(other.usagePercent)
        assertNull(other.remaining)
        assertFalse(other.overBudget)
        assertEquals(TransactionCategory.OTHER, rows.last().category)
    }

    @Test fun budgetRows_empty_isEmpty() {
        assertTrue(EconomicsPlanning.budgetRows(emptyMap(), emptyList()).isEmpty())
    }

    // ---- Projection : garde-fous ----
    @Test fun projection_nullWithoutCashOrBudget() {
        assertNull(EconomicsPlanning.cashFlowProjection(today, null, mapOf(TransactionCategory.FEED to 100.0), emptyList()))
        assertNull(EconomicsPlanning.cashFlowProjection(today, 1000.0, emptyMap(), emptyList()))
        assertNull(EconomicsPlanning.cashFlowProjection(today, -1.0, mapOf(TransactionCategory.FEED to 100.0), emptyList()))
    }

    // ---- Projection : nominale ----
    @Test fun projection_sixMonths_salesAppliedToRightMonth_negativeBalanceValid() {
        val sales = listOf(LocalDate.of(2027, 1, 15) to 900.0)
        val projection = EconomicsPlanning.cashFlowProjection(
            today, 500.0, mapOf(TransactionCategory.FEED to 300.0), sales,
        )!!
        assertEquals(6, projection.size)
        assertEquals(YearMonth.of(2026, 12), projection[0].month)
        assertEquals(200.0, projection[0].balance, 1e-9)   // 500 − 300
        assertEquals(-100.0, projection[1].balance, 1e-9)  // 200 − 300 (creux : résultat valide)
        assertEquals(YearMonth.of(2027, 1), projection[2].month)
        assertEquals(900.0, projection[2].expectedIncome, 1e-9)
        assertEquals(500.0, projection[2].balance, 1e-9)   // −100 + 900 − 300
        assertEquals(300.0, projection[5].plannedExpense, 1e-9)
    }

    @Test fun projection_noSales_decreasesEveryMonth() {
        val projection = EconomicsPlanning.cashFlowProjection(
            today, 1000.0,
            mapOf(TransactionCategory.FEED to 200.0, TransactionCategory.VETERINARY to 50.0),
            emptyList(),
        )!!
        assertEquals(750.0, projection[0].balance, 1e-9)
        assertEquals(-500.0, projection[5].balance, 1e-9)
        assertTrue(projection.all { it.expectedIncome == 0.0 })
    }

    // ---- Carnet de prix ----
    @Test fun priceStats_groupedCaseInsensitive_latestAndMean() {
        val d1 = today.minusDays(30)
        val d2 = today.minusDays(7)
        val entries = listOf(
            PriceEntryUi("1", d1, "Agneau vif", "kg", 28.0),
            PriceEntryUi("2", d2, "agneau vif", "KG", 32.0),
            PriceEntryUi("3", d2, "Laine", "kg", 2.0),
        )
        val stats = EconomicsPlanning.priceStats(entries)
        assertEquals(2, stats.size)
        val lamb = stats.first { it.product.equals("agneau vif", ignoreCase = true) }
        assertEquals(2, lamb.count)
        assertEquals(32.0, lamb.latestPrice, 1e-9)
        assertEquals(d2, lamb.latestDate)
        assertEquals(30.0, lamb.meanPrice, 1e-9)
    }

    @Test fun priceStats_empty_isEmpty() {
        assertTrue(EconomicsPlanning.priceStats(emptyList()).isEmpty())
    }
}