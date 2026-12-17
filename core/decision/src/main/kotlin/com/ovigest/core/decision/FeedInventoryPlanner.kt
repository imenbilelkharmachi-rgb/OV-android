package com.ovigest.core.decision

import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.zootech.DashboardIntelligence
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * LOT DECISION+ — gestion intelligente des stocks alimentaires (pur, JVM, déterministe).
 *
 * Réutilise DashboardIntelligence.stockForecasts (consommation OBSERVÉE = distributions 30 j,
 * jamais extrapolée sans base). Consolidation PAR ALIMENT (tous emplacements cumulés) :
 *  - autonomie observée (établi) ET prévue depuis les rations conseillées (estimé) ;
 *  - réapprovisionnement : délai fournisseur 7 j + sécurité 7 j + cible 30 j (constantes
 *    documentées, alignées sur FeedBudget.REORDER_TARGET_DAYS du module Nutrition) ;
 *  - risques : rupture ≤ 7 j, seuil bas, surstock > 120 j, rotation non tracée, péremption
 *    et conditions de stockage NON enregistrées par l'app → lacunes honnêtes, jamais inventées ;
 *  - comparaison des aliments : coût/MJ EM et coût/kg PB (null si prix inconnu) ;
 *  - eau du troupeau = somme des besoins de groupe (facteur chaleur saisonnier).
 *
 * LOT COPILOT v2 : substitutions iso-énergie moins coûteuses (heuristique bornée, ESTIMATED),
 * chiffrées en économie/jour, avec garde-fous rumen/protéines/stock. Ce n'est PAS une
 * formulation : l'optimiseur simplexe exact reste dans le module Nutrition.
 */
internal object FeedInventoryPlanner {

    const val LEAD_TIME_DAYS = 7L
    const val SAFETY_DAYS = 7L
    const val TARGET_COVER_DAYS = 30L
    const val OVERSTOCK_DAYS = 120.0
    const val RUNOUT_DAYS = 7.0
    const val ORDER_WINDOW_DAYS = 14.0
    const val MIN_ORDER_KG = 1.0

    // ---- LOT COPILOT v2 : substitution iso-énergie (heuristique bornée, ESTIMATED) ----
    const val SWAP_MIN_SAVING_SHARE = 0.20
    const val SWAP_MAX_CP_DELTA = 3.0
    const val SWAP_STOCK_GUARD_DAYS = 7.0
    const val SWAP_MAX_PER_GROUP = 2

    fun plan(input: DecisionInput, groups: List<GroupRationAdvice>): FeedPlan {
        val today = input.today
        val stocks = input.stocks.filter { it.deletedAt == null }
        val feeds = input.feedstuffs.filter { it.deletedAt == null }
        val feedsById = feeds.associateBy { it.id }
        val forecasts = DashboardIntelligence.stockForecasts(stocks, input.distributions, today).associateBy { it.stockId }
        val byFeed = stocks.groupBy { it.feedstuffId }
        val locationsById = input.locations.associateBy { it.id }
        val projectedUse = mutableMapOf<String, Double>()
        groups.forEach { g ->
            g.ingredients.forEach { i ->
                projectedUse[i.feedstuffId] = (projectedUse[i.feedstuffId] ?: 0.0) + i.quantityKgPerHeadDay * g.headCount
            }
        }
        val feedIds = (byFeed.keys + projectedUse.keys).sortedBy { feedsById[it]?.name ?: it }

        val statuses = feedIds.mapNotNull { feedId ->
            val feed = feedsById[feedId] ?: return@mapNotNull null
            val list = byFeed[feedId].orEmpty()
            val available = list.sumOf { it.quantityKg }
            val threshold = list.mapNotNull { it.minThresholdKg }.takeIf { it.isNotEmpty() }?.sum()
            val known = list.mapNotNull { forecasts[it.id]?.avgDailyOutKg }
            val observedUse = known.takeIf { it.isNotEmpty() }?.sum()?.takeIf { it > 0.0 }
            val projUse = projectedUse[feedId]?.takeIf { it > 0.0 }
            val observedDays = observedUse?.let { available / it }
            val projectedDays = projUse?.let { available / it }
            val basis = observedUse ?: projUse
            val basisDays = basis?.let { available / it }
            val evidence = when {
                observedUse != null -> EvidenceLevel.ESTABLISHED
                projUse != null -> EvidenceLevel.ESTIMATED
                else -> EvidenceLevel.INSUFFICIENT
            }
            var orderQty: Double? = null
            var orderBy: LocalDate? = null
            var orderCost: Double? = null
            if (basis != null && basisDays != null && basisDays <= ORDER_WINDOW_DAYS) {
                val qty = ceil(basis * (TARGET_COVER_DAYS + SAFETY_DAYS) - available)
                if (qty >= MIN_ORDER_KG) {
                    orderQty = qty
                    orderBy = today.plusDays(floor(basisDays).toLong() - LEAD_TIME_DAYS)
                    orderCost = feed.pricePerKgAsFed?.let { it * qty }
                }
            }
            val risks = mutableSetOf<StockRiskKind>()
            if (basisDays != null && basisDays <= RUNOUT_DAYS) risks += StockRiskKind.RUNOUT
            if (list.any { it.id in input.lowStockIds } || (threshold != null && available <= threshold)) risks += StockRiskKind.LOW
            if (basisDays != null && basisDays > OVERSTOCK_DAYS) risks += StockRiskKind.OVERSTOCK
            if (available > 0.0 && observedUse == null) risks += StockRiskKind.STAGNANT
            if (available > 0.0) risks += StockRiskKind.EXPIRY_UNKNOWN
            val locationNames = list.mapNotNull { it.locationId?.let { l -> locationsById[l]?.name } }.distinct()
            if (list.isNotEmpty() && list.any { it.locationId == null || locationsById[it.locationId]?.kind != LocationKind.STORAGE })
                risks += StockRiskKind.STORAGE_UNKNOWN
            FeedStockStatus(
                feedstuffId = feedId, feedName = feed.name, category = feed.category,
                stockIds = list.map { it.id }, availableKg = available, minThresholdKg = threshold,
                observedDailyUseKg = observedUse, observedDaysLeft = observedDays,
                observedRunOutDate = observedDays?.let { today.plusDays(floor(it).toLong()) },
                projectedDailyUseKg = projUse, projectedDaysLeft = projectedDays,
                projectedRunOutDate = projectedDays?.let { today.plusDays(floor(it).toLong()) },
                orderQuantityKg = orderQty, orderByDate = orderBy, orderCost = orderCost,
                pricePerKgAsFed = feed.pricePerKgAsFed, risks = risks,
                storageLocationNames = locationNames, evidence = evidence,
            )
        }.sortedBy { it.observedDaysLeft ?: it.projectedDaysLeft ?: Double.MAX_VALUE }

        val comparisons = feeds.map { f ->
            val dm = f.dryMatterPct / 100.0
            val mePerKg = dm * f.energyMeMjPerKgDm
            val cpPerKg = dm * f.crudeProteinPctDm * 10.0
            val available = byFeed[f.id]?.sumOf { it.quantityKg } ?: 0.0
            FeedComparison(
                feedstuffId = f.id, feedName = f.name, category = f.category,
                dryMatterPct = f.dryMatterPct, energyMeMjPerKgDm = f.energyMeMjPerKgDm,
                crudeProteinPctDm = f.crudeProteinPctDm, pricePerKgAsFed = f.pricePerKgAsFed,
                costPerMjMe = if (f.pricePerKgAsFed != null && mePerKg > 0.0) f.pricePerKgAsFed!! / mePerKg else null,
                costPerKgProtein = if (f.pricePerKgAsFed != null && cpPerKg > 0.0) f.pricePerKgAsFed!! / cpPerKg else null,
                availableKg = available, inStock = available > 0.0,
            )
        }.sortedWith(compareBy({ it.costPerMjMe ?: Double.MAX_VALUE }, { it.feedName }))

        val withReq = groups.filter { it.requirements != null }
        val dmNeed = withReq.sumOf { it.requirements!!.dryMatterIntakeKg * it.headCount }.takeIf { withReq.isNotEmpty() }
        val projAsFed = groups.filter { it.ingredients.isNotEmpty() }
            .sumOf { g -> g.ingredients.sumOf { it.quantityKgPerHeadDay * g.headCount } }
            .takeIf { groups.any { it.ingredients.isNotEmpty() } }
        val window = input.distributions.filter {
            it.deletedAt == null && !it.distributionDate.isBefore(today.minusDays(29)) && !it.distributionDate.isAfter(today)
        }
        val observedAsFed = window.sumOf { it.quantityKg }.div(30.0).takeIf { window.isNotEmpty() }
        val pricedGroups = groups.filter { it.ingredients.isNotEmpty() }
        val projCost = if (pricedGroups.isNotEmpty() && pricedGroups.all { it.costPerDayTotal != null })
            pricedGroups.sumOf { it.costPerDayTotal!! } else null
        val stockToFeed = stocks.associate { it.id to it.feedstuffId }
        val observedCost = if (window.isNotEmpty()) {
            var sum = 0.0; var priced = 0
            window.forEach { d ->
                val price = d.feedStockId?.let { stockToFeed[it] }?.let { feedsById[it] }?.pricePerKgAsFed
                if (price != null) { sum += d.quantityKg * price; priced++ }
            }
            if (priced == window.size) sum / 30.0 else null
        } else null
        val water = withReq.sumOf { it.requirements!!.waterLitersPerDay * it.headCount }.takeIf { withReq.isNotEmpty() }
        val minAutonomy = statuses.mapNotNull { it.observedDaysLeft ?: it.projectedDaysLeft }.minOrNull()
        val orders = statuses.filter { it.orderQuantityKg != null }
        val totalOrderCost = if (orders.isEmpty()) null
        else if (orders.all { it.orderCost != null }) orders.sumOf { it.orderCost!! } else null

        val gaps = buildList {
            if (feeds.any { it.pricePerKgAsFed == null }) add("gap_feed_prices")
            if (feeds.any { it.calciumPctDm == null || it.phosphorusPctDm == null }) add("gap_feed_minerals")
            if (stocks.isNotEmpty() && window.isEmpty()) add("gap_stock_usage")
            if (statuses.any { StockRiskKind.EXPIRY_UNKNOWN in it.risks }) add("gap_expiry")
            if (statuses.any { StockRiskKind.STORAGE_UNKNOWN in it.risks }) add("gap_storage")
        }

        return FeedPlan(
            today = today, stocks = statuses, comparisons = comparisons,
            herdDailyDmNeedKg = dmNeed, herdProjectedDailyAsFedKg = projAsFed,
            herdObservedDailyAsFedKg = observedAsFed, herdDailyFeedCost = projCost,
            herdObservedDailyFeedCost = observedCost, waterLitersPerDay = water,
            minAutonomyDays = minAutonomy, totalOrderCost = totalOrderCost,
            unpricedFeedCount = feeds.count { it.pricePerKgAsFed == null }, dataGapKeys = gaps,
            swapSuggestions = swapSuggestions(groups, comparisons),
        )
    }

    /** Recommandations : commandes, surstock, contrôle stockage, eau, requêtes de données ciblées. */
    fun recommendations(input: DecisionInput, plan: FeedPlan): List<Recommendation> {
        val today = input.today
        val out = mutableListOf<Recommendation>()
        plan.stocks.forEach { s ->
            val days = s.observedDaysLeft ?: s.projectedDaysLeft
            if (s.orderQuantityKg != null && s.orderByDate != null && days != null) {
                val horizon = if (days <= LEAD_TIME_DAYS) DecisionHorizon.IMMEDIATE else DecisionHorizon.SHORT_TERM
                val priority = when {
                    days <= 3.0 -> DecisionPriority.CRITICAL
                    days <= RUNOUT_DAYS -> DecisionPriority.HIGH
                    else -> DecisionPriority.MEDIUM
                }
                out += Recommendation(
                    ActionKind.STOCK_ORDER, horizon, priority, DecisionDomain.NUTRITION,
                    lotId = s.feedstuffId, dueDate = s.orderByDate, evidence = s.evidence,
                    sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO),
                    params = mapOf(
                        "label" to s.feedName, "count" to fmt0(s.orderQuantityKg!!),
                        "days" to fmt0(days), "value" to s.orderCost?.let { ActionPlanner.fmt1(it) }.orEmpty(),
                    ),
                )
            }
            if (StockRiskKind.OVERSTOCK in s.risks && days != null) {
                out += Recommendation(
                    ActionKind.STOCK_OVERSTOCK, DecisionHorizon.MEDIUM_TERM, DecisionPriority.LOW,
                    DecisionDomain.ECONOMICS, lotId = s.feedstuffId, evidence = EvidenceLevel.ESTIMATED,
                    sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.INRA),
                    params = mapOf("label" to s.feedName, "count" to fmt0(s.availableKg), "days" to fmt0(days)),
                )
            }
        }
        val storageConcern = plan.stocks.count {
            StockRiskKind.STAGNANT in it.risks || StockRiskKind.STORAGE_UNKNOWN in it.risks
        }
        if (storageConcern > 0) out += Recommendation(
            ActionKind.STORAGE_CHECK, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM,
            DecisionDomain.MANAGEMENT, dueDate = today.plusDays(7), evidence = EvidenceLevel.INSUFFICIENT,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.INRA),
            params = mapOf("count" to storageConcern.toString()),
        )
        val hot = input.country in setOf(FarmCountry.TUNISIA, FarmCountry.ALGERIA, FarmCountry.MOROCCO) &&
            today.monthValue in 6..9
        if (hot && plan.waterLitersPerDay != null && plan.waterLitersPerDay!! > 0.0) out += Recommendation(
            ActionKind.WATER_SUPPLY, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH,
            DecisionDomain.MANAGEMENT, evidence = EvidenceLevel.ESTIMATED,
            sourceIds = listOf(DecisionSourceIds.NRC, DecisionSourceIds.INRA, DecisionSourceIds.FAWC),
            params = mapOf("value" to fmt0(plan.waterLitersPerDay!!)),
        )
        if (plan.unpricedFeedCount > 0) out += dataReq(ActionKind.DATA_FEED_PRICES, plan.unpricedFeedCount, DecisionSourceIds.FAO)
        val mineralGap = input.feedstuffs.count { it.deletedAt == null && (it.calciumPctDm == null || it.phosphorusPctDm == null) }
        if (mineralGap > 0) out += dataReq(ActionKind.DATA_FEED_ANALYSIS, mineralGap, DecisionSourceIds.INRA)
        if ("gap_stock_usage" in plan.dataGapKeys)
            out += dataReq(ActionKind.DATA_STOCK_USAGE, plan.stocks.count { it.availableKg > 0.0 }, DecisionSourceIds.INRA)
        if ("gap_expiry" in plan.dataGapKeys)
            out += dataReq(ActionKind.DATA_EXPIRY, plan.stocks.count { it.availableKg > 0.0 }, DecisionSourceIds.FAO)

        // COPILOT v2 : substitution économique chiffrée (une recommandation par piste).
        plan.swapSuggestions.forEach { s ->
            out += Recommendation(
                ActionKind.RATION_COST_SWAP, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM,
                DecisionDomain.ECONOMICS, dueDate = today.plusDays(7), evidence = EvidenceLevel.ESTIMATED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC, DecisionSourceIds.FAO),
                params = mapOf(
                    "label" to s.fromFeedName + " → " + s.toFeedName,
                    "value" to ActionPlanner.fmt1(s.dailySaving),
                    "count" to fmt0(s.toQuantityKgPerDay),
                    "days" to fmt0(s.availableDaysAtSwapRate),
                ),
            )
        }
        return out
    }

    /**
     * COPILOT v2 — substitutions ISO-ÉNERGIE moins coûteuses, par groupe.
     * Méthode DOCUMENTÉE : quantité alternative (base MS) = MS utilisée × ME_MS utilisé /
     * ME_MS alternatif, puis reconvertie tel quel via la fraction MS de l'alternatif.
     * Garde-fous : même catégorie (jamais fourrage↔concentré : le rumen n'est pas négociable),
     * PB à ±3 points, deux prix connus, alternatif en stock ≥ 7 jours, gain ≥ 20 % du coût
     * remplacé. ESTIMATED — l'optimiseur exact reste dans le module Nutrition.
     */
    private fun swapSuggestions(groups: List<GroupRationAdvice>, comparisons: List<FeedComparison>): List<FeedSwapSuggestion> {
        val byId = comparisons.associateBy { it.feedstuffId }
        val out = mutableListOf<FeedSwapSuggestion>()
        groups.forEach { g ->
            val perGroup = mutableListOf<FeedSwapSuggestion>()
            g.ingredients.forEach { used ->
                val u = byId[used.feedstuffId] ?: return@forEach
                val uPrice = u.pricePerKgAsFed ?: return@forEach
                val uMePerKgDm = u.energyMeMjPerKgDm
                if (uMePerKgDm <= 0.0 || used.dryMatterKg <= 0.0) return@forEach
                val usedDailyCost = uPrice * used.quantityKgPerHeadDay * g.headCount
                if (usedDailyCost <= 0.0) return@forEach
                val best = comparisons.asSequence()
                    .filter { alt ->
                        alt.feedstuffId != u.feedstuffId && alt.category == u.category &&
                            alt.category != FeedCategory.MINERAL &&
                            alt.inStock && alt.pricePerKgAsFed != null &&
                            abs(alt.crudeProteinPctDm - u.crudeProteinPctDm) <= SWAP_MAX_CP_DELTA
                    }
                    .mapNotNull { alt ->
                        val altDmFrac = alt.dryMatterPct / 100.0
                        if (altDmFrac <= 0.0 || alt.energyMeMjPerKgDm <= 0.0) return@mapNotNull null
                        // Iso-énergie en base MS, puis reconversion tel quel.
                        val altKgPerHeadDay = used.dryMatterKg * uMePerKgDm / alt.energyMeMjPerKgDm / altDmFrac
                        if (altKgPerHeadDay <= 0.0) return@mapNotNull null
                        val altDailyCost = alt.pricePerKgAsFed!! * altKgPerHeadDay * g.headCount
                        val saving = usedDailyCost - altDailyCost
                        val totalAltPerDay = altKgPerHeadDay * g.headCount
                        val days = alt.availableKg / totalAltPerDay
                        if (saving < usedDailyCost * SWAP_MIN_SAVING_SHARE || days < SWAP_STOCK_GUARD_DAYS) null
                        else FeedSwapSuggestion(
                            groupKey = g.groupKey,
                            fromFeedstuffId = u.feedstuffId, fromFeedName = u.feedName,
                            toFeedstuffId = alt.feedstuffId, toFeedName = alt.feedName,
                            fromQuantityKgPerDay = used.quantityKgPerHeadDay * g.headCount,
                            toQuantityKgPerDay = totalAltPerDay,
                            dailySaving = saving, availableDaysAtSwapRate = days,
                            evidence = EvidenceLevel.ESTIMATED,
                        )
                    }
                    .maxByOrNull { it.dailySaving }
                if (best != null) perGroup += best
            }
            out += perGroup.sortedByDescending { it.dailySaving }.take(SWAP_MAX_PER_GROUP)
        }
        return out.sortedByDescending { it.dailySaving }
    }

    private fun dataReq(kind: ActionKind, count: Int, source: String): Recommendation =
        Recommendation(
            kind, DecisionHorizon.MEDIUM_TERM, DecisionPriority.MEDIUM, DecisionDomain.DATA,
            evidence = EvidenceLevel.INSUFFICIENT, sourceIds = listOf(source, DecisionSourceIds.ILRI),
            params = mapOf("count" to count.toString()),
        )

    private fun fmt0(v: Double): String = String.format(java.util.Locale.US, "%.0f", v)
}