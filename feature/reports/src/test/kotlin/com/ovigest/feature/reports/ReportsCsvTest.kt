package com.ovigest.feature.reports

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Noyau CSV pur : échappement RFC 4180, tri, exclusions logiques, nombres invariants. */
class ReportsCsvTest {

    private val now = Instant.EPOCH

    private fun animal(code: String, deleted: Boolean = false) = Animal(
        id = code, internalCode = code, createdAt = now, updatedAt = now,
        deletedAt = if (deleted) now else null,
    )

    @Test fun escape_quotesSeparatorAndQuotes() {
        assertEquals("simple", ReportsCsv.escape("simple"))
        assertEquals("\"a;b\"", ReportsCsv.escape("a;b"))
        assertEquals("\"a\"\"b\"", ReportsCsv.escape("a\"b"))
        assertEquals("", ReportsCsv.escape(null))
    }

    @Test fun animals_filtersDeleted_sortsByCode_resolvesNames() {
        val csv = ReportsCsv.animals(
            listOf(animal("A2"), animal("A1"), animal("X", deleted = true)),
            listOf(Breed(id = "b", name = "Barbarine", createdAt = now, updatedAt = now)),
            listOf(Lot(id = "l", name = "Lot 1", createdAt = now, updatedAt = now)),
        )
        val lines = csv.trim().split("\r\n")
        assertEquals(3, lines.size) // en-tête + 2 animaux actifs
        assertTrue(lines[1].startsWith("A1"))
        assertTrue(lines[2].startsWith("A2"))
    }

    @Test fun transactions_invariantNumber_andIsoDate() {
        val t = FinancialTransaction(
            id = "t", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = LocalDate.of(2026, 1, 5), amount = 1250.5, currency = "TND",
            label = "Vente", createdAt = now, updatedAt = now,
        )
        val csv = ReportsCsv.transactions(listOf(t), emptyList())
        assertTrue(csv.contains("1250.5"))
        assertTrue(csv.contains("2026-01-05"))
    }

    @Test fun fileName_isDated() {
        assertEquals("cheptel_2026-12-08.csv", ReportsCsv.fileName("cheptel", LocalDate.of(2026, 12, 8)))
    }
}