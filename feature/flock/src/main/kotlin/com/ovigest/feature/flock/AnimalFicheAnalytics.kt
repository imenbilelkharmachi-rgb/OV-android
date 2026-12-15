package com.ovigest.feature.flock

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import java.time.LocalDate

/**
 * LOT FICHE 360 — moteur PUR de la fiche animal (testé JVM, pattern EconomicsAnalytics).
 *
 * Périmètre STRICTEMENT distinct des moteurs existants (aucune duplication) :
 *  - EconomicsAnalytics (feature/economics) : rentabilité du TROUPEAU sur une PÉRIODE
 *    (gain vif, planchers, prix réalisés, top 10 marges liées) ;
 *  - AnimalFicheAnalytics : historique INDIVIDUEL COMPLET d'un animal (toutes dates),
 *    coût d'achat / produit de vente liés, ventilation par catégorie, production physique.
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 *  - supprimés logiques (tombstones) exclus partout ;
 *  - champ null = non renseigné / non calculable → « — » à l'affichage, jamais inventé ;
 *  - aucun prix /kg inventé : l'estimation de prix de vente reste dans EconomicsAnalytics.
 */

/** Total par catégorie pour la fiche (historique complet lié). */
data class AnimalCategoryTotal(
    val category: TransactionCategory,
    val total: Double,
    val count: Int,
)

/** Synthèse économique INDIVIDUELLE (toutes les transactions liées actives, hors période). */
data class AnimalEconomicsSummary(
    val income: Double = 0.0,
    val expenses: Double = 0.0,
    val margin: Double = 0.0,
    val transactionCount: Int = 0,
    /** Σ dépenses ANIMAL_PURCHASE liées ; null si aucune (jamais un coût supposé). */
    val purchaseCost: Double? = null,
    /** Σ recettes ANIMAL_SALE liées ; null si aucune. */
    val saleProceeds: Double? = null,
    /** Date de la vente liée la plus récente ; null si aucune. */
    val lastSaleDate: LocalDate? = null,
    val incomeByCategory: List<AnimalCategoryTotal> = emptyList(),
    val expensesByCategory: List<AnimalCategoryTotal> = emptyList(),
    val firstTransactionDate: LocalDate? = null,
    val lastTransactionDate: LocalDate? = null,
)

/** Synthèse production INDIVIDUELLE (tontes + traites, historique complet). */
data class AnimalProductionSummary(
    val shearings: List<ShearingRecord> = emptyList(),
    val milk: List<MilkRecord> = emptyList(),
    val woolTotalKg: Double = 0.0,
    /** Toison moyenne sur les tontes à poids positif ; null si aucune. */
    val woolAverageKg: Double? = null,
    /** Tontes réellement vendues (saleTransactionId non nul — jointure existante). */
    val soldShearingCount: Int = 0,
    val milkTotalLiters: Double = 0.0,
    /** Jours DISTINCTS avec traite positive (deux traites le même jour = un jour). */
    val milkRecordedDays: Int = 0,
    /** Litres / jour enregistré ; null si aucun jour (jamais de division par zéro). */
    val milkAvgPerRecordedDay: Double? = null,
)

internal object AnimalFicheAnalytics {

    /** Agrégats économiques individuels. Tombstones exclus ; listes triées total décroissant. */
    fun economics(transactions: List<FinancialTransaction>): AnimalEconomicsSummary {
        val active = transactions.filter { it.deletedAt == null }
        if (active.isEmpty()) return AnimalEconomicsSummary()
        val income = active.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = active.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val purchases = active.filter {
            it.type == TransactionType.EXPENSE && it.category == TransactionCategory.ANIMAL_PURCHASE
        }
        val sales = active.filter {
            it.type == TransactionType.INCOME && it.category == TransactionCategory.ANIMAL_SALE
        }
        return AnimalEconomicsSummary(
            income = income,
            expenses = expenses,
            margin = income - expenses,
            transactionCount = active.size,
            purchaseCost = if (purchases.isEmpty()) null else purchases.sumOf { it.amount },
            saleProceeds = if (sales.isEmpty()) null else sales.sumOf { it.amount },
            lastSaleDate = sales.maxOfOrNull { it.transactionDate },
            incomeByCategory = categoryTotals(active, TransactionType.INCOME),
            expensesByCategory = categoryTotals(active, TransactionType.EXPENSE),
            firstTransactionDate = active.minOfOrNull { it.transactionDate },
            lastTransactionDate = active.maxOfOrNull { it.transactionDate },
        )
    }

    private fun categoryTotals(
        transactions: List<FinancialTransaction>,
        type: TransactionType,
    ): List<AnimalCategoryTotal> =
        transactions.filter { it.type == type }
            .groupBy { it.category }
            .map { (category, list) -> AnimalCategoryTotal(category, list.sumOf { it.amount }, list.size) }
            .sortedWith(compareByDescending<AnimalCategoryTotal> { it.total }.thenBy { it.category.name })

    /**
     * Production individuelle. Les listes conservent TOUTES les lignes actives (traçabilité) ;
     * les totaux ne portent que sur les quantités positives (pattern EconomicsAnalytics).
     * Moyenne lait = litres / jours DISTINCTS (jamais / nombre de lignes).
     */
    fun production(shearings: List<ShearingRecord>, milk: List<MilkRecord>): AnimalProductionSummary {
        val activeShearings = shearings.filter { it.deletedAt == null }.sortedByDescending { it.shearingDate }
        val activeMilk = milk.filter { it.deletedAt == null }.sortedByDescending { it.recordDate }
        val positiveShearings = activeShearings.filter { it.fleeceWeightKg > 0.0 }
        val positiveMilk = activeMilk.filter { it.quantityLiters > 0.0 }
        val woolTotal = positiveShearings.sumOf { it.fleeceWeightKg }
        val milkTotal = positiveMilk.sumOf { it.quantityLiters }
        val recordedDays = positiveMilk.map { it.recordDate }.distinct().size
        return AnimalProductionSummary(
            shearings = activeShearings,
            milk = activeMilk,
            woolTotalKg = woolTotal,
            woolAverageKg = if (positiveShearings.isEmpty()) null else woolTotal / positiveShearings.size,
            soldShearingCount = activeShearings.count { it.saleTransactionId != null },
            milkTotalLiters = milkTotal,
            milkRecordedDays = recordedDays,
            milkAvgPerRecordedDay = if (recordedDays == 0) null else milkTotal / recordedDays,
        )
    }
}