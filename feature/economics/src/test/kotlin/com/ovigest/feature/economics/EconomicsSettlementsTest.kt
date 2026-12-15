package com.ovigest.feature.economics

import com.ovigest.core.domain.model.TransactionCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * LOT E6 — exactitude du suivi des règlements : parsing défensif, statuts, balance âgée,
 * soldes partenaires, flux de projection, filtres, validation des règlements, intégration
 * à la projection E3 (garde-fous historiques préservés).
 * Exécution : ./gradlew :feature:economics:testDebugUnitTest
 */
class EconomicsSettlementsTest {
    private val today = LocalDate.of(2026, 11, 30)

    private fun entry(
        id: String,
        direction: String = "RECEIVABLE",
        partner: String = "p1",
        transaction: String? = null,
        label: String = id,
        total: Double = 1000.0,
        due: LocalDate = today.plusDays(10),
        payments: List<SettlementPaymentEntry> = emptyList(),
        notes: String? = null,
    ) = SettlementEntry(id, direction, partner, transaction, label, total, due.toString(), null, notes, payments)

    private fun pay(id: String, amount: Double, date: LocalDate = today) =
        SettlementPaymentEntry(id, date.toString(), amount)

    // ---- Parsing défensif ----
    @Test fun rows_invalidEntriesIgnored_neverCrash() {
        val entries = listOf(
            entry("ok"),
            entry("badDirection", direction = "FOO"),
            entry("badTotal", total = 0.0),
            entry("nanTotal", total = Double.NaN),
            entry("blankPartner", partner = " "),
            entry("blankLabel", label = " "),
            SettlementEntry("badDate", "RECEIVABLE", "p1", null, "x", 100.0, "not-a-date"),
        )
        assertEquals(listOf("ok"), EconomicsSettlements.rows(entries, today).map { it.id })
    }

    @Test fun rows_invalidPaymentsIgnored_paidClampedToTotal() {
        val e = entry(
            "e", total = 1000.0,
            payments = listOf(
                pay("p1", 600.0),
                pay("p2", 600.0),                       // excédent (fichier corrompu) : borné
                pay("bad", 0.0),                        // ignoré
                pay("nan", Double.NaN),                 // ignoré
                SettlementPaymentEntry("badDate", "???", 50.0), // ignoré
            ),
        )
        val row = EconomicsSettlements.rows(listOf(e), today).single()
        assertEquals(2, row.payments.size)
        assertEquals(1000.0, row.paidAmount, 1e-9)
        assertEquals(0.0, row.remainingAmount, 1e-9)
        assertEquals(SettlementStatus.SETTLED, row.status)
        assertNull(row.daysOverdue)
    }

    // ---- Statuts ----
    @Test fun rows_statuses_boundaries() {
        val entries = listOf(
            entry("overdue", due = today.minusDays(5)),
            entry("dueToday", due = today),
            entry("dueSoon", due = today.plusDays(30)),
            entry("open", due = today.plusDays(31)),
            entry("settled", due = today.minusDays(50), payments = listOf(pay("p", 1000.0))),
        )
        val rows = EconomicsSettlements.rows(entries, today).associateBy { it.id }
        assertEquals(SettlementStatus.OVERDUE, rows.getValue("overdue").status)
        assertEquals(5L, rows.getValue("overdue").daysOverdue)
        assertEquals(SettlementStatus.DUE_SOON, rows.getValue("dueToday").status)
        assertEquals(0L, rows.getValue("dueToday").daysUntilDue)
        assertEquals(SettlementStatus.DUE_SOON, rows.getValue("dueSoon").status)
        assertEquals(SettlementStatus.OPEN, rows.getValue("open").status)
        assertEquals(SettlementStatus.SETTLED, rows.getValue("settled").status)
        assertNull(rows.getValue("settled").daysOverdue)
        // Tri : retards d'abord, réglés en dernier.
        val order = EconomicsSettlements.rows(entries, today).map { it.id }
        assertEquals("overdue", order.first())
        assertEquals("settled", order.last())
    }

    // ---- Balance âgée ----
    @Test fun bucketFor_boundaries() {
        assertEquals(AgingBucket.NOT_DUE, EconomicsSettlements.bucketFor(null))
        assertEquals(AgingBucket.NOT_DUE, EconomicsSettlements.bucketFor(0))
        assertEquals(AgingBucket.DAYS_1_30, EconomicsSettlements.bucketFor(1))
        assertEquals(AgingBucket.DAYS_1_30, EconomicsSettlements.bucketFor(30))
        assertEquals(AgingBucket.DAYS_31_60, EconomicsSettlements.bucketFor(31))
        assertEquals(AgingBucket.DAYS_31_60, EconomicsSettlements.bucketFor(60))
        assertEquals(AgingBucket.DAYS_61_90, EconomicsSettlements.bucketFor(61))
        assertEquals(AgingBucket.DAYS_61_90, EconomicsSettlements.bucketFor(90))
        assertEquals(AgingBucket.OVER_90, EconomicsSettlements.bucketFor(91))
    }

    @Test fun summarize_totalsAgingAndPartnerBalances_settledExcluded() {
        val entries = listOf(
            entry("r1", total = 1000.0, due = today.minusDays(10), payments = listOf(pay("a", 200.0))), // rec 800, retard 10
            entry("r2", partner = "p2", total = 500.0, due = today.minusDays(40)),                     // rec 500, retard 40
            entry("r3", direction = "PAYABLE", total = 300.0, due = today.plusDays(5)),                // det 300, à échoir
            entry("r4", total = 400.0, due = today.minusDays(100), payments = listOf(pay("b", 400.0))),// réglé : exclu
        )
        val rows = EconomicsSettlements.rows(entries, today)
        val s = EconomicsSettlements.summarize(rows)
        assertEquals(1300.0, s.receivableOutstanding, 1e-9)
        assertEquals(300.0, s.payableOutstanding, 1e-9)
        assertEquals(1000.0, s.netExposure, 1e-9)
        assertEquals(1300.0, s.overdueReceivable, 1e-9)
        assertEquals(0.0, s.overduePayable, 1e-9)
        assertEquals(0.0, s.dueSoonReceivable, 1e-9)
        assertEquals(300.0, s.dueSoonPayable, 1e-9)
        assertEquals(3, s.openCount)
        assertEquals(2, s.overdueCount)
        assertEquals(1, s.settledCount)
        val b130 = s.aging.first { it.bucket == AgingBucket.DAYS_1_30 }
        assertEquals(800.0, b130.receivable, 1e-9)
        assertEquals(1, b130.count)
        val b3160 = s.aging.first { it.bucket == AgingBucket.DAYS_31_60 }
        assertEquals(500.0, b3160.receivable, 1e-9)
        val notDue = s.aging.first { it.bucket == AgingBucket.NOT_DUE }
        assertEquals(300.0, notDue.payable, 1e-9)
        assertTrue(s.aging.first { it.bucket == AgingBucket.OVER_90 }.count == 0)
        // Soldes partenaires : p1 (800 rec − 300 det), p2 (500 rec) ; exposition décroissante.
        assertEquals(listOf("p1", "p2"), s.partnerBalances.map { it.partnerId })
        val p1 = s.partnerBalances.first()
        assertEquals(800.0, p1.receivable, 1e-9)
        assertEquals(300.0, p1.payable, 1e-9)
        assertEquals(500.0, p1.net, 1e-9)
        assertEquals(1, p1.overdueCount)
    }

    @Test fun summarize_negativeNet_isValid() {
        val rows = EconomicsSettlements.rows(
            listOf(entry("d", direction = "PAYABLE", total = 900.0), entry("r", total = 100.0)),
            today,
        )
        assertEquals(-800.0, EconomicsSettlements.summarize(rows).netExposure, 1e-9)
    }

    // ---- Flux pour la projection ----
    @Test fun scheduledFlows_outstandingOnly_signed() {
        val entries = listOf(
            entry("r", total = 1000.0, due = today.plusDays(45), payments = listOf(pay("a", 200.0))),
            entry("d", direction = "PAYABLE", total = 300.0, due = today.plusDays(20)),
            entry("settled", total = 400.0, payments = listOf(pay("b", 400.0))),
        )
        val flows = EconomicsSettlements.scheduledFlows(EconomicsSettlements.rows(entries, today))
        assertEquals(2, flows.size)
        assertEquals(today.plusDays(45) to 800.0, flows.first { it.first == today.plusDays(45) })
        assertEquals(today.plusDays(20) to -300.0, flows.first { it.first == today.plusDays(20) })
    }

    // ---- Filtres ----
    @Test fun apply_filtersCombine_queryOnLabelAndNotes() {
        val entries = listOf(
            entry("a", label = "Agneaux Aïd", notes = "solde chez le chevillard"),
            entry("b", direction = "PAYABLE", label = "Orge", partner = "p2"),
            entry("c", label = "Vaccins", due = today.minusDays(3)),
        )
        val rows = EconomicsSettlements.rows(entries, today)
        assertEquals(listOf("a", "c"), EconomicsSettlements.apply(rows, SettlementFilter(direction = SettlementDirection.RECEIVABLE)).map { it.id }.sorted())
        assertEquals(listOf("c"), EconomicsSettlements.apply(rows, SettlementFilter(status = SettlementStatus.OVERDUE)).map { it.id })
        assertEquals(listOf("b"), EconomicsSettlements.apply(rows, SettlementFilter(partnerId = "p2")).map { it.id })
        assertEquals(listOf("a"), EconomicsSettlements.apply(rows, SettlementFilter(query = "  CHEVILLARD ")).map { it.id })
        assertFalse(SettlementFilter().isActive)
        assertTrue(SettlementFilter(query = "x").isActive)
    }

    // ---- Validation des règlements ----
    @Test fun validatePayment_guards() {
        assertEquals("economics_error_already_settled", EconomicsSettlements.validatePayment("100", 0.0, today, today))
        assertEquals("economics_error_amount", EconomicsSettlements.validatePayment("abc", 500.0, today, today))
        assertEquals("economics_error_amount", EconomicsSettlements.validatePayment("-5", 500.0, today, today))
        assertEquals("economics_error_payment_future", EconomicsSettlements.validatePayment("100", 500.0, today.plusDays(1), today))
        assertEquals("economics_error_payment_exceeds", EconomicsSettlements.validatePayment("500,01", 500.0, today, today))
        assertNull(EconomicsSettlements.validatePayment("500", 500.0, today, today))
        assertNull(EconomicsSettlements.validatePayment(" 200,5 ", 500.0, today.minusDays(2), today))
    }

    // ---- Intégration à la projection E3 ----
    @Test fun projection_guardsUnchanged_withSettlements() {
        val flows = listOf(today.plusDays(15) to 900.0)
        assertNull(EconomicsPlanning.cashFlowProjection(today, null, mapOf(TransactionCategory.FEED to 100.0), emptyList(), flows))
        assertNull(EconomicsPlanning.cashFlowProjection(today, 1000.0, emptyMap(), emptyList(), flows))
    }

    @Test fun projection_defaultParam_preservesHistoricalBehavior() {
        val budgets = mapOf(TransactionCategory.FEED to 300.0)
        val sales = listOf(LocalDate.of(2027, 1, 15) to 900.0)
        val historical = EconomicsPlanning.cashFlowProjection(today, 500.0, budgets, sales)!!
        val withEmpty = EconomicsPlanning.cashFlowProjection(today, 500.0, budgets, sales, emptyList())!!
        assertEquals(historical, withEmpty)
    }

    @Test fun projection_settlementsApplied_overdueClampedToFirstMonth() {
        val flows = listOf(
            LocalDate.of(2027, 1, 15) to 900.0,   // créance de janvier
            LocalDate.of(2026, 12, 10) to -200.0,  // dette de décembre
            LocalDate.of(2026, 11, 1) to 100.0,    // créance ÉCHUE : calée sur décembre
        )
        val projection = EconomicsPlanning.cashFlowProjection(
            today, 500.0, mapOf(TransactionCategory.FEED to 300.0), emptyList(), flows,
        )!!
        assertEquals(6, projection.size)
        assertEquals(YearMonth.of(2026, 12), projection[0].month)
        assertEquals(100.0, projection[0].expectedIncome, 1e-9)
        assertEquals(500.0, projection[0].plannedExpense, 1e-9)   // 300 enveloppe + 200 dette
        assertEquals(100.0, projection[0].balance, 1e-9)          // 500 + 100 − 500
        assertEquals(900.0, projection[2].expectedIncome, 1e-9)
        assertEquals(700.0, projection[2].balance, 1e-9)          // 100 + 900 − 300
        assertEquals(400.0, projection[3].balance, 1e-9)
    }
}