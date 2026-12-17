package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.HerdGenetics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.ProductionMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object DecisionEngine {

    fun analyze(input: DecisionInput): DecisionReport {
        val today = input.today
        val alive = input.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val breedNames = input.breeds.filter { it.deletedAt == null }.associate { it.id to it.name }
        val gestationByBreed = input.breeds.associate { it.id to it.gestationLengthDays }

        val pedigreeLinks = input.pedigree.associateBy { it.id }
        val pedigreeMap = input.pedigree.associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) }

        val weighings = input.weighings.filter { it.deletedAt == null && it.animalId != null }
        val weighingsByAnimal = weighings.groupBy { it.animalId!! }
        val kindlings = input.kindlings.filter { it.deletedAt == null }
        val kindlingsByMother = kindlings.groupBy { it.motherId }
        val kindlingDates = kindlings.associate { it.id to it.kindlingDate }
        val lambs = input.lambs.filter { it.deletedAt == null }
        val lambsByKindling = lambs.groupBy { it.kindlingId }
        val matings = input.matings.filter { it.deletedAt == null }
        // COPILOT v2 : diagnostics TRIÉS par date (le drapeau gestation ne dépend plus de l'ordre d'arrivée).
        val checks = input.pregnancyChecks.filter { it.deletedAt == null }.sortedBy { it.checkDate }
        val treatments = input.treatments.filter { it.deletedAt == null }
        val records = input.healthRecords.filter { it.deletedAt == null }
        val copro = input.coprology.filter { it.deletedAt == null }
        val transactions = input.transactions.filter { it.deletedAt == null && it.animalId != null }

        val inbreeding = alive.filter {
            it.category in setOf(AnimalCategory.BREEDING_EWE, AnimalCategory.RAM, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB)
        }.mapNotNull { a ->
            GeneticsMetrics.inbreedingCoefficient(a.id, pedigreeMap).valueOrNull()?.let { a.id to it }
        }.toMap()

        val eweCycles = computeEweCycles(input, alive, matings, kindlings, gestationByBreed)

        val herdMedianGmq = median(alive.mapNotNull { a ->
            val w = weighingsByAnimal[a.id].orEmpty()
            if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).recentGmqKgPerDay else null
        })
        val nets = transactions.groupBy { it.animalId!! }.mapValues { (_, tx) ->
            tx.filter { !it.transactionDate.isBefore(today.minusDays(365)) }.sumOf {
                if (it.type == TransactionType.INCOME) it.amount else -it.amount
            }
        }.values.filter { it != 0.0 }.map { kotlin.math.abs(it) }

        val activeQ = input.quarantines.filter { it.deletedAt == null && it.status == QuarantineStatus.ACTIVE }.map { it.animalId }.toSet()
        val activeW = input.withdrawals.filter { it.deletedAt == null }.map { it.animalId }.toSet()

        val dependent = lambs.filter { l ->
            l.outcome == LambOutcome.LIVE && l.deathDate == null && l.weaningDate == null &&
                kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, today) < 60 } == true
        }.mapNotNull { l -> kindlings.firstOrNull { it.id == l.kindlingId }?.motherId }.toSet()

        // COPILOT v2 (correctif A3) : descendance construite depuis la GÉNÉALOGIE COMPLÈTE
        // (PedigreeLink inclut les animaux sortis/vendus) — les revenus d'un agneau vendu
        // restent attribués à 50 % à chaque parent connu. Complétée par les fiches vivantes
        // pour les lignées non encore projetées dans pedigree.
        val offspring = buildMap<String, MutableList<String>> {
            input.pedigree.forEach { link ->
                link.motherId?.let { getOrPut(it) { mutableListOf() }.add(link.id) }
                link.fatherId?.let { getOrPut(it) { mutableListOf() }.add(link.id) }
            }
            alive.forEach { a ->
                a.motherId?.let { mother ->
                    val list = getOrPut(mother) { mutableListOf() }
                    if (a.id !in list) list.add(a.id)
                }
                a.fatherId?.let { father ->
                    val list = getOrPut(father) { mutableListOf() }
                    if (a.id !in list) list.add(a.id)
                }
            }
        }

        val damScores = kindlingsByMother.keys.mapNotNull { motherId ->
            val ks = kindlingsByMother[motherId].orEmpty()
            val born = ks.sumOf { it.bornAliveCount }
            if (born == 0) return@mapNotNull null
            val ls = ks.flatMap { lambsByKindling[it.id].orEmpty() }.filter { it.outcome == LambOutcome.LIVE }
            val survived = ls.count { l ->
                l.weaningDate != null || (l.deathDate == null && kindlingDates[l.kindlingId]?.let { !today.isBefore(it.plusDays(90)) } == true)
            }
            motherId to (survived.toDouble() / born * 100.0)
        }.toMap()

        val bcsByAnimal = input.bcsScores.filter { it.deletedAt == null }.groupBy { it.animalId }
        val lateGestationIds = checks.filter { c ->
            val ekd = c.expectedKindlingDate
            c.result != PregnancyResult.NEGATIVE && ekd != null &&
                !ekd.isBefore(today) && !ekd.isAfter(today.plusDays(42))
        }.map { it.animalId }.toSet()

        val milkByAnimal = input.milkRecords.filter { it.deletedAt == null }.groupBy { it.animalId }
        val herdMedianMilk = if (input.milkEnabled) median(
            milkByAnimal.values.mapNotNull { recs ->
                ProductionMetrics.summarizeMilk(recs.filter { !it.recordDate.isBefore(today.minusDays(60)) })?.averagePerRecordedDayLiters
            },
        ) else null

        val herdMedianLambGmq = median(lambs.mapNotNull { l ->
            val aid = l.animalId ?: return@mapNotNull null
            val w = weighingsByAnimal[aid].orEmpty()
            if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).overallGmqKgPerDay else null
        })

        val cyclesForPrior = eweCycles.values.filter { it.exposed > 0 }
        val herdFertilityPrior = if (cyclesForPrior.isNotEmpty())
            cyclesForPrior.sumOf { it.lambed }.toDouble() / cyclesForPrior.sumOf { it.exposed } else null

        val feedCostByAnimal = attributeFeedCost(input, alive, today)

        val ctx = ScoringContext(
            today = today, breedNames = breedNames, pedigreeById = pedigreeLinks, pedigreeMap = pedigreeMap,
            inbreeding = inbreeding, weighingsByAnimal = weighingsByAnimal,
            growthTargets = input.growthTargets.filter { it.deletedAt == null },
            kindlingsByMother = kindlingsByMother, kindlingDates = kindlingDates, lambsByKindling = lambsByKindling,
            eweCycles = eweCycles, matings = matings, pregnancyChecks = checks,
            pregnancyChecksByAnimal = checks.groupBy { it.animalId },
            treatmentsByAnimal = treatments.groupBy { it.animalId },
            recordsByAnimal = records.groupBy { it.animalId },
            coprologyByAnimal = copro.groupBy { it.animalId },
            transactionsByAnimal = transactions.groupBy { it.animalId!! },
            offspringIds = offspring, herdMedianGmq = herdMedianGmq, herdMedianAbsNet = median(nets),
            activeQuarantineIds = activeQ, activeWithdrawalIds = activeW,
            dependentLambs = dependent.associateWith { true }, damScores = damScores,
            milkEnabled = input.milkEnabled, bcsByAnimal = bcsByAnimal, lateGestationIds = lateGestationIds,
            milkByAnimal = milkByAnimal, herdMedianMilk = herdMedianMilk, herdMedianLambGmq = herdMedianLambGmq,
            herdFertilityPrior = herdFertilityPrior, feedCostByAnimal = feedCostByAnimal,
            gestationByBreed = gestationByBreed, breedOfAnimal = alive.associate { it.id to it.breedId },
        )

        val evaluations = alive.map { AnimalScoring.evaluate(it, ctx) }
            .sortedWith(compareByDescending<AnimalEvaluation> { it.globalScore ?: -1.0 }.thenBy { it.code })
        val baseRecommendations = ActionPlanner.plan(input, evaluations, ctx)

        val groupRations = RationAdvisor.advise(input, alive, lateGestationIds)
        val feedPlan = FeedInventoryPlanner.plan(input, groupRations)
        val extraRecommendations =
            FeedInventoryPlanner.recommendations(input, feedPlan) + RationAdvisor.recommendations(input, groupRations) +
                anomalyRecommendation(input, alive)
        // COPILOT A2/A3 + v2 : cohérence AVANT organisation (programme et actions restent alignés).
        val coherent = coherence(input, alive, baseRecommendations + extraRecommendations, ctx, evaluations, feedPlan)
        val organized = TaskProgramPlanner.organize(input, coherent)

        val market = ScenarioPlanner.marketPrice(input)
        val scenarios = ScenarioPlanner.plan(input, alive, evaluations, ctx, groupRations, market)
        val strategy = BreedingStrategyPlanner.plan(input, alive, evaluations, ctx)
        val forecast = ForecastPlanner.plan(input, alive, feedPlan)

        val cycles = eweCycles.values.filter { it.exposed > 0 }
        val exposedEwes = cycles.size
        val fertility = if (cycles.isNotEmpty())
            ReproductionMetrics.fertilityPercent(cycles.count { it.lambed > 0 }, cycles.size).valueOrNull() else null
        val prolificacy = if (kindlings.isNotEmpty())
            ReproductionMetrics.prolificacy(kindlings.sumOf { it.bornAliveCount }, kindlings.size).valueOrNull() else null
        val bornAlive = kindlings.sumOf { it.bornAliveCount }
        // CORRECTIF F (AUDIT 88c8325) : ne compter QUE les agneaux nés VIVANTS.
        // MortalityMetrics.neonatalMortalityPercent est défini « morts 0–7 j / nés vivants »
        // et refuse deaths > bornAlive (INVALID_INPUT). Sans ce filtre, un mort-né portant
        // une deathDate pouvait faire disparaître silencieusement le KPI.
        val neonatalDeaths = lambs.count { l ->
            l.outcome == LambOutcome.LIVE && l.deathDate != null &&
                kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, l.deathDate) in 0..7 } == true
        }
        val neonatal = if (bornAlive >= 5) MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull() else null
        val meanF = inbreeding.values.takeIf { it.isNotEmpty() }?.average()?.times(100.0)
        val pedigreeComplete = if (alive.isNotEmpty()) alive.count { it.motherId != null && it.fatherId != null }.toDouble() / alive.size * 100.0 else null
        val ewes = evaluations.filter { it.sex == Sex.FEMALE && it.category == AnimalCategory.BREEDING_EWE }
        val agedKnown = ewes.mapNotNull { it.ageDays }
        val agedPct = if (agedKnown.size >= 10) agedKnown.count { it >= AnimalScoring.AGED_EWE_DAYS }.toDouble() / agedKnown.size * 100.0 else null

        val from90 = today.minusDays(90)
        val tx90 = input.transactions.filter { it.deletedAt == null && !it.transactionDate.isBefore(from90) && !it.transactionDate.isAfter(today) }
        val revenue = tx90.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = tx90.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val margin90 = if (tx90.isNotEmpty()) EconomicsMetrics.margin(revenue, expenses).valueOrNull() else null
        val feedCost = tx90.filter { it.type == TransactionType.EXPENSE && it.category == com.ovigest.core.domain.model.TransactionCategory.FEED }.sumOf { it.amount }
        val feedShare = if (expenses > 0.0) EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull() else null
        val pipeline = DashboardIntelligence.commercialPipeline(alive, weighings, today)

        val bcsValues = evaluations.mapNotNull { it.bcs }
        val meanBcs = bcsValues.takeIf { it.isNotEmpty() }?.average()
        val thinPercent = if (bcsValues.isNotEmpty())
            evaluations.count { AnimalFlag.LOW_BCS in it.flags }.toDouble() / bcsValues.size * 100.0 else null
        val weanedLastYear = lambs.filter { l ->
            val wd = l.weaningDate
            wd != null && !wd.isBefore(today.minusDays(365)) && !wd.isAfter(today)
        }
        val weanedKg = weanedLastYear.mapNotNull { it.weaningWeightKg }.sum()
        val weanedKgPerEwe = if (exposedEwes > 0 && weanedKg > 0) weanedKg / exposedEwes else null
        val numericalProd = if (exposedEwes > 0 && weanedLastYear.isNotEmpty())
            ReproductionMetrics.numericalProductivityPercent(weanedLastYear.size, exposedEwes).valueOrNull() else null
        val milkAvg = if (input.milkEnabled)
            ProductionMetrics.summarizeMilk(input.milkRecords.filter { it.deletedAt == null && !it.recordDate.isBefore(from90) })?.averagePerRecordedDayLiters else null
        val youngMean = evaluations.filter { it.ageDays != null && it.ageDays!! < 365 }.mapNotNull { it.globalScore }.takeIf { it.isNotEmpty() }?.average()
        val adultMean = evaluations.filter { it.ageDays != null && it.ageDays!! >= 365 }.mapNotNull { it.globalScore }.takeIf { it.isNotEmpty() }?.average()

        val herdGaps = buildList {
            if (alive.isEmpty()) add("herd_gap_empty")
            if (alive.isNotEmpty() && alive.count { it.birthDate == null } > 0) add("herd_gap_birthdates")
            if (matings.isEmpty() && kindlings.isEmpty()) add("herd_gap_repro")
            if (weighings.isEmpty()) add("herd_gap_weights")
            if (transactions.isEmpty()) add("herd_gap_economics")
            if (input.campaigns.none { it.deletedAt == null }) add("herd_gap_campaigns")
            if (input.bcsScores.none { it.deletedAt == null }) add("herd_gap_bcs")
            if (input.milkEnabled && input.milkRecords.none { it.deletedAt == null }) add("herd_gap_milk")
            if (pedigreeComplete != null && pedigreeComplete < 50.0) add("herd_gap_pedigree")
        }

        val kpis = HerdKpis(
            aliveCount = alive.size, fertilityPercent = fertility, prolificacy = prolificacy,
            neonatalMortalityPercent = neonatal, meanInbreedingPercent = meanF,
            pedigreeCompletenessPercent = pedigreeComplete, agedEwePercent = agedPct,
            margin90 = margin90, feedSharePercent90 = feedShare,
            commercialReady30 = pipeline.ready30, commercialReady60 = pipeline.ready60,
            keepCount = evaluations.count { it.classification == AnimalClass.KEEP },
            watchCount = evaluations.count { it.classification == AnimalClass.WATCH },
            cullCount = evaluations.count { it.classification == AnimalClass.SELL_OR_CULL },
            meanCoveragePercent = evaluations.map { it.coverage }.takeIf { it.isNotEmpty() }?.average()?.times(100.0),
            meanBcs = meanBcs, thinPercent = thinPercent, weanedKgPerEweExposed = weanedKgPerEwe,
            numericalProductivityPercent = numericalProd, milkAvgLitersPerDay = milkAvg,
            youngMeanScore = youngMean, adultMeanScore = adultMean,
            feedAutonomyDays = feedPlan.minAutonomyDays,
            dailyFeedCostProjected = feedPlan.herdDailyFeedCost,
            waterLitersPerDay = feedPlan.waterLitersPerDay,
        )

        return DecisionReport(
            today = today, evaluations = evaluations, recommendations = organized.recommendations,
            kpis = kpis, herdGapKeys = herdGaps, currency = input.currency,
            feedPlan = feedPlan, groupRations = groupRations,
            program = organized.program, routines = organized.routines,
            market = market, scenarios = scenarios, strategy = strategy, forecast = forecast,
        )
    }

    /**
     * COPILOT v2 (correctif A9) — anomalies de données, action de correction unique et ciblée.
     * Détections LOCALES au module (mêmes règles documentées que DashboardIntelligence, pas de
     * dépendance à son IntelligenceInput) + audit de généalogie HerdGenetics RÉUTILISÉ.
     * Une seule recommandation agrégée ; le premier animal fautif porte le raccourci de saisie.
     */
    private fun anomalyRecommendation(
        input: DecisionInput,
        alive: List<com.ovigest.core.domain.model.Animal>,
    ): List<Recommendation> {
        val today = input.today
        val futureBirths = alive.filter { it.birthDate?.isAfter(today) == true }.map { it.id }
        val kindlingDates = input.kindlings.filter { it.deletedAt == null }.associate { it.id to it.kindlingDate }
        val deathBeforeBirth = input.lambs.filter { l ->
            l.deletedAt == null && l.deathDate != null &&
                kindlingDates[l.kindlingId]?.let { l.deathDate!!.isBefore(it) } == true
        }.mapNotNull { it.animalId }
        val pedigreeMap = input.pedigree.associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) }
        val pedigreeIssues = HerdGenetics.audit(pedigreeMap, alive).map { it.animalId }
        val ids = (futureBirths + deathBeforeBirth + pedigreeIssues).distinct()
        if (ids.isEmpty()) return emptyList()
        return listOf(
            Recommendation(
                ActionKind.DATA_ANOMALY, DecisionHorizon.SHORT_TERM, DecisionPriority.HIGH, DecisionDomain.DATA,
                animalIds = ids, evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.ILRI),
                params = mapOf("count" to ids.size.toString()),
            ),
        )
    }

    /**
     * COPILOT — passe de cohérence (anti-contradictions / anti-redondances, A2/A3 + v2 A5/A6) :
     *  - DATA_WEIGHING retiré si WEIGHING_STALE couvre déjà la même demande (une seule action) ;
     *  - COMMERCIAL_READY : jamais d'animal sous délai d'attente ou quarantaine ACTIVE
     *    (sécurité alimentaire), ni d'animal SELL_OR_CULL (déjà couvert par CULL_REVIEW +
     *    scénario de réforme : « engraisser » et « réformer » ne se contredisent plus) ;
     *    effectif et échéance recalculés sur les animaux restants via le moteur zootech existant ;
     *  - STOCK_RUNOUT retiré pour les stocks d'un aliment qui a déjà une COMMANDE chiffrée
     *    (STOCK_ORDER : quantité + date + coût) — une seule action « acheter » par aliment ;
     *  - LOW_STOCK : effectif recalculé hors aliments déjà commandés ; supprimée si vide.
     */
    private fun coherence(
        input: DecisionInput,
        alive: List<com.ovigest.core.domain.model.Animal>,
        recs: List<Recommendation>,
        ctx: ScoringContext,
        evals: List<AnimalEvaluation>,
        feedPlan: FeedPlan,
    ): List<Recommendation> {
        val hasStaleWeighing = recs.any { it.kind == ActionKind.WEIGHING_STALE }
        val blocked = ctx.activeQuarantineIds + ctx.activeWithdrawalIds
        val cullIds = evals.filter { it.classification == AnimalClass.SELL_OR_CULL }.map { it.animalId }.toSet()
        val orderedFeedIds = recs.filter { it.kind == ActionKind.STOCK_ORDER }.mapNotNull { it.lotId }.toSet()
        val orderedStockIds = feedPlan.stocks.filter { it.feedstuffId in orderedFeedIds }.flatMap { it.stockIds }.toSet()
        return recs.mapNotNull { rec ->
            when {
                rec.kind == ActionKind.DATA_WEIGHING && hasStaleWeighing -> null
                rec.kind == ActionKind.STOCK_RUNOUT && rec.lotId != null && rec.lotId in orderedStockIds -> null
                rec.kind == ActionKind.LOW_STOCK && orderedFeedIds.isNotEmpty() -> {
                    val remaining = input.stocks.filter {
                        it.deletedAt == null && it.id in input.lowStockIds &&
                            it.feedstuffId !in orderedFeedIds
                    }
                    if (remaining.isEmpty()) null
                    else rec.copy(params = rec.params + ("count" to remaining.size.toString()))
                }
                rec.kind == ActionKind.COMMERCIAL_READY && rec.animalIds.any { it in blocked || it in cullIds } -> {
                    val ids = rec.animalIds.filterNot { it in blocked || it in cullIds }
                    if (ids.isEmpty()) null
                    else {
                        val pipeline = DashboardIntelligence.commercialPipeline(
                            alive.filter { it.id in ids },
                            input.weighings.filter { it.deletedAt == null },
                            input.today,
                        )
                        rec.copy(
                            animalIds = ids,
                            dueDate = pipeline.items.minOfOrNull { it.date },
                            params = rec.params + ("count" to ids.size.toString()),
                        )
                    }
                }
                else -> rec
            }
        }
    }

    /**
     * Attribution du coût aliment (ESTIMATED) : distribution individuelle → totalité ;
     * distribution par lot → quantité / effectif actuel du lot. Prix = Feedstuff.pricePerKgAsFed
     * via le stock. Un prix inconnu n'invente AUCUN coût (ignoré, documenté).
     */
    private fun attributeFeedCost(input: DecisionInput, alive: List<com.ovigest.core.domain.model.Animal>, today: LocalDate): Map<String, Double> {
        val from = today.minusDays(365)
        val priceByStock = input.stocks.filter { it.deletedAt == null }.associate { s ->
            s.id to input.feedstuffs.firstOrNull { it.id == s.feedstuffId && it.deletedAt == null }?.pricePerKgAsFed
        }
        val headCountByLot = alive.filter { it.lotId != null }.groupingBy { it.lotId!! }.eachCount()
        val result = mutableMapOf<String, Double>()
        for (d in input.distributions) {
            if (d.deletedAt != null || d.distributionDate.isBefore(from) || d.distributionDate.isAfter(today)) continue
            val price = d.feedStockId?.let { priceByStock[it] } ?: continue
            if (price == null || price <= 0.0) continue
            val cost = d.quantityKg * price
            val animalId = d.animalId
            val lotId = d.lotId
            when {
                animalId != null -> result[animalId] = (result[animalId] ?: 0.0) + cost
                lotId != null -> {
                    val heads = headCountByLot[lotId] ?: 0
                    if (heads > 0) {
                        val perHead = cost / heads
                        alive.filter { it.lotId == lotId }.forEach { a -> result[a.id] = (result[a.id] ?: 0.0) + perHead }
                    }
                }
            }
        }
        return result
    }

    private fun computeEweCycles(
        input: DecisionInput,
        alive: List<com.ovigest.core.domain.model.Animal>,
        matings: List<com.ovigest.core.domain.model.Mating>,
        kindlings: List<com.ovigest.core.domain.model.Kindling>,
        gestationByBreed: Map<String, Int>,
    ): Map<String, EweCycles> {
        val today = input.today
        val breedOf = alive.associate { it.id to it.breedId }
        fun gestation(eweId: String): Int = breedOf[eweId]?.let { gestationByBreed[it] } ?: 150
        val campaigns = input.campaigns.filter { it.deletedAt == null }
        val result = mutableMapOf<String, EweCycles>()
        val eweIds = (matings.map { it.eweId } + kindlings.map { it.motherId }).distinct()

        for (eweId in eweIds) {
            val g = gestation(eweId).toLong()
            val eweMatings = matings.filter { it.eweId == eweId }.sortedBy { it.matingDate }
            val eweKindlings = kindlings.filter { it.motherId == eweId }
            val closedCampaigns = campaigns.filter { c ->
                val end = c.endDate
                !today.isBefore(c.startDate.plusDays(g + 20)) && (end == null || !today.isBefore(end.plusDays(g + 20)))
            }
            if (closedCampaigns.isNotEmpty()) {
                var exposed = 0; var lambed = 0
                for (c in closedCampaigns) {
                    val end = c.endDate ?: c.startDate.plusDays(60)
                    val cm = eweMatings.filter { m ->
                        m.campaignId == c.id || (!m.matingDate.isBefore(c.startDate) && !m.matingDate.isAfter(end))
                    }
                    if (cm.isEmpty()) continue
                    exposed++
                    val matingIds = cm.map { it.id }.toSet()
                    val ok = eweKindlings.any { k ->
                        k.matingId in matingIds ||
                            (!k.kindlingDate.isBefore(c.startDate.plusDays(g - 20)) && !k.kindlingDate.isAfter(end.plusDays(g + 20)))
                    }
                    if (ok) lambed++
                }
                if (exposed > 0) result[eweId] = EweCycles(exposed, lambed, fromCampaigns = true)
                continue
            }
            if (eweMatings.isNotEmpty()) {
                val clusters = mutableListOf<MutableList<com.ovigest.core.domain.model.Mating>>()
                for (m in eweMatings) {
                    val last = clusters.lastOrNull()
                    if (last == null || ChronoUnit.DAYS.between(last.last().matingDate, m.matingDate) > 150) clusters += mutableListOf(m)
                    else last += m
                }
                var exposed = 0; var lambed = 0
                for (cluster in clusters) {
                    val first = cluster.first().matingDate
                    val last = cluster.last().matingDate
                    if (today.isBefore(last.plusDays(g + 20))) continue
                    exposed++
                    val ids = cluster.map { it.id }.toSet()
                    val ok = eweKindlings.any { k ->
                        k.matingId in ids ||
                            (!k.kindlingDate.isBefore(first.plusDays(g - 20)) && !k.kindlingDate.isAfter(last.plusDays(g + 20)))
                    }
                    if (ok) lambed++
                }
                if (exposed > 0) result[eweId] = EweCycles(exposed, lambed, fromCampaigns = false)
            }
        }
        return result
    }
}