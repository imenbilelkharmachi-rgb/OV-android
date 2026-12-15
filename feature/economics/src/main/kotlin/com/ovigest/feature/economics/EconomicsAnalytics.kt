package com.ovigest.feature.economics

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.repository.CategoryTotal
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.PartnerFlows
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT E1/E2 — analyse PURE du module Économie (testée JVM, pattern ProductionAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - dénominateur nul / gain nul ou négatif → null → « — » à l'affichage ;
 * - le ledger partenaire mesure des FLUX (recettes/dépenses), pas des créances :
 *   le suivi des échéances de paiement vit dans EconomicsSettlements (E6, artefacts locaux) ;
 * - prix réalisés laine/lait : CALCULÉS depuis des ventes réellement liées (saleTransactionId /
 *   transactionId) — jamais depuis des ventes supposées ;
 * - prix /kg des ventes d'animaux : ESTIMÉ via la pesée la plus proche ≤ 30 jours
 *   (fenêtre documentée, conseil growth.weigh_conditions : remplissage digestif ≈ 4 % PV).
 *
 * Activation du moteur : EconomicsMetrics.feedCostPerKgGain et breakEvenPricePerKg
 * (fonctions testées jusque-là sans appelant UI) sont désormais consommées ici.
 * E6 : EconomicsMetrics.feedCostSharePercent et revenuePerHead (dernières fonctions sans
 * appelant UI) sont activées via les paramètres additifs [income] / [aliveHeads] de
 * profitability — défauts neutres : les appels historiques restent source-compatibles.
 *
 * LOT C5 — partnerLedgers DÉLÈGUE à PartnerFlows (core/zootech) : le calcul des flux
 * partenaires devient une source unique partagée avec le module Communication
 * (fiche interlocuteur liée). Sémantique et type PartnerLedger STRICTEMENT inchangés.
 */

/** Flux cumulés par partenaire (historique complet, hors période). */
data class PartnerLedger(
    val partnerId: String,
    val income: Double,
    val expenses: Double,
    val net: Double,
    val transactionCount: Int,
    val lastTransactionDate: LocalDate?,
)

/** Marge d'un sujet lié (animal ou lot) : recettes − dépenses des transactions qui le référencent. */
data class LinkedMargin(
    val subjectId: String,
    val income: Double,
    val expenses: Double,
    val margin: Double,
    val transactionCount: Int,
)

/** Gain vif du troupeau sur la période : Σ(dernière pesée − première pesée) par animal. */
data class HerdGain(
    val totalGainKg: Double?,
    val animalSample: Int,
)

/** Prix réalisé CALCULÉ : montant / quantité, sur des opérations réellement vendues. */
data class RealizedPrice(
    val amount: Double,
    val quantity: Double,
    val pricePerUnit: Double,
    val operationCount: Int,
)

/** Prix /kg ESTIMÉ d'une vente d'animal (pesée la plus proche ≤ 30 j avant la vente). */
data class SalePriceEstimate(
    val transactionId: String,
    val animalId: String,
    val saleDate: LocalDate,
    val amount: Double,
    val weightKg: Double,
    val pricePerKg: Double,
    val weighingDate: LocalDate,
    val daysBeforeSale: Long,
)

/** Synthèse de rentabilité de la période (E2). Un champ null = non calculable (« — »). */
data class ProfitabilitySummary(
    val feedCost: Double,
    val gain: HerdGain,
    val feedCostPerKgGain: Double?,
    val woolKg: Double,
    val milkLiters: Double,
    /** Planchers INDICATIFS : toutes les charges de la période rapportées à la production
     *  de l'atelier (clé de répartition = 100 %). Convention explicite, affichée comme telle. */
    val breakEvenLivePerKg: Double?,
    val breakEvenWoolPerKg: Double?,
    val breakEvenMilkPerLiter: Double?,
    val realizedWool: RealizedPrice?,
    val realizedMilk: RealizedPrice?,
    val saleEstimates: List<SalePriceEstimate>,
    val animalMargins: List<LinkedMargin>,
    val lotMargins: List<LinkedMargin>,
    /** E6 — part de l'alimentation dans les charges de la période (%) ; null si charges nulles. */
    val feedCostSharePercent: Double? = null,
    /** E6 — revenus de la période ÷ effectif vivant actuel (convention indicative) ; null si effectif nul. */
    val revenuePerHead: Double? = null,
)

internal object EconomicsAnalytics {

    /** Fenêtre de validité d'une pesée pour estimer le poids à la vente (jours). */
    const val SALE_WEIGHT_WINDOW_DAYS = 30L
    const val MARGIN_ROWS_LIMIT = 10
    const val SALE_ESTIMATES_LIMIT = 20

    // ==================== E1 : ledger partenaires & marges liées ====================

    /**
     * Ledger par partenaire sur l'HISTORIQUE COMPLET (flux, pas créances). Ordre des partenaires conservé.
     * LOT C5 : délégation au moteur partagé PartnerFlows (core/zootech) — comportement identique.
     */
    fun partnerLedgers(partners: List<Partner>, transactions: List<FinancialTransaction>): List<PartnerLedger> =
        PartnerFlows.summarize(partners, transactions).map { flow ->
            PartnerLedger(
                partnerId = flow.partnerId,
                income = flow.income,
                expenses = flow.expenses,
                net = flow.net,
                transactionCount = flow.transactionCount,
                lastTransactionDate = flow.lastTransactionDate,
            )
        }

    /** Marges par animal (transactions liées, E1). Tri : marge croissante (pires d'abord). */
    fun animalMargins(transactions: List<FinancialTransaction>, limit: Int = MARGIN_ROWS_LIMIT): List<LinkedMargin> =
        linkedMargins(transactions, limit) { it.animalId }

    /** Marges par lot (transactions liées, E1). */
    fun lotMargins(transactions: List<FinancialTransaction>, limit: Int = MARGIN_ROWS_LIMIT): List<LinkedMargin> =
        linkedMargins(transactions, limit) { it.lotId }

    private fun linkedMargins(
        transactions: List<FinancialTransaction>,
        limit: Int,
        subjectOf: (FinancialTransaction) -> String?,
    ): List<LinkedMargin> =
        transactions.filter { it.deletedAt == null && subjectOf(it) != null }
            .groupBy { subjectOf(it)!! }
            .map { (id, list) ->
                val income = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                val expenses = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                LinkedMargin(id, income, expenses, income - expenses, list.size)
            }
            .sortedWith(compareBy({ it.margin }, { it.subjectId }))
            .take(limit)

    // ==================== E2 : gain vif, prix réalisés, planchers ====================

    /**
     * Gain vif du troupeau sur la période. Par animal : pesées de DATES DISTINCTES dans la
     * période (dernière pesée du jour retenue, pattern DashboardDomainMetrics), gain =
     * dernière − première. Aucun animal à ≥ 2 dates → total null. Un total négatif est un
     * résultat VALIDE (perte) ; les indicateurs aval le refusent alors proprement (null).
     */
    fun herdLiveGainKg(weighings: List<Weighing>, range: DateRange): HerdGain {
        val gains = weighings
            .filter { it.deletedAt == null && it.animalId != null && it.weightKg > 0.0 && range.contains(it.weighingDate) }
            .groupBy { it.animalId!! }
            .mapNotNull { (_, list) ->
                val points = list.groupBy { it.weighingDate }.toSortedMap().values.map { it.last() }
                if (points.size < 2) null else points.last().weightKg - points.first().weightKg
            }
        return HerdGain(
            totalGainKg = if (gains.isEmpty()) null else gains.sum(),
            animalSample = gains.size,
        )
    }

    /**
     * Prix réalisé de la laine (CALCULÉ) : jointure recette WOOL_SALE ↔ tontes liées
     * (shearing.saleTransactionId). Seules les tontes réellement rattachées comptent :
     * une vente sans kg lié ne produit AUCUN prix inventé.
     */
    fun realizedWoolPrice(
        periodTransactions: List<FinancialTransaction>,
        allShearings: List<ShearingRecord>,
    ): RealizedPrice? {
        val kgBySale = allShearings
            .filter { it.deletedAt == null && it.saleTransactionId != null && it.fleeceWeightKg > 0.0 }
            .groupBy { it.saleTransactionId!! }
            .mapValues { (_, list) -> list.sumOf { it.fleeceWeightKg } }
        val sales = periodTransactions.filter {
            it.deletedAt == null && it.type == TransactionType.INCOME &&
                it.category == TransactionCategory.WOOL_SALE && kgBySale[it.id] != null
        }
        if (sales.isEmpty()) return null
        val amount = sales.sumOf { it.amount }
        val kg = sales.sumOf { kgBySale[it.id]!! }
        if (kg <= 0.0) return null
        return RealizedPrice(amount, kg, amount / kg, sales.size)
    }

    /**
     * Prix réalisé du lait (CALCULÉ) : livraisons VENDUES uniquement (transactionId non nul).
     * Une livraison transformée à la ferme ne participe pas au prix de vente.
     */
    fun realizedMilkPrice(deliveries: List<MilkDelivery>): RealizedPrice? {
        val sold = deliveries.filter { it.deletedAt == null && it.transactionId != null && it.liters > 0.0 }
        if (sold.isEmpty()) return null
        val liters = sold.sumOf { it.liters }
        val amount = sold.sumOf { it.amount }
        if (liters <= 0.0) return null
        return RealizedPrice(amount, liters, amount / liters, sold.size)
    }

    /**
     * Prix /kg ESTIMÉ des ventes d'animaux : pesée la plus récente ≤ date de vente,
     * dans la fenêtre [SALE_WEIGHT_WINDOW_DAYS]. Sans pesée éligible → vente EXCLUE
     * (jamais de poids supposé). Tri : vente la plus récente d'abord.
     */
    fun estimatedSalePrices(
        periodTransactions: List<FinancialTransaction>,
        weighings: List<Weighing>,
        limit: Int = SALE_ESTIMATES_LIMIT,
    ): List<SalePriceEstimate> {
        val byAnimal = weighings
            .filter { it.deletedAt == null && it.animalId != null && it.weightKg > 0.0 }
            .groupBy { it.animalId!! }
        return periodTransactions
            .filter {
                it.deletedAt == null && it.type == TransactionType.INCOME &&
                    it.category == TransactionCategory.ANIMAL_SALE && it.animalId != null && it.amount > 0.0
            }
            .mapNotNull { tx ->
                val weighing = byAnimal[tx.animalId!!]
                    ?.filter { !it.weighingDate.isAfter(tx.transactionDate) }
                    ?.maxByOrNull { it.weighingDate }
                    ?: return@mapNotNull null
                val days = ChronoUnit.DAYS.between(weighing.weighingDate, tx.transactionDate)
                if (days > SALE_WEIGHT_WINDOW_DAYS) return@mapNotNull null
                SalePriceEstimate(
                    transactionId = tx.id,
                    animalId = tx.animalId!!,
                    saleDate = tx.transactionDate,
                    amount = tx.amount,
                    weightKg = weighing.weightKg,
                    pricePerKg = tx.amount / weighing.weightKg,
                    weighingDate = weighing.weighingDate,
                    daysBeforeSale = days,
                )
            }
            .sortedByDescending { it.saleDate }
            .take(limit)
    }

    /**
     * Assemblage E2. Les planchers réutilisent EconomicsMetrics.breakEvenPricePerKg
     * (division gardée, testée) ; l'unité métier (kg ou L) est portée par l'UI.
     * Gain nul/négatif → plancher vif et coût/kg non calculables (null), jamais un prix inventé.
     * E6 : [income] (recettes de la période) et [aliveHeads] (effectif vivant actuel)
     * activent part de l'alimentation et revenu par tête ; dénominateur nul → null (« — »).
     */
    fun profitability(
        periodTransactions: List<FinancialTransaction>,
        expenses: Double,
        expenseByCategory: List<CategoryTotal>,
        weighings: List<Weighing>,
        allShearings: List<ShearingRecord>,
        milkInPeriod: List<MilkRecord>,
        deliveriesInPeriod: List<MilkDelivery>,
        range: DateRange,
        income: Double = 0.0,
        aliveHeads: Int = 0,
    ): ProfitabilitySummary {
        val feedCost = expenseByCategory.firstOrNull { it.category == TransactionCategory.FEED }?.total ?: 0.0
        val gain = herdLiveGainKg(weighings, range)
        val woolKg = allShearings
            .filter { it.deletedAt == null && it.fleeceWeightKg > 0.0 && range.contains(it.shearingDate) }
            .sumOf { it.fleeceWeightKg }
        val milkLiters = milkInPeriod.filter { it.deletedAt == null && it.quantityLiters > 0.0 }.sumOf { it.quantityLiters }
        val gainForRatio = gain.totalGainKg ?: 0.0
        return ProfitabilitySummary(
            feedCost = feedCost,
            gain = gain,
            feedCostPerKgGain = EconomicsMetrics.feedCostPerKgGain(feedCost, gainForRatio).valueOrNull(),
            woolKg = woolKg,
            milkLiters = milkLiters,
            breakEvenLivePerKg = EconomicsMetrics.breakEvenPricePerKg(expenses, gainForRatio).valueOrNull(),
            breakEvenWoolPerKg = EconomicsMetrics.breakEvenPricePerKg(expenses, woolKg).valueOrNull(),
            breakEvenMilkPerLiter = EconomicsMetrics.breakEvenPricePerKg(expenses, milkLiters).valueOrNull(),
            realizedWool = realizedWoolPrice(periodTransactions, allShearings),
            realizedMilk = realizedMilkPrice(deliveriesInPeriod),
            saleEstimates = estimatedSalePrices(periodTransactions, weighings),
            animalMargins = animalMargins(periodTransactions),
            lotMargins = lotMargins(periodTransactions),
            feedCostSharePercent = EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull(),
            revenuePerHead = EconomicsMetrics.revenuePerHead(income, aliveHeads).valueOrNull(),
        )
    }
}