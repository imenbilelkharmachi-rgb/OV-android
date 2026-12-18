package com.ovigest.feature.economics

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.FeedStockMovement
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.FeedCostValuation
import com.ovigest.core.zootech.valueOrNull

/**
 * LOT E8 — comptabilité analytique RÉELLE par lot (pur, JVM, pattern EconomicsAnalytics).
 *
 * Problème économique : les marges liées (E1) ne somment que les transactions directement
 * rattachées à un lot/animal. Les achats d'aliment (recordFeedPurchase : animalId/lotId
 * null) n'y apparaissent JAMAIS → marges surestimées, lots déficitaires invisibles.
 * Ce moteur calcule la marge brute réelle par atelier (méthode FAO/ILRI/CER France) :
 *
 *   marge = recettes liées − charges directes liées − coût alimentaire du lot
 *
 * Conventions DOCUMENTÉES (jamais de coût inventé) :
 *  - membres = animaux VIVANTS actuellement dans le lot (l'historique d'affectation n'est
 *    pas reconstitué ; une distribution individuelle suit l'animal, une distribution de
 *    lot reste au lot — même convention que DecisionEngine.attributeFeedCost) ;
 *  - coût alimentaire = consommation TRACÉE valorisée (FeedCostValuation : achats réels
 *    → catalogue → null) si au moins une distribution existe ; SINON repli sur les
 *    dépenses FEED directement liées au lot (journal), jamais les deux à la fois ;
 *  - ANTI-DOUBLE-COMPTAGE : toute dépense dont l'id est lié à un mouvement de stock
 *    (movement.transactionId) est exclue des charges directes ET du repli FEED — cet
 *    argent est compté via la consommation valorisée au moment de la distribution ;
 *  - les dépenses FEED liées ne sont jamais comptées en « charges directes » (elles
 *    alimentent uniquement le repli) ; les autres catégories liées (ANIMAL_PURCHASE,
 *    VETERINARY, …) sont des charges directes ;
 *  - gain du lot = Σ(dernière − première pesée de dates distinctes dans la période) par
 *    animal membre (pattern EconomicsAnalytics.herdLiveGainKg) ; un total négatif est
 *    un résultat VALIDE, les ratios aval deviennent null ;
 *  - feedCost null (aucune distribution, aucune dépense FEED liée) → totalCost et marge
 *    null : l'UI affiche la marge PARTIELLE (hors aliment) et le signale, jamais 0 ;
 *  - prix plancher / kg gain = (charges directes + aliment) / gain (EconomicsMetrics.
 *    breakEvenPricePerKg réutilisé) : prix minimal de valorisation du gain pour couvrir
 *    les coûts du lot sur la période — INDICATIF, convention de répartition affichée ;
 *  - transactions déjà filtrées sur la DEVISE ACTIVE par le ViewModel (E7) ;
 *  - lots sans effectif ni activité sont omis (pas de bruit).
 *
 * VISIBILITÉ (pattern EconomicsAnalytics / EconomicsSettlements du module) :
 * les MODÈLES de résultat sont des data classes PUBLIQUES de premier niveau (consommées
 * par la data class publique CostAccountingUiState du ViewModel — une data class publique
 * ne peut pas exposer un type internal via son constructeur/copy généré) ; le MOTEUR
 * reste un `internal object` (aucune API publique inutile).
 */

/** Ligne de pilotage économique d'un lot. Champ null = non calculable (« — »). */
data class LotCostRow(
    val lotId: String,
    val lotName: String,
    val headCount: Int,
    val income: Double,
    /** Charges directes liées HORS aliment et hors achats en stock. */
    val directCosts: Double,
    val feedCost: Double?,
    /** true = repli journal (dépenses FEED liées), false = consommation tracée ou null. */
    val feedFromLedger: Boolean,
    val feedTraced: Boolean,
    /** Part du coût aliment valorisée aux achats RÉELS (%) ; null si rien de valorisé. */
    val feedActualSharePercent: Double?,
    val distributionsTraced: Int,
    val unpricedDistributions: Int,
    val gainKg: Double?,
    val gainSample: Int,
    val feedCostPerKgGain: Double?,
    val totalCost: Double?,
    val margin: Double?,
    /** Recettes − charges directes (hors aliment) : toujours calculable. */
    val partialMargin: Double,
    val breakEvenPerKgGain: Double?,
)

/** Synthèse E8 : marges par lot + rapprochement achats ↔ consommation ↔ stock. */
data class CostAccountingSummary(
    val rows: List<LotCostRow>,
    /** Dépenses FEED du journal sur la période (devise active), achats compris. */
    val feedPurchasesInPeriod: Double,
    val consumptionCost: Double?,
    /** Achats − consommation valorisée ≈ variation de stock + consommation non tracée. */
    val stockChangeIndicator: Double?,
    val stockValue: Double?,
    val unpricedStockCount: Int,
    val consumptionActualCost: Double,
    val consumptionCatalogCost: Double,
    val untracedLotCount: Int,
    val dataGapKeys: List<String>,
)

internal object EconomicsCostAccounting {

    fun summarize(
        periodTransactions: List<FinancialTransaction>,
        animals: List<Animal>,
        lots: List<Lot>,
        weighings: List<Weighing>,
        feed: FeedCostValuation.FeedCostSummary,
        movements: List<FeedStockMovement>,
        range: DateRange,
    ): CostAccountingSummary {
        val alive = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val activeLots = lots.filter { it.deletedAt == null }
        val purchaseTxIds = movements.filter { it.deletedAt == null }.mapNotNull { it.transactionId }.toSet()
        val txs = periodTransactions.filter { it.deletedAt == null && range.contains(it.transactionDate) }
        val feedPurchases = txs
            .filter { it.type == TransactionType.EXPENSE && it.category == TransactionCategory.FEED }
            .sumOf { it.amount }

        val rows = activeLots.mapNotNull { lot ->
            val members = alive.filter { it.lotId == lot.id }
            val memberIds = members.map { it.id }.toSet()
            val linked = txs.filter { it.lotId == lot.id || (it.animalId != null && it.animalId in memberIds) }
            val income = linked.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
            var direct = 0.0
            var feedLedger = 0.0
            linked.filter { it.type == TransactionType.EXPENSE }.forEach { tx ->
                when {
                    tx.id in purchaseTxIds -> Unit // achat entré en stock : compté via la consommation
                    tx.category == TransactionCategory.FEED -> feedLedger += tx.amount
                    else -> direct += tx.amount
                }
            }

            val vds = feed.valuedDistributions.filter {
                it.lotId == lot.id || (it.animalId != null && it.animalId in memberIds)
            }
            val traced = vds.size
            val unpriced = vds.count { it.cost == null }
            val consumptionTotal = when {
                traced == 0 -> null
                unpriced > 0 -> null
                else -> vds.sumOf { it.cost!! }
            }
            val pricedTotal = vds.sumOf { it.cost ?: 0.0 }
            val actualCost = vds.filter { it.basis == FeedCostValuation.CostBasis.ACTUAL }.sumOf { it.cost ?: 0.0 }
            val actualShare = if (pricedTotal > 0.0) actualCost / pricedTotal * 100.0 else null

            val feedCost: Double?
            val fromLedger: Boolean
            when {
                traced > 0 -> { feedCost = consumptionTotal; fromLedger = false }
                feedLedger > 0.0 -> { feedCost = feedLedger; fromLedger = true }
                else -> { feedCost = null; fromLedger = false }
            }

            val gains = weighings
                .filter {
                    it.deletedAt == null && it.animalId != null && it.animalId in memberIds &&
                        it.weightKg > 0.0 && range.contains(it.weighingDate)
                }
                .groupBy { it.animalId!! }
                .mapNotNull { (_, list) ->
                    val points = list.groupBy { it.weighingDate }.toSortedMap().values.map { it.last() }
                    if (points.size < 2) null else points.last().weightKg - points.first().weightKg
                }
            val gainKg = gains.takeIf { it.isNotEmpty() }?.sum()

            if (members.isEmpty() && income == 0.0 && direct == 0.0 && traced == 0 && feedLedger == 0.0) {
                return@mapNotNull null
            }

            val totalCost = feedCost?.let { direct + it }
            LotCostRow(
                lotId = lot.id,
                lotName = lot.name,
                headCount = members.size,
                income = income,
                directCosts = direct,
                feedCost = feedCost,
                feedFromLedger = fromLedger,
                feedTraced = traced > 0,
                feedActualSharePercent = actualShare,
                distributionsTraced = traced,
                unpricedDistributions = unpriced,
                gainKg = gainKg,
                gainSample = gains.size,
                feedCostPerKgGain = if (feedCost != null && gainKg != null) {
                    EconomicsMetrics.feedCostPerKgGain(feedCost, gainKg).valueOrNull()
                } else null,
                totalCost = totalCost,
                margin = totalCost?.let { EconomicsMetrics.margin(income, it).valueOrNull() },
                partialMargin = income - direct,
                breakEvenPerKgGain = if (totalCost != null && gainKg != null) {
                    EconomicsMetrics.breakEvenPricePerKg(totalCost, gainKg).valueOrNull()
                } else null,
            )
        }.sortedWith(
            // Pires d'abord : marge réelle, ou marge partielle si l'aliment n'est pas connu.
            compareBy({ it.margin ?: it.partialMargin }, { it.lotId }),
        )

        val untraced = rows.count { it.headCount > 0 && it.feedCost == null }
        val gaps = buildList {
            if (feed.purchases.isEmpty()) add("gap_purchases")
            if (feed.unpricedStockCount > 0 || feed.unpricedCount > 0) add("gap_feed_prices")
            if (untraced > 0) add("gap_distributions")
            if (rows.any { it.headCount > 0 && it.gainKg == null }) add("gap_weighings")
            if (feed.unresolvedCount > 0 || feed.unresolvedMovementCount > 0) add("gap_unresolved")
        }
        return CostAccountingSummary(
            rows = rows,
            feedPurchasesInPeriod = feedPurchases,
            consumptionCost = feed.consumptionCostTotal,
            stockChangeIndicator = feed.consumptionCostTotal?.let { feedPurchases - it },
            stockValue = feed.totalStockValue,
            unpricedStockCount = feed.unpricedStockCount,
            consumptionActualCost = feed.consumptionActualCost,
            consumptionCatalogCost = feed.consumptionCatalogCost,
            untracedLotCount = untraced,
            dataGapKeys = gaps,
        )
    }
}