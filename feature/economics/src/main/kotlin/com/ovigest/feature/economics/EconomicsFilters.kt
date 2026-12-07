package com.ovigest.feature.economics

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType

/**
 * LOT E1 — filtres combinables de la liste des transactions (null/vide = ignoré).
 * Les filtres ne s'appliquent QU'À LA LISTE : les totaux et la synthèse portent
 * toujours sur la période complète (honnêteté des agrégats, caption dédiée à l'UI).
 */
data class EconomicsFilter(
    val type: TransactionType? = null,
    val category: TransactionCategory? = null,
    val partnerId: String? = null,
    val query: String = "",
) {
    val isActive: Boolean
        get() = type != null || category != null || partnerId != null || query.isNotBlank()
}

/** Filtrage PUR (testé JVM, pattern ReproductionFilters). Supprimés logiques exclus par défense. */
internal object EconomicsFilters {

    fun apply(transactions: List<FinancialTransaction>, filter: EconomicsFilter): List<FinancialTransaction> {
        val q = filter.query.trim()
        return transactions.filter { tx ->
            tx.deletedAt == null &&
                (filter.type == null || tx.type == filter.type) &&
                (filter.category == null || tx.category == filter.category) &&
                (filter.partnerId == null || tx.partnerId == filter.partnerId) &&
                (q.isEmpty() ||
                    tx.label.contains(q, ignoreCase = true) ||
                    tx.notes?.contains(q, ignoreCase = true) == true)
        }
    }
}