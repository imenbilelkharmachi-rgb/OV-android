package com.ovigest.feature.flock

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT FICHE 360 — tests JVM du moteur pur de la fiche animal.
 * Périmètre : historique INDIVIDUEL complet (distinct des agrégats de période d'EconomicsAnalytics).
 */
class AnimalFicheAnalyticsTest {

    private val epoch: Instant = Instant.EPOCH
    private val d1: LocalDate = LocalDate.of(2026, 1, 10)
    private val d2: LocalDate = LocalDate.of(2026, 2, 20)
    private val d3: LocalDate = LocalDate.of(2026, 3, 30)

    private fun tx(
        id: String,
        type: TransactionType,
        category: TransactionCategory,
        date: LocalDate,
        amount: Double,
        deleted: Boolean = false,
    ) = FinancialTransaction(
        id = id,
        type = type,
        category = category,
        transactionDate = date,
        amount = amount,
        currency = "TND",
        label = id,
        createdAt = epoch,
        updatedAt = epoch,
        deletedAt = if (deleted) epoch else null,
    )

    private fun shearing(
        id: String,
        date: LocalDate,
        kg: Double,
        sold: Boolean = false,
        deleted: Boolean = false,
    ) = ShearingRecord(
        id = id,
        animalId = "a1",
        shearingDate = date,
        fleeceWeightKg = kg,
        createdAt = epoch,
        updatedAt = epoch,
        deletedAt = if (deleted) epoch else null,
        saleTransactionId = if (sold) "sale_$id" else null,
    )

    private fun milk(id: String, date: LocalDate, liters: Double, deleted: Boolean = false) = MilkRecord(
        id = id,
        animalId = "a1",
        recordDate = date,
        quantityLiters = liters,
        createdAt = epoch,
        updatedAt = epoch,
        deletedAt = if (deleted) epoch else null,
    )

    // ==================== Économie ====================

    @Test
    fun economics_empty_returnsZerosAndNulls() {
        val summary = AnimalFicheAnalytics.economics(emptyList())
        assertEquals(0.0, summary.income, 0.0)
        assertEquals(0.0, summary.expenses, 0.0)
        assertEquals(0.0, summary.margin, 0.0)
        assertEquals(0, summary.transactionCount)
        assertNull(summary.purchaseCost)
        assertNull(summary.saleProceeds)
        assertNull(summary.lastSaleDate)
        assertNull(summary.firstTransactionDate)
        assertNull(summary.lastTransactionDate)
        assertTrue(summary.incomeByCategory.isEmpty())
        assertTrue(summary.expensesByCategory.isEmpty())
    }

    @Test
    fun economics_totalsAndMargin() {
        val summary = AnimalFicheAnalytics.economics(
            listOf(
                tx("i1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, d2, 100.0),
                tx("e1", TransactionType.EXPENSE, TransactionCategory.FEED, d1, 40.0),
            ),
        )
        assertEquals(100.0, summary.income, 1e-9)
        assertEquals(40.0, summary.expenses, 1e-9)
        assertEquals(60.0, summary.margin, 1e-9)
        assertEquals(2, summary.transactionCount)
        assertEquals(d1, summary.firstTransactionDate)
        assertEquals(d2, summary.lastTransactionDate)
    }

    @Test
    fun economics_excludesTombstones() {
        val summary = AnimalFicheAnalytics.economics(
            listOf(
                tx("i1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, d2, 100.0),
                tx("e1", TransactionType.EXPENSE, TransactionCategory.FEED, d1, 40.0, deleted = true),
            ),
        )
        assertEquals(100.0, summary.income, 1e-9)
        assertEquals(0.0, summary.expenses, 1e-9)
        assertEquals(1, summary.transactionCount)
    }

    @Test
    fun economics_purchaseAndSaleExtraction() {
        val summary = AnimalFicheAnalytics.economics(
            listOf(
                tx("p1", TransactionType.EXPENSE, TransactionCategory.ANIMAL_PURCHASE, d1, 200.0),
                tx("p2", TransactionType.EXPENSE, TransactionCategory.ANIMAL_PURCHASE, d2, 50.0),
                tx("s1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, d2, 300.0),
                tx("s2", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, d3, 150.0),
                tx("f1", TransactionType.EXPENSE, TransactionCategory.FEED, d2, 20.0),
            ),
        )
        assertEquals(250.0, summary.purchaseCost!!, 1e-9)
        assertEquals(450.0, summary.saleProceeds!!, 1e-9)
        assertEquals(d3, summary.lastSaleDate)
    }

    @Test
    fun economics_noPurchaseOrSale_returnsNulls() {
        val summary = AnimalFicheAnalytics.economics(
            listOf(tx("f1", TransactionType.EXPENSE, TransactionCategory.FEED, d1, 20.0)),
        )
        assertNull(summary.purchaseCost)
        assertNull(summary.saleProceeds)
        assertNull(summary.lastSaleDate)
    }

    @Test
    fun economics_categoryBreakdown_sortedByTotalDesc() {
        val summary = AnimalFicheAnalytics.economics(
            listOf(
                tx("e1", TransactionType.EXPENSE, TransactionCategory.FEED, d1, 10.0),
                tx("e2", TransactionType.EXPENSE, TransactionCategory.VETERINARY, d2, 90.0),
                tx("e3", TransactionType.EXPENSE, TransactionCategory.FEED, d3, 15.0),
            ),
        )
        assertEquals(2, summary.expensesByCategory.size)
        assertEquals(TransactionCategory.VETERINARY, summary.expensesByCategory[0].category)
        assertEquals(90.0, summary.expensesByCategory[0].total, 1e-9)
        assertEquals(TransactionCategory.FEED, summary.expensesByCategory[1].category)
        assertEquals(25.0, summary.expensesByCategory[1].total, 1e-9)
        assertEquals(2, summary.expensesByCategory[1].count)
    }

    // ==================== Production ====================

    @Test
    fun production_empty_returnsNullAverages() {
        val summary = AnimalFicheAnalytics.production(emptyList(), emptyList())
        assertEquals(0.0, summary.woolTotalKg, 0.0)
        assertNull(summary.woolAverageKg)
        assertEquals(0, summary.soldShearingCount)
        assertEquals(0.0, summary.milkTotalLiters, 0.0)
        assertEquals(0, summary.milkRecordedDays)
        assertNull(summary.milkAvgPerRecordedDay)
    }

    @Test
    fun production_woolTotalsAverageAndSoldCount() {
        val summary = AnimalFicheAnalytics.production(
            listOf(
                shearing("s1", d1, 2.0, sold = true),
                shearing("s2", d2, 3.0),
                shearing("s3", d3, 4.0, deleted = true),
            ),
            emptyList(),
        )
        assertEquals(2, summary.shearings.size)
        assertEquals(5.0, summary.woolTotalKg, 1e-9)
        assertEquals(2.5, summary.woolAverageKg!!, 1e-9)
        assertEquals(1, summary.soldShearingCount)
        assertEquals(d2, summary.shearings.first().shearingDate)
    }

    @Test
    fun production_milkDistinctDays_notRecordCount() {
        val summary = AnimalFicheAnalytics.production(
            emptyList(),
            listOf(
                milk("m1", d1, 1.0),
                milk("m2", d1, 1.5),
                milk("m3", d2, 2.0),
                milk("m4", d3, 9.0, deleted = true),
            ),
        )
        assertEquals(3, summary.milk.size)
        assertEquals(4.5, summary.milkTotalLiters, 1e-9)
        assertEquals(2, summary.milkRecordedDays)
        assertEquals(2.25, summary.milkAvgPerRecordedDay!!, 1e-9)
    }
}