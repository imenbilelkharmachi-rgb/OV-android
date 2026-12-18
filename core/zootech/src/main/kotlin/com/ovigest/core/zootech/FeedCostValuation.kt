package com.ovigest.core.zootech

import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.StockMovementType
import java.time.LocalDate

/**
 * LOT E8 — valorisation RÉELLE des aliments (pur, JVM, déterministe, partagé).
 *
 * Problème économique : tous les moteurs de coût de l'app (ration conseillée, autonomie,
 * scénarios de vente, attribution par animal) valorisent l'aliment au prix CATALOGUE
 * (Feedstuff.pricePerKgAsFed). Les prix d'achat RÉELS saisis à l'achat
 * (recordFeedPurchase → feed_stock_movements.unitCost) n'étaient jamais consommés.
 * En contexte tunisien/nord-africain (volatilité orge/concentré), l'écart catalogue ↔ réel
 * fausse marges, seuils de rentabilité et décisions de vente.
 *
 * Méthode DOCUMENTÉE (honnête, aucune donnée inventée) :
 *  - CMP GLISSANT par aliment = moyenne pondérée par les quantités des achats IN valorisés
 *    (unitCost saisi, fini, ≥ 0) de DATE ≤ date évaluée, tous emplacements cumulés
 *    (convention identique à FeedInventoryPlanner). Ce n'est PAS un CUMP perpétuel avec
 *    reconstitution des stocks initiaux : un stock créé sans mouvement IN valorisé n'a
 *    pas de coût réel connu → repli catalogue (ESTIMÉ) ou non valorisé, jamais un prix inventé.
 *  - unitCost = 0 est une valeur VALIDÉE (aliment produit à la ferme, coût nul explicite) ;
 *    null = non renseigné (jamais confondu avec zéro).
 *  - Hiérarchie de valorisation d'une distribution : CMP réel à la date (ACTUAL) →
 *    prix catalogue (CATALOG, estimé) → null (UNPRICED). Aliment non résolu via le stock
 *    (stock supprimé/logiquement effacé ou absent) → UNRESOLVED, compté, jamais valorisé.
 *  - Supprimés logiques exclus partout (tombstones = sync, jamais les statistiques).
 *  - Totaux honnêtes : totalStockValue / consumptionCostTotal null dès qu'une ligne
 *    active non nulle n'est pas valorisable ; les sommes partielles et compteurs restent
 *    publiés pour que l'UI affiche la couverture réelle.
 *
 * Entrées attendues : [valuedInMovements] = mouvements IN actifs avec unitCost non nul
 * (filtrage défensif répété ici). Les mouvements d'un stock SUPPRIMÉ logiquement ne sont
 * pas résolubles (observeStocks ne renvoie que les stocks actifs) : comptés dans
 * unresolvedMovementCount, documenté comme lacune et non comme coût nul.
 */
object FeedCostValuation {

    /** Base de valorisation publiée pour chaque ligne (badge UI, niveau de preuve). */
    enum class CostBasis { ACTUAL, CATALOG, UNPRICED, UNRESOLVED }

    /** Historique d'achats RÉELS d'un aliment (mouvements IN valorisés, résolus). */
    data class FeedPurchaseCost(
        val feedstuffId: String,
        val feedName: String,
        val purchasedKg: Double,
        val purchaseTotal: Double,
        /** CMP historique complet (Σ montant / Σ kg). */
        val averageCostPerKg: Double,
        val lastCostPerKg: Double,
        val lastPurchaseDate: LocalDate,
        val purchaseCount: Int,
        val catalogPricePerKg: Double?,
        /** Dérive du DERNIER prix réel vs catalogue (%) ; null si catalogue inconnu ou nul. */
        val driftPercent: Double?,
    )

    /** Distribution valorisée (fenêtre d'analyse), base explicite. */
    data class ValuedDistribution(
        val distributionId: String,
        val feedstuffId: String?,
        val lotId: String?,
        val animalId: String?,
        val distributionDate: LocalDate,
        val quantityKg: Double,
        val cost: Double?,
        val basis: CostBasis,
    )

    /** Valorisation du stock ACTUEL d'un aliment (tous emplacements cumulés). */
    data class StockValuation(
        val feedstuffId: String,
        val feedName: String,
        val quantityKg: Double,
        val unitCost: Double?,
        val basis: CostBasis,
        val value: Double?,
    )

    /** Synthèse complète : achats réels, stock valorisé, consommation valorisée, couverture. */
    data class FeedCostSummary(
        val purchases: List<FeedPurchaseCost>,
        val stockValuations: List<StockValuation>,
        /** null dès qu'un stock actif non nul n'est pas valorisable (jamais un total inventé). */
        val totalStockValue: Double?,
        /** Somme PARTIELLE des stocks valorisés (toujours publiée, couverture via compteurs). */
        val valuedStockValue: Double,
        val unpricedStockCount: Int,
        val valuedDistributions: List<ValuedDistribution>,
        /** null dès qu'une distribution de la fenêtre n'est pas valorisable. */
        val consumptionCostTotal: Double?,
        val consumptionActualCost: Double,
        val consumptionCatalogCost: Double,
        val distributionCount: Int,
        val actualCount: Int,
        val catalogCount: Int,
        val unpricedCount: Int,
        val unresolvedCount: Int,
        val unresolvedMovementCount: Int,
    )

    /** Série d'achats triée + sommes préfixées : CMP à toute date en O(log n). */
    private class PurchaseSeries(entries: List<Triple<LocalDate, Double, Double>>) {
        private val sorted = entries.sortedBy { it.first }
        val dates: List<LocalDate> = sorted.map { it.first }
        private val prefixQty = DoubleArray(sorted.size + 1)
        private val prefixValue = DoubleArray(sorted.size + 1)
        val lastCostPerKg: Double = sorted.last().third
        val lastDate: LocalDate = sorted.last().first
        val count: Int = sorted.size

        init {
            sorted.forEachIndexed { i, (_, qty, value) ->
                prefixQty[i + 1] = prefixQty[i] + qty
                prefixValue[i + 1] = prefixValue[i] + value
            }
        }

        val totalQty: Double get() = prefixQty[sorted.size]
        val totalValue: Double get() = prefixValue[sorted.size]

        /** CMP des achats de date ≤ [date] ; null si aucun achat antérieur. */
        fun costAt(date: LocalDate): Double? {
            var lo = 0
            var hi = dates.size
            while (lo < hi) {
                val mid = (lo + hi) / 2
                if (!dates[mid].isAfter(date)) lo = mid + 1 else hi = mid
            }
            if (lo == 0) return null
            val qty = prefixQty[lo]
            return if (qty > 0.0) prefixValue[lo] / qty else null
        }
    }

    fun summarize(
        feedstuffs: List<Feedstuff>,
        stocks: List<FeedStock>,
        valuedInMovements: List<FeedStockMovement>,
        distributions: List<FeedDistribution>,
        range: DateRange,
        today: LocalDate,
    ): FeedCostSummary {
        val feedsById = feedstuffs.filter { it.deletedAt == null }.associateBy { it.id }
        val activeStocks = stocks.filter { it.deletedAt == null && it.quantityKg.isFinite() && it.quantityKg >= 0.0 }
        val stockById = activeStocks.associateBy { it.id }

        // ---- Achats réels résolus (aliment via stock actif) ----
        val entriesByFeed = mutableMapOf<String, MutableList<Triple<LocalDate, Double, Double>>>()
        var unresolvedMovements = 0
        valuedInMovements.forEach { m ->
            val cost = m.unitCost
            if (m.deletedAt != null || m.type != StockMovementType.IN || cost == null ||
                !cost.isFinite() || cost < 0.0 || !m.quantityKg.isFinite() || m.quantityKg <= 0.0
            ) return@forEach
            val feedId = stockById[m.feedStockId]?.feedstuffId
            if (feedId == null || feedsById[feedId] == null) {
                unresolvedMovements++
                return@forEach
            }
            entriesByFeed.getOrPut(feedId) { mutableListOf() }
                .add(Triple(m.movementDate, m.quantityKg, m.quantityKg * cost))
        }
        val seriesByFeed = entriesByFeed.mapValues { (_, list) -> PurchaseSeries(list) }

        val purchases = seriesByFeed.map { (feedId, series) ->
            val feed = feedsById.getValue(feedId)
            val catalog = feed.pricePerKgAsFed?.takeIf { it.isFinite() && it >= 0.0 }
            FeedPurchaseCost(
                feedstuffId = feedId,
                feedName = feed.name,
                purchasedKg = series.totalQty,
                purchaseTotal = series.totalValue,
                averageCostPerKg = series.totalValue / series.totalQty,
                lastCostPerKg = series.lastCostPerKg,
                lastPurchaseDate = series.lastDate,
                purchaseCount = series.count,
                catalogPricePerKg = catalog,
                driftPercent = if (catalog != null && catalog > 0.0) {
                    (series.lastCostPerKg - catalog) / catalog * 100.0
                } else null,
            )
        }.sortedWith(compareBy({ it.feedName }, { it.feedstuffId }))

        // ---- Valorisation du stock actuel (par aliment, emplacements cumulés) ----
        val qtyByFeed = activeStocks.groupBy { it.feedstuffId }
            .mapValues { (_, list) -> list.sumOf { it.quantityKg } }
        val stockValuations = qtyByFeed.mapNotNull { (feedId, qty) ->
            val feed = feedsById[feedId] ?: return@mapNotNull null
            val actual = seriesByFeed[feedId]?.costAt(today)
            val catalog = feed.pricePerKgAsFed?.takeIf { it.isFinite() && it >= 0.0 }
            val (unitCost, basis) = when {
                actual != null -> actual to CostBasis.ACTUAL
                catalog != null -> catalog to CostBasis.CATALOG
                else -> null to CostBasis.UNPRICED
            }
            StockValuation(
                feedstuffId = feedId, feedName = feed.name, quantityKg = qty,
                unitCost = unitCost, basis = basis, value = unitCost?.let { qty * it },
            )
        }.sortedWith(compareBy({ it.feedName }, { it.feedstuffId }))
        val unpricedStocks = stockValuations.count { it.quantityKg > 0.0 && it.value == null }
        val valuedStockValue = stockValuations.sumOf { it.value ?: 0.0 }

        // ---- Valorisation des distributions de la fenêtre ----
        val valued = distributions
            .filter {
                it.deletedAt == null && it.quantityKg.isFinite() && it.quantityKg > 0.0 &&
                    range.contains(it.distributionDate)
            }
            .map { d ->
                val feedId = d.feedStockId?.let { stockById[it] }?.feedstuffId
                    ?.takeIf { feedsById[it] != null }
                if (feedId == null) {
                    ValuedDistribution(
                        d.id, null, d.lotId, d.animalId, d.distributionDate, d.quantityKg,
                        cost = null, basis = CostBasis.UNRESOLVED,
                    )
                } else {
                    val feed = feedsById.getValue(feedId)
                    val actual = seriesByFeed[feedId]?.costAt(d.distributionDate)
                    val catalog = feed.pricePerKgAsFed?.takeIf { it.isFinite() && it >= 0.0 }
                    val (unitCost, basis) = when {
                        actual != null -> actual to CostBasis.ACTUAL
                        catalog != null -> catalog to CostBasis.CATALOG
                        else -> null to CostBasis.UNPRICED
                    }
                    ValuedDistribution(
                        d.id, feedId, d.lotId, d.animalId, d.distributionDate, d.quantityKg,
                        cost = unitCost?.let { d.quantityKg * it }, basis = basis,
                    )
                }
            }
            .sortedWith(compareBy({ it.distributionDate }, { it.distributionId }))

        val unpricedDistributions = valued.count { it.cost == null }
        return FeedCostSummary(
            purchases = purchases,
            stockValuations = stockValuations,
            totalStockValue = if (unpricedStocks > 0) null else valuedStockValue,
            valuedStockValue = valuedStockValue,
            unpricedStockCount = unpricedStocks,
            valuedDistributions = valued,
            consumptionCostTotal = if (valued.isEmpty()) 0.0
            else if (unpricedDistributions > 0) null else valued.sumOf { it.cost!! },
            consumptionActualCost = valued.filter { it.basis == CostBasis.ACTUAL }.sumOf { it.cost ?: 0.0 },
            consumptionCatalogCost = valued.filter { it.basis == CostBasis.CATALOG }.sumOf { it.cost ?: 0.0 },
            distributionCount = valued.size,
            actualCount = valued.count { it.basis == CostBasis.ACTUAL },
            catalogCount = valued.count { it.basis == CostBasis.CATALOG },
            unpricedCount = valued.count { it.basis == CostBasis.UNPRICED },
            unresolvedCount = valued.count { it.basis == CostBasis.UNRESOLVED },
            unresolvedMovementCount = unresolvedMovements,
        )
    }
}