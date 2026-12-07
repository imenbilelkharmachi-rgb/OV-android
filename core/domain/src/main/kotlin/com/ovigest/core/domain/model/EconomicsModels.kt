package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

data class Partner(
    val id: String,
    val name: String,
    val type: PartnerType = PartnerType.OTHER,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Recette/dépense. Montant en unités de [currency] (TND/DZD/MAD… selon réglages). */
data class FinancialTransaction(
    val id: String,
    val type: TransactionType,
    val category: TransactionCategory,
    val transactionDate: LocalDate,
    val amount: Double,
    val currency: String,
    val label: String,
    val partnerId: String? = null,
    val animalId: String? = null,
    val lotId: String? = null,
    val paymentMethod: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)