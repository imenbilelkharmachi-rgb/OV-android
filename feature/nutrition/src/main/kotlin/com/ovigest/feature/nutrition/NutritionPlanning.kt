package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.StockMovementType
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate

/** LOT N2 — niveau d'autonomie d'un stock (consommation OUT tracée sur la fenêtre). */
enum class AutonomyLevel { OK, LOW, CRITICAL, UNKNOWN }

/** Autonomie estimée d'un stock : null = pas de prévision honnête possible. */
data class StockAutonomy(
    val stockId: String,
    val dailyUseKg: Double?,
    val daysLeft: Double?,
    val level: AutonomyLevel,
)

/** Ingrédient d'un aperçu de distribution (kg tel quel / jour / tête). */
data class BatchIngredient(
    val feedstuffId: String,
    val perHeadKg: Double,
)

/** Ligne d'aperçu : quantité totale pour l'effectif, stock résolu, suffisance, coût. */
data class BatchRow(
    val feedstuffId: String,
    val feedName: String,
    val perHeadKg: Double,
    val totalKg: Double,
    val stockId: String?,
    val availableKg: Double?,
    val sufficient: Boolean,
    val cost: Double?,
)

/** Aperçu COMPLET d'une distribution de ration (aucune écriture tant que non confirmé). */
data class BatchPreview(
    val headCount: Int,
    val rows: List<BatchRow>,
    val totalAsFedKg: Double,
    val totalDmKg: Double,
    val totalCost: Double?,
    val costPerHead: Double?,
    val allSufficient: Boolean,
)

/** Synthèse de consommation sur la fenêtre : coûts valorisés au prix des aliments. */
data class ConsumptionSummary(
    val from: LocalDate,
    val to: LocalDate,
    val distributionCount: Int,
    val pricedCount: Int,
    val totalAsFedKg: Double,
    val totalDmKg: Double,
    val valuedCost: Double?,
    val costPerDay: Double?,
)

/**
 * LOT N2 — planification PURE du module Nutrition (testée JVM, pattern GrowthAnalytics) :
 * autonomie des stocks depuis la consommation OUT tracée, aperçu de distribution de
 * ration par effectif, valorisation des distributions et synthèse de consommation.
 * Aucune écriture, aucune lecture base : les données viennent des repositories.
 *
 * Honnêteté des chiffres (aligné core/zootech) :
 * - consommation moyenne = total OUT / fenêtre fixe (30 j), jamais extrapolée ;
 * - pas de consommation tracée → autonomie null (UNKNOWN), pas de prévision inventée ;
 * - coût d'une ligne null si le prix de l'aliment manque ;
 * - synthèse : coût valorisé PARTIEL signalé (pricedCount < distributionCount),
 *   coût/jour publié uniquement si TOUTES les distributions sont valorisées.
 *
 * Complémentaire de GrowthAnalytics (IC par lot = MS/gain) : ici, coûts et logistique
 * d'alimentation au niveau du troupeau — aucun doublon fonctionnel.
 */
internal object NutritionPlanning {

    /** Fenêtre d'observation de la consommation (jours calendaires, aujourd'hui inclus). */
    const val CONSUMPTION_WINDOW_DAYS = 30L

    /** Seuils d'autonomie : commande sous 3 semaines, rupture sous 1 semaine (délais indicatifs). */
    const val AUTONOMY_CRITICAL_DAYS = 7.0
    const val AUTONOMY_LOW_DAYS = 21.0

    /**
     * Autonomie par stock actif : moyenne des mouvements OUT tracés sur [windowDays],
     * puis jours restants via le moteur zootechnique (CALCULATED). Les mouvements
     * supprimés logiquement, hors fenêtre ou d'un autre type sont exclus.
     */
    fun stockAutonomies(
        stocks: List<FeedStock>,
        outMovements: List<FeedStockMovement>,
        today: LocalDate,
        windowDays: Long = CONSUMPTION_WINDOW_DAYS,
    ): List<StockAutonomy> {
        if (windowDays < 1) return emptyList()
        val from = today.minusDays(windowDays - 1)
        val outByStock = outMovements
            .filter {
                it.deletedAt == null && it.type == StockMovementType.OUT &&
                    !it.movementDate.isBefore(from) && !it.movementDate.isAfter(today)
            }
            .groupBy { it.feedStockId }
        return stocks.filter { it.deletedAt == null }.map { stock ->
            val totalOut = outByStock[stock.id]?.sumOf { it.quantityKg } ?: 0.0
            if (totalOut <= 0.0) {
                StockAutonomy(stock.id, null, null, AutonomyLevel.UNKNOWN)
            } else {
                val dailyUse = totalOut / windowDays.toDouble()
                val days = NutritionRequirements.stockAutonomyDays(stock.quantityKg, dailyUse).valueOrNull()
                val level = when {
                    days == null -> AutonomyLevel.UNKNOWN
                    days <= AUTONOMY_CRITICAL_DAYS -> AutonomyLevel.CRITICAL
                    days <= AUTONOMY_LOW_DAYS -> AutonomyLevel.LOW
                    else -> AutonomyLevel.OK
                }
                StockAutonomy(stock.id, dailyUse, days, level)
            }
        }
    }

    /**
     * Stock actif le plus rempli d'un aliment (départage déterministe par id) —
     * MÊME règle que la sélection automatique du repository (distributeRation).
     */
    fun bestStockFor(feedstuffId: String, stocks: List<FeedStock>): FeedStock? =
        stocks.filter { it.deletedAt == null && it.feedstuffId == feedstuffId }
            .sortedWith(compareByDescending<FeedStock> { it.quantityKg }.thenBy { it.id })
            .firstOrNull()

    /**
     * Aperçu d'une distribution de ration pour [headCount] têtes. La suffisance est
     * vérifiée par stock CUMULÉ (deux ingrédients du même aliment puisent dans le même
     * stock). [selectedStocks] (aliment → stock) prime sur la sélection automatique ;
     * un stock choisi qui ne correspond pas à l'aliment est ignoré (ligne insuffisante).
     * null si effectif invalide ou ration sans ingrédient actif.
     */
    fun batchPreview(
        ingredients: List<BatchIngredient>,
        headCount: Int,
        feedstuffs: List<Feedstuff>,
        stocks: List<FeedStock>,
        selectedStocks: Map<String, String>,
    ): BatchPreview? {
        if (headCount < 1 || ingredients.isEmpty()) return null
        val feedsById = feedstuffs.associateBy { it.id }
        val stocksById = stocks.filter { it.deletedAt == null }.associateBy { it.id }
        val rows = ingredients.map { ingredient ->
            val feed = feedsById[ingredient.feedstuffId]
            val totalKg = ingredient.perHeadKg * headCount
            val stockId = selectedStocks[ingredient.feedstuffId]
                ?: bestStockFor(ingredient.feedstuffId, stocks)?.id
            val stock = stockId?.let { stocksById[it] }?.takeIf { it.feedstuffId == ingredient.feedstuffId }
            BatchRow(
                feedstuffId = ingredient.feedstuffId,
                feedName = feed?.name ?: "—",
                perHeadKg = ingredient.perHeadKg,
                totalKg = totalKg,
                stockId = stock?.id,
                availableKg = stock?.quantityKg,
                sufficient = false,
                cost = feed?.pricePerKgAsFed?.let { it * totalKg },
            )
        }
        val neededByStock = rows.filter { it.stockId != null }.groupBy { it.stockId!! }
        val checked = rows.map { row ->
            val stockId = row.stockId ?: return@map row
            val needed = neededByStock.getValue(stockId).sumOf { it.totalKg }
            val available = stocksById[stockId]?.quantityKg ?: 0.0
            row.copy(sufficient = needed.isFinite() && needed <= available)
        }
        val allPriced = checked.all { it.cost != null }
        val totalCost = if (allPriced) checked.sumOf { it.cost!! } else null
        return BatchPreview(
            headCount = headCount,
            rows = checked,
            totalAsFedKg = checked.sumOf { it.totalKg },
            totalDmKg = checked.sumOf { row ->
                val feed = feedsById[row.feedstuffId]
                if (feed == null) 0.0 else row.totalKg * feed.dryMatterPct / 100.0
            },
            totalCost = totalCost,
            costPerHead = totalCost?.let { it / headCount },
            allSufficient = checked.all { it.sufficient },
        )
    }

    /** Coût d'une distribution tracée (quantité × prix de l'aliment du stock source). */
    fun distributionCost(
        distribution: FeedDistribution,
        stocks: List<FeedStock>,
        feedstuffs: List<Feedstuff>,
    ): Double? {
        val stockId = distribution.feedStockId ?: return null
        val stock = stocks.firstOrNull { it.id == stockId && it.deletedAt == null } ?: return null
        val feed = feedstuffs.firstOrNull { it.id == stock.feedstuffId && it.deletedAt == null } ?: return null
        val price = feed.pricePerKgAsFed ?: return null
        val cost = distribution.quantityKg * price
        return cost.takeIf { it.isFinite() }
    }

    /**
     * Synthèse de consommation sur [windowDays] jours (aujourd'hui inclus) :
     * quantités distribuées, MS, coût valorisé (partiel si des prix manquent),
     * coût/jour UNIQUEMENT si toutes les distributions sont valorisées.
     */
    fun consumptionSummary(
        distributions: List<FeedDistribution>,
        stocks: List<FeedStock>,
        feedstuffs: List<Feedstuff>,
        today: LocalDate,
        windowDays: Long = CONSUMPTION_WINDOW_DAYS,
    ): ConsumptionSummary {
        val safeWindow = windowDays.coerceAtLeast(1)
        val from = today.minusDays(safeWindow - 1)
        val window = distributions.filter {
            it.deletedAt == null && !it.distributionDate.isBefore(from) && !it.distributionDate.isAfter(today)
        }
        val stocksById = stocks.associateBy { it.id }
        val feedsById = feedstuffs.associateBy { it.id }
        var totalAsFed = 0.0
        var totalDm = 0.0
        var valuedCost = 0.0
        var priced = 0
        window.forEach { d ->
            totalAsFed += d.quantityKg
            val feed = d.feedStockId?.let { stocksById[it] }?.let { feedsById[it.feedstuffId] }
            if (feed != null) {
                totalDm += d.quantityKg * feed.dryMatterPct / 100.0
                val price = feed.pricePerKgAsFed
                if (price != null) {
                    valuedCost += d.quantityKg * price
                    priced++
                }
            }
        }
        val fullyPriced = window.isNotEmpty() && priced == window.size
        return ConsumptionSummary(
            from = from,
            to = today,
            distributionCount = window.size,
            pricedCount = priced,
            totalAsFedKg = totalAsFed,
            totalDmKg = totalDm,
            valuedCost = valuedCost.takeIf { it.isFinite() && priced > 0 },
            costPerDay = if (fullyPriced) (valuedCost / safeWindow.toDouble()).takeIf { it.isFinite() } else null,
        )
    }
}