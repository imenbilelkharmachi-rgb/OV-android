package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * Tonte individuelle.
 *
 * LOT FINAL — [saleTransactionId] relie la tonte à la recette WOOL_SALE qui l'a vendue
 * (FK RESTRICT, pattern maintenance_tasks.transactionId). Une tonte liée est « vendue » ;
 * l'annulation de la recette DÉLIE la tonte (EconomicsRepositoryImpl.deleteTransaction).
 *
 * Champ ADDITIF placé EN FIN de constructeur avec défaut null : tous les appels
 * positionnels existants (modules et tests instrumentés) restent source-compatibles.
 */
data class ShearingRecord(
    val id: String,
    val animalId: String,
    val shearingDate: LocalDate,
    val fleeceWeightKg: Double,
    val quality: WoolQuality = WoolQuality.MEDIUM,
    val stapleLengthCm: Double? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
    val saleTransactionId: String? = null,
)

/**
 * Traite individuelle.
 *
 * LOT FINAL — [lactationDay] est désormais RENSEIGNÉ (dérivé des agnelages réels par
 * ProductionAnalytics) et [session] distingue matin / soir / traite unique.
 * Deux enregistrements le même jour restent légitimes : ils se cumulent (ProductionMetrics).
 * Champ ADDITIF en fin avec défaut null : compatibilité ascendante intégrale.
 */
data class MilkRecord(
    val id: String,
    val animalId: String,
    val recordDate: LocalDate,
    val quantityLiters: Double,
    val fatPct: Double? = null,
    val proteinPct: Double? = null,
    val lactationDay: Int? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
    val session: MilkSession? = null,
)

/**
 * LOT FINAL — Livraison / vente de lait (registre de traçabilité laitière).
 *
 * Prix tracé de bout en bout : [basePricePerLiter] SAISI + bonuses par point TB/TP SAISIS
 * → [pricePerLiter] final calculé par ProductionMetrics.modulatedMilkPricePerLiter
 * (références sourcées TB 7,0 % / TP 5,5 %, INRA/FAO).
 * [amount] = litres × prix final, RECALCULÉ côté repository : aucun montant incohérent en base.
 * [transactionId] : recette MILK_SALE liée si la livraison est vendue ; null sinon
 * (transformation à la ferme / consommation : aucune recette inventée).
 */
data class MilkDelivery(
    val id: String,
    val deliveryDate: LocalDate,
    val partnerId: String? = null,
    val liters: Double,
    val fatPct: Double? = null,
    val proteinPct: Double? = null,
    val basePricePerLiter: Double,
    val fatBonusPerPoint: Double? = null,
    val proteinBonusPerPoint: Double? = null,
    val pricePerLiter: Double,
    val amount: Double,
    val currency: String,
    val transactionId: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)