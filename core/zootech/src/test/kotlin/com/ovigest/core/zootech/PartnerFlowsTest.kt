package com.ovigest.core.zootech

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PartnerType
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT C5 — moteur pur de flux partenaires (partagé Économie / Communication). */
class PartnerFlowsTest {

    private val now: Instant = Instant.parse("2026-12-01T10:00:00Z")
    private val d1: LocalDate = LocalDate.of(2026, 10, 1)
    private val d2: LocalDate = LocalDate.of(2026, 11, 15)

    private fun partner(id: String, deleted: Boolean = false) = Partner(
        id = id, name = "P-$id", type = PartnerType.OTHER,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private fun tx(
        id: String,
        partnerId: String?,
        type: TransactionType,
        amount: Double,
        date: LocalDate = d1,
        deleted: Boolean = false,
    ) = FinancialTransaction(
        id = id, type = type, category = TransactionCategory.OTHER, transactionDate = date,
        amount = amount, currency = "TND", label = id, partnerId = partnerId,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    @Test
    fun `summarize calcule revenus depenses net compte et derniere date`() {
        val flows = PartnerFlows.summarize(
            listOf(partner("a")),
            listOf(
                tx("1", "a", TransactionType.INCOME, 500.0, d1),
                tx("2", "a", TransactionType.EXPENSE, 120.0, d2),
                tx("3", "a", TransactionType.INCOME, 80.0, d2),
            ),
        )
        assertEquals(1, flows.size)
        val f = flows[0]
        assertEquals(580.0, f.income, 1e-9)
        assertEquals(120.0, f.expenses, 1e-9)
        assertEquals(460.0, f.net, 1e-9)
        assertEquals(3, f.transactionCount)
        assertEquals(d2, f.lastTransactionDate)
    }

    @Test
    fun `tombstones exclus des deux cotes`() {
        val flows = PartnerFlows.summarize(
            listOf(partner("a"), partner("b", deleted = true)),
            listOf(
                tx("1", "a", TransactionType.INCOME, 100.0),
                tx("2", "a", TransactionType.INCOME, 999.0, deleted = true),
                tx("3", "b", TransactionType.INCOME, 700.0),
            ),
        )
        assertEquals(listOf("a"), flows.map { it.partnerId })
        assertEquals(100.0, flows[0].income, 1e-9)
        assertEquals(1, flows[0].transactionCount)
    }

    @Test
    fun `ordre des partenaires conserve et partenaire sans transaction a des zeros honnetes`() {
        val flows = PartnerFlows.summarize(
            listOf(partner("z"), partner("a")),
            listOf(tx("1", "a", TransactionType.EXPENSE, 40.0)),
        )
        assertEquals(listOf("z", "a"), flows.map { it.partnerId })
        assertEquals(0.0, flows[0].income, 1e-9)
        assertEquals(0.0, flows[0].expenses, 1e-9)
        assertEquals(0, flows[0].transactionCount)
        assertNull(flows[0].lastTransactionDate)
    }

    @Test
    fun `net negatif est un resultat valide`() {
        val f = PartnerFlows.forPartner("a", listOf(tx("1", "a", TransactionType.EXPENSE, 90.0)))
        assertEquals(-90.0, f.net, 1e-9)
        assertTrue(f.transactionCount == 1)
    }

    @Test
    fun `forPartner ignore les transactions d autres partenaires et sans partenaire`() {
        val f = PartnerFlows.forPartner(
            "a",
            listOf(
                tx("1", "a", TransactionType.INCOME, 10.0),
                tx("2", "b", TransactionType.INCOME, 20.0),
                tx("3", null, TransactionType.INCOME, 30.0),
            ),
        )
        assertEquals(10.0, f.income, 1e-9)
        assertEquals(1, f.transactionCount)
    }

    @Test
    fun `forPartner et summarize sont coherents`() {
        val txs = listOf(
            tx("1", "a", TransactionType.INCOME, 10.0, d1),
            tx("2", "a", TransactionType.EXPENSE, 4.0, d2),
        )
        val viaList = PartnerFlows.summarize(listOf(partner("a")), txs).single()
        val viaOne = PartnerFlows.forPartner("a", txs)
        assertEquals(viaList, viaOne)
    }
}