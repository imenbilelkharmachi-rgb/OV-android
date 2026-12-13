package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * Aliment. Valeurs nutritionnelles exprimées par kg de MATIÈRE SÈCHE (MS) :
 * énergie MJ/kg MS, protéines/fibres/Ca/P en % MS. Valeurs indicatives à affiner par analyse.
 */
data class Feedstuff(
    val id: String,
    val name: String,
    val category: FeedCategory,
    val dryMatterPct: Double,
    val energyMeMjPerKgDm: Double,
    val crudeProteinPctDm: Double,
    val fiberNdfPctDm: Double? = null,
    val calciumPctDm: Double? = null,
    val phosphorusPctDm: Double? = null,
    val pricePerKgAsFed: Double? = null,
    val isPreloaded: Boolean = false,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Stock d'un aliment dans un emplacement (kg tel quel). */
data class FeedStock(
    val id: String,
    val feedstuffId: String,
    val locationId: String? = null,
    val quantityKg: Double,
    val minThresholdKg: Double? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Mouvement de stock : entrée, sortie, ajustement. Traçabilité complète. */
data class FeedStockMovement(
    val id: String,
    val feedStockId: String,
    val type: StockMovementType,
    val quantityKg: Double,
    val movementDate: LocalDate,
    val unitCost: Double? = null,
    val transactionId: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class Ration(
    val id: String,
    val name: String,
    val targetCategory: AnimalCategory? = null,
    val targetPhysiologicalStatus: PhysiologicalStatus? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Ingrédient de ration : kg tel quel / jour / tête. */
data class RationIngredient(
    val id: String,
    val rationId: String,
    val feedstuffId: String,
    val quantityKgPerDay: Double,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

data class FeedDistribution(
    val id: String,
    val rationId: String? = null,
    val feedStockId: String? = null,
    val lotId: String? = null,
    val animalId: String? = null,
    val distributionDate: LocalDate,
    val quantityKg: Double,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)