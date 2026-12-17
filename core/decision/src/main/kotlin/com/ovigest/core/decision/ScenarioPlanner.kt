package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT DECISION COPILOT — comparaison de scénarios économiques PAR ANIMAL (pur, JVM).
 *
 * Méthode DOCUMENTÉE (aucune donnée inventée) :
 *  - prix de marché = médiane des ventes ANIMAL_SALE des 365 derniers jours appariées à une
 *    pesée ≤ 30 j avant la vente (pesée de stade SALE préférée) ; échantillon < 3 → aucun
 *    prix utilisé (lacune « gap_sale_price » + raccourci de saisie côté feature) ;
 *  - poids actuel = dernière pesée ; projection bornée à 45 j par le GMQ récent (ESTIMATED) ;
 *  - coût aliment/jour = ration conseillée du groupe (RationAdvisor, réutilisé) à défaut
 *    coût observé attribué sur 365 j (DecisionEngine.attributeFeedCost, réutilisé) ;
 *  - VENTE : « vendre maintenant » vs « engraisser jusqu'à 45 kg » (cible commerciale
 *    existante du module, GrowthMetrics.forecastCommercialWeightDate réutilisé, horizon 120 j) ;
 *  - RÉFORME : « réformer maintenant » vs « garder 30 j » pour les animaux SELL_OR_CULL
 *    (déjà protégés par les garde-fous de AnimalScoring : jamais gestante/allaitante/jeune/
 *    sous délai d'attente). Limite documentée : à défaut de prix de réforme observé, le même
 *    prix marché est utilisé — l'avantage réel de la réforme est probablement SUPÉRIEUR ;
 *  - vente BLOQUÉE sous délai d'attente/quarantaine : aucune « meilleure option » proposée ;
 *  - un animal SELL_OR_CULL ne reçoit PAS de scénario de vente (anti-redondance).
 */
internal object ScenarioPlanner {

    const val MARKET_WINDOW_DAYS = 365L
    const val MIN_PRICE_SAMPLE = 3
    const val SALE_WEIGHT_MATCH_DAYS = 30L
    const val MAX_FINISH_HORIZON_DAYS = 120
    const val MAX_PROJECTION_DAYS = 45L
    const val KEEP_WINDOW_DAYS = 30
    const val MAX_SCENARIOS = 20

    private val commercialCategories = setOf(AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING)

    fun marketPrice(input: DecisionInput): MarketPrice? {
        val today = input.today
        val from = today.minusDays(MARKET_WINDOW_DAYS)
        val sales = input.transactions.filter {
            it.deletedAt == null && it.type == TransactionType.INCOME && it.category == TransactionCategory.ANIMAL_SALE &&
                it.animalId != null && it.amount > 0.0 &&
                !it.transactionDate.isBefore(from) && !it.transactionDate.isAfter(today)
        }
        if (sales.isEmpty()) return null
        val weighingsByAnimal = input.weighings
            .filter { it.deletedAt == null && it.animalId != null && it.weightKg > 0.0 }
            .groupBy { it.animalId!! }
        val perKg = sales.mapNotNull { sale ->
            val candidates = weighingsByAnimal[sale.animalId!!].orEmpty().filter {
                !it.weighingDate.isAfter(sale.transactionDate) &&
                    !it.weighingDate.isBefore(sale.transactionDate.minusDays(SALE_WEIGHT_MATCH_DAYS))
            }
            val w = candidates.filter { it.stage == WeightStage.SALE }.maxByOrNull { it.weighingDate }
                ?: candidates.maxByOrNull { it.weighingDate }
                ?: return@mapNotNull null
            sale.amount / w.weightKg
        }
        val medianPrice = if (perKg.size >= MIN_PRICE_SAMPLE) median(perKg) else null
        return MarketPrice(
            pricePerKgLive = medianPrice,
            priceSampleSize = perKg.size,
            medianSalePricePerHead = median(sales.map { it.amount }),
            saleCount = sales.size,
            windowDays = MARKET_WINDOW_DAYS.toInt(),
            evidence = if (medianPrice != null) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
        )
    }

    fun plan(
        input: DecisionInput,
        alive: List<Animal>,
        evals: List<AnimalEvaluation>,
        ctx: ScoringContext,
        groups: List<GroupRationAdvice>,
        market: MarketPrice?,
    ): List<AnimalScenario> {
        val today = input.today
        val price = market?.pricePerKgLive
        val evalById = evals.associateBy { it.animalId }
        val aliveById = alive.associateBy { it.id }
        val feedCost = feedCostPerDay(ctx, groups)
        val withdrawalUntil = input.withdrawals.filter { it.deletedAt == null }
            .groupBy { it.animalId }
            .mapValues { (_, ts) -> ts.flatMap { listOfNotNull(it.withdrawalMeatUntil, it.withdrawalMilkUntil) }.maxOrNull() }
        val quarantineUntil = input.quarantines
            .filter { it.deletedAt == null && it.status == QuarantineStatus.ACTIVE }
            .groupBy { it.animalId }
            .mapValues { (_, qs) -> qs.mapNotNull { it.plannedEndDate }.maxOrNull() }

        val out = mutableListOf<AnimalScenario>()
        for (a in alive.filter { it.category in commercialCategories }) {
            if (evalById[a.id]?.classification == AnimalClass.SELL_OR_CULL) continue
            val points = ctx.weighingsByAnimal[a.id].orEmpty()
            if (points.size < 2) continue // pas de GMQ → pas de scénario (lacune déjà signalée par le scoring)
            out += sellTiming(a, points, today, price, feedCost[a.id], ctx, withdrawalUntil, quarantineUntil)
        }
        for (e in evals.filter { it.classification == AnimalClass.SELL_OR_CULL }) {
            val a = aliveById[e.animalId] ?: continue
            out += cullTiming(a, ctx.weighingsByAnimal[a.id].orEmpty(), today, price, feedCost[a.id])
        }
        return out.sortedWith(
            compareByDescending<AnimalScenario> { it.netAdvantage ?: -1.0 }.thenBy { it.code },
        ).take(MAX_SCENARIOS)
    }

    // ---------- Scénarios ----------

    private fun sellTiming(
        a: Animal,
        points: List<Weighing>,
        today: LocalDate,
        price: Double?,
        feed: Pair<Double, EvidenceLevel>?,
        ctx: ScoringContext,
        withdrawalUntil: Map<String, LocalDate?>,
        quarantineUntil: Map<String, LocalDate?>,
    ): AnimalScenario {
        val summary = GrowthMetrics.summarize(points.map { it.toWeightPoint() })
        val gmq = summary.recentGmqKgPerDay ?: summary.overallGmqKgPerDay
        val (weightNow, weightEvidence) = currentWeight(points, today)
        val target = DashboardIntelligence.COMMERCIAL_TARGET_KG
        val readyDate = GrowthMetrics.forecastCommercialWeightDate(
            points.map { it.toWeightPoint() }, target, MAX_FINISH_HORIZON_DAYS,
        ).valueOrNull()
        val daysToTarget = readyDate?.let { ChronoUnit.DAYS.between(today, it).toInt().coerceAtLeast(0) }
        val blocked = a.id in ctx.activeWithdrawalIds || a.id in ctx.activeQuarantineIds
        val blockedUntil = listOfNotNull(withdrawalUntil[a.id], quarantineUntil[a.id]).maxOrNull()

        val options = mutableListOf<ScenarioOption>()
        if (weightNow != null) {
            val revenue = price?.let { it * weightNow }
            options += ScenarioOption(
                kind = ScenarioOptionKind.SELL_NOW, horizonDays = 0, expectedWeightKg = weightNow,
                revenue = revenue, extraFeedCost = 0.0, net = revenue,
                evidence = if (price != null) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
                riskKeys = buildList {
                    if (price != null) add("risk_price_estimate")
                    if (weightEvidence == EvidenceLevel.ESTIMATED) add("risk_weight_estimate")
                },
            )
        }
        if (weightNow != null && weightNow < target && gmq != null && gmq > 0.0 &&
            daysToTarget != null && daysToTarget > 0
        ) {
            val revenue = price?.let { it * target }
            val extra = feed?.let { it.first * daysToTarget }
            options += ScenarioOption(
                kind = ScenarioOptionKind.FINISH_TO_TARGET, horizonDays = daysToTarget, expectedWeightKg = target,
                revenue = revenue, extraFeedCost = extra,
                net = if (revenue != null && extra != null) revenue - extra else null,
                evidence = EvidenceLevel.ESTIMATED,
                riskKeys = buildList {
                    add("risk_gmq_extrapolation")
                    if (price != null) add("risk_price_estimate")
                    if (feed != null) add("risk_feed_estimate")
                },
            )
        }
        return assemble(a, ScenarioKind.SELL_TIMING, weightNow, weightEvidence, gmq, target,
            daysToTarget, readyDate, options, blocked, blockedUntil, price, feed)
    }

    private fun cullTiming(
        a: Animal,
        points: List<Weighing>,
        today: LocalDate,
        price: Double?,
        feed: Pair<Double, EvidenceLevel>?,
    ): AnimalScenario {
        val summary = GrowthMetrics.summarize(points.map { it.toWeightPoint() })
        val gmq = summary.recentGmqKgPerDay ?: summary.overallGmqKgPerDay
        val (weightNow, weightEvidence) = currentWeight(points, today)
        val options = mutableListOf<ScenarioOption>()
        if (weightNow != null) {
            val revenue = price?.let { it * weightNow }
            options += ScenarioOption(
                kind = ScenarioOptionKind.REFORM_NOW, horizonDays = 0, expectedWeightKg = weightNow,
                revenue = revenue, extraFeedCost = 0.0, net = revenue,
                evidence = if (price != null) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
                riskKeys = buildList {
                    if (price != null) { add("risk_price_estimate"); add("risk_cull_price") }
                },
            )
            val gain = (gmq ?: 0.0).coerceAtLeast(0.0) * KEEP_WINDOW_DAYS
            val expected = weightNow + gain
            val revenueKeep = price?.let { it * expected }
            val extraKeep = feed?.let { it.first * KEEP_WINDOW_DAYS }
            options += ScenarioOption(
                kind = ScenarioOptionKind.KEEP_30_DAYS, horizonDays = KEEP_WINDOW_DAYS, expectedWeightKg = expected,
                revenue = revenueKeep, extraFeedCost = extraKeep,
                net = if (revenueKeep != null && extraKeep != null) revenueKeep - extraKeep else null,
                evidence = EvidenceLevel.ESTIMATED,
                riskKeys = buildList {
                    add("risk_feed_estimate")
                    if (price != null) add("risk_price_estimate")
                },
            )
        }
        return assemble(a, ScenarioKind.CULL_TIMING, weightNow, weightEvidence, gmq, null,
            null, null, options, blocked = false, blockedUntil = null, price, feed)
    }

    private fun assemble(
        a: Animal,
        kind: ScenarioKind,
        weightNow: Double?,
        weightEvidence: EvidenceLevel,
        gmq: Double?,
        target: Double?,
        daysToTarget: Int?,
        readyDate: LocalDate?,
        options: List<ScenarioOption>,
        blocked: Boolean,
        blockedUntil: LocalDate?,
        price: Double?,
        feed: Pair<Double, EvidenceLevel>?,
    ): AnimalScenario {
        val priced = options.filter { it.net != null }
        val best = priced.maxByOrNull { it.net!! }
        val advantage = if (best != null && priced.size >= 2)
            best.net!! - priced.filter { it.kind != best.kind }.maxOf { it.net!! } else null
        val gaps = buildList {
            if (price == null) add("gap_sale_price")
            if (feed == null) add("gap_feed_cost")
            if (weightNow == null) add("gap_growth")
        }
        return AnimalScenario(
            animalId = a.id, code = a.internalCode, kind = kind,
            currentWeightKg = weightNow, weightEvidence = weightEvidence, gmqKgPerDay = gmq,
            targetWeightKg = target, daysToTarget = daysToTarget, readyDate = readyDate,
            options = options,
            bestOption = if (blocked) null else best?.kind,
            netAdvantage = if (blocked) null else advantage,
            blocked = blocked, blockedUntil = blockedUntil,
            dataGapKeys = gaps.distinct(),
            evidence = if (priced.isNotEmpty()) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
        )
    }

    // ---------- Intrants réutilisés ----------

    /** Poids actuel : dernière pesée ; projection GMQ bornée à 45 j (ESTIMATED, jamais lointaine). */
    private fun currentWeight(points: List<Weighing>, today: LocalDate): Pair<Double?, EvidenceLevel> {
        val last = points.maxByOrNull { it.weighingDate } ?: return null to EvidenceLevel.INSUFFICIENT
        val days = ChronoUnit.DAYS.between(last.weighingDate, today)
        if (days <= 0L) {
            return last.weightKg to (if (last.kind == WeightKind.MEASURED) EvidenceLevel.ESTABLISHED else EvidenceLevel.ESTIMATED)
        }
        val summary = GrowthMetrics.summarize(points.map { it.toWeightPoint() })
        val gmq = summary.recentGmqKgPerDay ?: summary.overallGmqKgPerDay
        return if (gmq != null && gmq > 0.0 && days <= MAX_PROJECTION_DAYS)
            (last.weightKg + gmq * days) to EvidenceLevel.ESTIMATED
        else last.weightKg to EvidenceLevel.ESTIMATED
    }

    /** Coût aliment/jour/tête : ration conseillée du groupe, à défaut attribution observée 365 j. */
    private fun feedCostPerDay(ctx: ScoringContext, groups: List<GroupRationAdvice>): Map<String, Pair<Double, EvidenceLevel>> {
        val result = mutableMapOf<String, Pair<Double, EvidenceLevel>>()
        groups.forEach { g ->
            val cost = g.costPerHeadDay ?: return@forEach
            g.animalIds.forEach { id -> result[id] = cost to EvidenceLevel.ESTIMATED }
        }
        ctx.feedCostByAnimal.forEach { (id, annual) ->
            if (id !in result && annual > 0.0) result[id] = (annual / 365.0) to EvidenceLevel.ESTIMATED
        }
        return result
    }
}