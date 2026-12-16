package com.ovigest.feature.economics

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT E7 — intégrité multi-devises : périmètre devise active, détail étranger, conversion
 * gardée (taux saisis, jamais de total partiel), parsing défensif.
 * ./gradlew :feature:economics:testDebugUnitTest
 */
class CurrencyIntegrityTest {
    private val e = Instant.EPOCH
    private val d = LocalDate.of(2026, 11, 30)

    private fun tx(
        id: String,
        type: TransactionType = TransactionType.EXPENSE,
        category: TransactionCategory = TransactionCategory.FEED,
        amount: Double = 100.0,
        currency: String = "TND",
        deleted: Boolean = false,
    ) = FinancialTransaction(
        id, type, category, d, amount, currency, "Tx $id",
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    private fun rate(currency: String, value: Double, date: LocalDate = d) = FxRateUi(currency, value, date)

    @Test fun active_filtersCurrencyAndDeleted() {
        val list = listOf(tx("a"), tx("b", currency = "EUR"), tx("c", deleted = true), tx("d", currency = "TND"))
        assertEquals(listOf("a", "d"), CurrencyIntegrity.active(list, "TND").map { it.id })
        assertEquals(listOf("b"), CurrencyIntegrity.active(list, "EUR").map { it.id })
    }

    @Test fun total_sumsByType_excludesDeleted() {
        val list = listOf(
            tx("i1", type = TransactionType.INCOME, amount = 500.0),
            tx("i2", type = TransactionType.INCOME, amount = 250.0),
            tx("e1", amount = 100.0),
            tx("del", type = TransactionType.INCOME, amount = 999.0, deleted = true),
        )
        assertEquals(750.0, CurrencyIntegrity.total(list, TransactionType.INCOME), 1e-9)
        assertEquals(100.0, CurrencyIntegrity.total(list, TransactionType.EXPENSE), 1e-9)
        assertEquals(0.0, CurrencyIntegrity.total(emptyList(), TransactionType.INCOME), 1e-9)
    }

    @Test fun categoryTotals_groupedAndSortedDesc() {
        val list = listOf(
            tx("f1", category = TransactionCategory.FEED, amount = 100.0),
            tx("f2", category = TransactionCategory.FEED, amount = 50.0),
            tx("v1", category = TransactionCategory.VETERINARY, amount = 200.0),
            tx("i1", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE, amount = 900.0),
            tx("del", category = TransactionCategory.FEED, amount = 999.0, deleted = true),
        )
        val rows = CurrencyIntegrity.categoryTotals(list, TransactionType.EXPENSE)
        assertEquals(listOf(TransactionCategory.VETERINARY, TransactionCategory.FEED), rows.map { it.category })
        assertEquals(listOf(200.0, 150.0), rows.map { it.total })
        assertTrue(CurrencyIntegrity.categoryTotals(list, TransactionType.INCOME).single().total == 900.0)
    }

    @Test fun foreignFlows_emptyWhenSingleCurrency() {
        val list = listOf(tx("a"), tx("b", type = TransactionType.INCOME), tx("del", currency = "EUR", deleted = true))
        assertTrue(CurrencyIntegrity.foreignFlows(list, "TND").isEmpty())
    }

    @Test fun foreignFlows_groupsCountsAndSums_excludesActiveAndDeleted() {
        val list = listOf(
            tx("t1"),
            tx("e1", currency = "EUR", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE, amount = 100.0),
            tx("e2", currency = "EUR", amount = 50.0),
            tx("u1", currency = "USD", amount = 20.0),
            tx("del", currency = "EUR", amount = 999.0, deleted = true),
        )
        val flows = CurrencyIntegrity.foreignFlows(list, "TND")
        assertEquals(listOf("EUR", "USD"), flows.map { it.currency })
        val eur = flows.first()
        assertEquals(100.0, eur.income, 1e-9)
        assertEquals(50.0, eur.expenses, 1e-9)
        assertEquals(2, eur.count)
        assertEquals(1, flows[1].count)
    }

    @Test fun parseRate_commaDotAndInvalid() {
        assertEquals(3.35, CurrencyIntegrity.parseRate(" 3,35 ")!!, 1e-9)
        assertEquals(3.35, CurrencyIntegrity.parseRate("3.35")!!, 1e-9)
        assertNull(CurrencyIntegrity.parseRate(""))
        assertNull(CurrencyIntegrity.parseRate("0"))
        assertNull(CurrencyIntegrity.parseRate("-2"))
        assertNull(CurrencyIntegrity.parseRate("abc"))
        assertNull(CurrencyIntegrity.parseRate("Infinity"))
        assertNull(CurrencyIntegrity.parseRate("1e999"))
    }

    @Test fun parseRates_defensiveAgainstCorruptedEntries() {
        val entries = mapOf(
            "EUR" to FxRateEntry(3.0, "2026-11-30"),
            "USD" to FxRateEntry(0.0, "2026-11-30"),
            "MAD" to FxRateEntry(2.0, "pas-une-date"),
            "DZD" to FxRateEntry(Double.NaN, "2026-11-30"),
            "" to FxRateEntry(2.0, "2026-11-30"),
        )
        val parsed = CurrencyIntegrity.parseRates(entries)
        assertEquals(setOf("EUR"), parsed.keys)
        assertEquals(3.0, parsed.getValue("EUR").rate, 1e-9)
        assertEquals(LocalDate.of(2026, 11, 30), parsed.getValue("EUR").date)
    }

    @Test fun conversion_nullWhenNoForeignTransaction() {
        assertNull(CurrencyIntegrity.conversion(listOf(tx("a")), "TND", mapOf("EUR" to rate("EUR", 3.0))))
        assertNull(CurrencyIntegrity.conversion(emptyList(), "TND", emptyMap()))
    }

    @Test fun conversion_missingRate_partialLinesAndNullTotals() {
        val list = listOf(
            tx("t1", type = TransactionType.INCOME, amount = 500.0),
            tx("e1", currency = "EUR", amount = 50.0),
            tx("u1", currency = "USD", amount = 20.0),
        )
        val c = CurrencyIntegrity.conversion(list, "TND", mapOf("EUR" to rate("EUR", 3.0)))!!
        assertFalse(c.isComplete)
        assertEquals(listOf("USD"), c.missingCurrencies)
        assertEquals(1, c.lines.size)
        assertEquals(150.0, c.lines.single().convertedExpenses, 1e-9)
        assertNull(c.convertedIncome)
        assertNull(c.convertedExpenses)
        assertNull(c.convertedMargin)
    }

    @Test fun conversion_complete_totalsAndMargin() {
        val list = listOf(
            tx("t1", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE, amount = 500.0),
            tx("t2", amount = 200.0),
            tx("e1", currency = "EUR", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE, amount = 100.0),
            tx("e2", currency = "EUR", amount = 50.0),
            tx("u1", currency = "USD", amount = 20.0),
        )
        val rates = mapOf("EUR" to rate("EUR", 3.0), "USD" to rate("USD", 2.5))
        val c = CurrencyIntegrity.conversion(list, "TND", rates)!!
        assertTrue(c.isComplete)
        assertTrue(c.missingCurrencies.isEmpty())
        assertEquals(2, c.lines.size)
        // 500 + 100×3.0 = 800 ; 200 + 50×3.0 + 20×2.5 = 400 ; marge = 400.
        assertEquals(800.0, c.convertedIncome!!, 1e-9)
        assertEquals(400.0, c.convertedExpenses!!, 1e-9)
        assertEquals(400.0, c.convertedMargin!!, 1e-9)
    }

    @Test fun conversion_negativeMarginIsValid() {
        val list = listOf(
            tx("t1", amount = 100.0),
            tx("e1", currency = "EUR", type = TransactionType.INCOME, amount = 10.0),
        )
        val c = CurrencyIntegrity.conversion(list, "TND", mapOf("EUR" to rate("EUR", 3.0)))!!
        assertEquals(30.0, c.convertedIncome!!, 1e-9)
        assertEquals(100.0, c.convertedExpenses!!, 1e-9)
        assertEquals(-70.0, c.convertedMargin!!, 1e-9)
    }

    @Test fun conversion_ignoresRateForActiveCurrency() {
        val list = listOf(tx("e1", currency = "EUR", amount = 50.0))
        val c = CurrencyIntegrity.conversion(list, "TND", mapOf("TND" to rate("TND", 5.0)))!!
        assertFalse(c.isComplete)
        assertEquals(listOf("EUR"), c.missingCurrencies)
        assertTrue(c.lines.isEmpty())
        assertNull(c.convertedExpenses)
    }

    @Test fun conversion_deletedForeignExcluded() {
        val list = listOf(tx("t1"), tx("del", currency = "EUR", amount = 999.0, deleted = true))
        assertNull(CurrencyIntegrity.conversion(list, "TND", emptyMap()))
    }
}