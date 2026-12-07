package com.ovigest.feature.economics

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT E1 — filtres combinables, recherche, supprimés exclus. ./gradlew :feature:economics:testDebugUnitTest */
class EconomicsFiltersTest {
    private val e = Instant.EPOCH
    private val d = LocalDate.of(2026, 11, 30)

    private fun tx(
        id: String,
        type: TransactionType = TransactionType.EXPENSE,
        category: TransactionCategory = TransactionCategory.FEED,
        label: String = "Achat orge",
        partner: String? = null,
        notes: String? = null,
        deleted: Boolean = false,
    ) = FinancialTransaction(
        id, type, category, d, 100.0, "TND", label, partnerId = partner, notes = notes,
        createdAt = e, updatedAt = e, deletedAt = if (deleted) e else null,
    )

    @Test fun default_keepsAllActive_deletedExcluded() {
        val list = listOf(tx("a"), tx("b"), tx("del", deleted = true))
        assertEquals(listOf("a", "b"), EconomicsFilters.apply(list, EconomicsFilter()).map { it.id })
    }

    @Test fun typeAndCategory_combine() {
        val list = listOf(
            tx("feed", category = TransactionCategory.FEED),
            tx("vet", category = TransactionCategory.VETERINARY),
            tx("sale", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE),
        )
        assertEquals(
            listOf("feed"),
            EconomicsFilters.apply(list, EconomicsFilter(type = TransactionType.EXPENSE, category = TransactionCategory.FEED)).map { it.id },
        )
        assertEquals(
            listOf("sale"),
            EconomicsFilters.apply(list, EconomicsFilter(type = TransactionType.INCOME)).map { it.id },
        )
    }

    @Test fun partnerFilter() {
        val list = listOf(tx("a", partner = "p1"), tx("b", partner = "p2"), tx("c"))
        assertEquals(listOf("a"), EconomicsFilters.apply(list, EconomicsFilter(partnerId = "p1")).map { it.id })
    }

    @Test fun query_matchesLabelAndNotes_caseInsensitive_trimmed() {
        val list = listOf(
            tx("a", label = "Orge importé"),
            tx("b", label = "Vente", notes = "paiement ORGE au souk"),
            tx("c", label = "Vaccin"),
        )
        assertEquals(listOf("a", "b"), EconomicsFilters.apply(list, EconomicsFilter(query = "  orge ")).map { it.id })
        assertTrue(EconomicsFilters.apply(list, EconomicsFilter(query = "zzz")).isEmpty())
    }

    @Test fun isActive() {
        assertFalse(EconomicsFilter().isActive)
        assertFalse(EconomicsFilter(query = "   ").isActive)
        assertTrue(EconomicsFilter(type = TransactionType.INCOME).isActive)
        assertTrue(EconomicsFilter(category = TransactionCategory.FEED).isActive)
        assertTrue(EconomicsFilter(partnerId = "p").isActive)
        assertTrue(EconomicsFilter(query = "x").isActive)
    }
}