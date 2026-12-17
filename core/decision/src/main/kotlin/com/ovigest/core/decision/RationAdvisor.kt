package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.zootech.NutrientRequirements
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.ProductionMetrics
import com.ovigest.core.zootech.RationFlag
import com.ovigest.core.zootech.RationIngredientInput
import com.ovigest.core.zootech.RequirementsInput
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * LOT DECISION+ — conseiller alimentaire PAR GROUPE (pur, JVM, déterministe, borné).
 *
 * Méthode (heuristique coût/qualité DOCUMENTÉE, complémentaire de l'optimiseur simplexe exact
 * du module Nutrition — aucun doublon : la formulation au moindre coût reste là-bas) :
 *  1. groupes = catégorie × stade physiologique (gestation fin ≤ 42 j via diagnostics réels) ;
 *  2. poids représentatif = médiane des dernières pesées (ESTIMATED si estimées/anciennes ;
 *     repli racial adulte UNIQUEMENT pour les adultes, jamais pour les jeunes : lacune signalée) ;
 *  3. besoins = NutritionRequirements.estimate (INRA/NRC simplifié, réutilisé) + eau (2,5 L/kg MS,
 *     ×1,3 lactation, ×1,5 chaleur juin–sept Afrique du Nord ; NRC 2007, INRA 2018, FAO) ;
 *  4. ration : fourrage d'abord (part cible par stade, garde-fou rumen ≥ 30 % MS), puis complément
 *     énergétique au meilleur coût/MJ, puis protéines au meilleur coût/kg PB (échange borné 40 %),
 *     puis minéral si Ca/P connus et déficit ; aliments EN STOCK préférés ; garde-fou stock :
 *     un aliment ne couvre pas plus que stock/effectif sur 7 jours (repli catalogue signalé) ;
 *  5. quantités arrondies au gramme supérieur, évaluation RECALCULÉE via evaluateRation (réutilisé) ;
 *  6. transition : aliment nouveau ≥ 15 % MS vs distributions tracées 14 j → adaptation 10–14 j ;
 *  7. coûts null si un prix manque (jamais inventés) ; coût observé 30 j publié pour comparaison.
 *
 * AUDIT 88c8325 — deux correctifs ciblés, aucun autre changement de comportement :
 *  - C1 : correction minérale dirigée par simulation (voir mineralImbalanceScore) ;
 *  - C2 : portée du groupe laitier = médiane des derniers agnelages des membres.
 */
internal object RationAdvisor {

    const val MAX_FEEDS = 24
    const val STOCK_GUARD_DAYS = 7.0
    const val MIN_FORAGE_SHARE = 0.30
    const val TRANSITION_SHARE = 0.15
    const val WATER_L_PER_KG_DM = 2.5
    const val WATER_LACTATION_FACTOR = 1.3
    const val WATER_HEAT_FACTOR = 1.5
    const val WATER_MIN_L = 2.0
    const val MINERAL_ALLOWANCE_KG = 0.02

    private val youngCategories = setOf(
        AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB,
    )
    private val ramStages = setOf(GroupStage.RAM_MAINTENANCE, GroupStage.RAM_MATING)
    private val adultStages = setOf(
        GroupStage.MAINTENANCE, GroupStage.EARLY_GESTATION, GroupStage.LATE_GESTATION,
        GroupStage.LACTATION, GroupStage.RAM_MAINTENANCE, GroupStage.RAM_MATING,
    )

    fun advise(input: DecisionInput, alive: List<Animal>, lateGestationIds: Set<String>): List<GroupRationAdvice> {
        val today = input.today
        val feeds = input.feedstuffs.filter {
            it.deletedAt == null && it.dryMatterPct.isFinite() && it.dryMatterPct > 0.0 && it.dryMatterPct <= 100.0 &&
                it.energyMeMjPerKgDm.isFinite() && it.energyMeMjPerKgDm >= 0.0 &&
                it.crudeProteinPctDm.isFinite() && it.crudeProteinPctDm >= 0.0
        }.sortedWith(compareBy({ it.name }, { it.id })).take(MAX_FEEDS)
        val feedsById = feeds.associateBy { it.id }
        val stocks = input.stocks.filter { it.deletedAt == null }
        val availableByFeed = stocks.groupBy { it.feedstuffId }.mapValues { (_, l) -> l.sumOf { it.quantityKg } }
        val stockToFeed = stocks.associate { it.id to it.feedstuffId }
        val breedNames = input.breeds.filter { it.deletedAt == null }.associate { it.id to it.name }
        val checksByAnimal = input.pregnancyChecks.filter { it.deletedAt == null }.groupBy { it.animalId }
        val kindlingsByMother = input.kindlings.filter { it.deletedAt == null }.groupBy { it.motherId }
        val milkByAnimal = input.milkRecords.filter { it.deletedAt == null }.groupBy { it.animalId }
        val weighingsByAnimal = input.weighings.filter { it.deletedAt == null && it.animalId != null }.groupBy { it.animalId!! }
        val targets = input.growthTargets.filter { it.deletedAt == null }
        val ramMating = input.campaigns.filter { it.deletedAt == null }.any {
            !it.startDate.isAfter(today) && !(it.endDate ?: it.startDate.plusDays(60)).isBefore(today)
        }
        val hot = input.country in setOf(FarmCountry.TUNISIA, FarmCountry.ALGERIA, FarmCountry.MOROCCO) &&
            today.monthValue in 6..9
        val distributions = input.distributions.filter { it.deletedAt == null }

        fun stageOf(a: Animal): GroupStage = when {
            a.category == AnimalCategory.FATTENING || a.physiologicalStatus == PhysiologicalStatus.FATTENING -> GroupStage.FATTENING
            a.category in youngCategories || a.physiologicalStatus == PhysiologicalStatus.GROWING -> GroupStage.GROWTH
            a.category == AnimalCategory.RAM || a.sex == Sex.MALE -> if (ramMating) GroupStage.RAM_MATING else GroupStage.RAM_MAINTENANCE
            else -> {
                val latest = checksByAnimal[a.id]?.maxByOrNull { it.checkDate }
                val kindledAfter = latest != null &&
                    kindlingsByMother[a.id].orEmpty().any { !it.kindlingDate.isBefore(latest.checkDate) }
                val positive = latest != null && !kindledAfter &&
                    latest.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) &&
                    (latest.expectedKindlingDate == null || !latest.expectedKindlingDate!!.isBefore(today))
                when {
                    a.physiologicalStatus == PhysiologicalStatus.LACTATING -> GroupStage.LACTATION
                    a.physiologicalStatus == PhysiologicalStatus.PREGNANT || positive ->
                        if (a.id in lateGestationIds) GroupStage.LATE_GESTATION else GroupStage.EARLY_GESTATION
                    else -> GroupStage.MAINTENANCE
                }
            }
        }

        val groups = alive.groupBy { it.category to stageOf(it) }
        return groups.entries
            .sortedByDescending { it.value.size }
            .take(12)
            .map { (key, members) ->
                val (category, stage) = key
                evaluateGroup(
                    input, today, category, stage, members, feeds, feedsById, availableByFeed,
                    stockToFeed, breedNames, checksByAnimal, kindlingsByMother, milkByAnimal,
                    weighingsByAnimal, targets, distributions, hot,
                )
            }
            .sortedWith(compareBy({ it.stage.ordinal }, { it.category.name }))
    }

    private fun evaluateGroup(
        input: DecisionInput,
        today: LocalDate,
        category: AnimalCategory,
        stage: GroupStage,
        members: List<Animal>,
        feeds: List<Feedstuff>,
        feedsById: Map<String, Feedstuff>,
        availableByFeed: Map<String, Double>,
        stockToFeed: Map<String, String>,
        breedNames: Map<String, String>,
        checksByAnimal: Map<String, List<com.ovigest.core.domain.model.PregnancyCheck>>,
        kindlingsByMother: Map<String, List<com.ovigest.core.domain.model.Kindling>>,
        milkByAnimal: Map<String, List<com.ovigest.core.domain.model.MilkRecord>>,
        weighingsByAnimal: Map<String, List<com.ovigest.core.domain.model.Weighing>>,
        targets: List<com.ovigest.core.domain.model.GrowthTarget>,
        distributions: List<com.ovigest.core.domain.model.FeedDistribution>,
        hot: Boolean,
    ): GroupRationAdvice {
        val groupKey = "${category.name}:${stage.name}"
        val ids = members.map { it.id }
        val heads = members.size
        val gaps = mutableListOf<String>()

        // ---- Poids représentatif (médiane des dernières pesées ; jamais inventé) ----
        val latest = members.mapNotNull { a -> weighingsByAnimal[a.id]?.maxByOrNull { it.weighingDate } }
        var weight = median(latest.map { it.weightKg })
        var weightEvidence = EvidenceLevel.ESTABLISHED
        var weightStale = false
        val profile = members.mapNotNull { BreedReference.match(breedNames[it.breedId]) }.firstOrNull() ?: BreedReference.generic
        if (weight == null) {
            if (stage in adultStages) {
                weight = if (stage in ramStages) profile.adultMaleKg else profile.adultFemaleKg
                weightEvidence = EvidenceLevel.ESTIMATED
            } else {
                weightEvidence = EvidenceLevel.INSUFFICIENT
                gaps += "gap_group_weight"
            }
        } else {
            if (latest.any { it.kind != WeightKind.MEASURED }) weightEvidence = EvidenceLevel.ESTIMATED
            weightStale = latest.none { !it.weighingDate.isBefore(today.minusDays(90)) }
            if (weightStale && weightEvidence == EvidenceLevel.ESTABLISHED) weightEvidence = EvidenceLevel.ESTIMATED
        }
        val ageMedian = median(members.mapNotNull { a ->
            a.birthDate?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today).toInt().takeIf { d -> d >= 0 }?.toDouble() }
        })?.toInt()

        // ---- Besoins (moteur zootechnique réutilisé) + eau ----
        var requirements: GroupRequirements? = null
        var zootechReq: NutrientRequirements? = null
        if (weight != null && weight > 0.0) {
            val litter = when (stage) {
                GroupStage.LACTATION -> {
                    // CORRECTIF C2 (AUDIT 88c8325) : médiane des portées du DERNIER agnelage
                    // de CHAQUE membre. L'ancien code lisait members.first() uniquement, ce
                    // qui dimensionnait tout le groupe sur un seul agnelage (souvent simple)
                    // et sous-estimait les besoins des brebis allaitant des jumeaux.
                    // Repli 1 UNIQUEMENT si aucun agnelage n'est tracé (convention documentée,
                    // aucune portée inventée animal par animal).
                    val litters = members.mapNotNull { m ->
                        kindlingsByMother[m.id]?.maxByOrNull { it.kindlingDate }?.bornAliveCount?.coerceAtLeast(1)
                    }
                    median(litters.map { it.toDouble() })?.toInt()?.coerceAtLeast(1) ?: 1
                }
                GroupStage.EARLY_GESTATION, GroupStage.LATE_GESTATION -> {
                    val r = members.mapNotNull { checksByAnimal[it.id]?.maxByOrNull { c -> c.checkDate }?.result }
                    when {
                        PregnancyResult.MULTIPLE in r -> 3
                        PregnancyResult.DOUBLE in r -> 2
                        else -> 1
                    }
                }
                else -> 1
            }
            val milkYield = if (stage == GroupStage.LACTATION && input.milkEnabled) median(
                members.mapNotNull { a ->
                    ProductionMetrics.summarizeMilk(
                        milkByAnimal[a.id].orEmpty().filter { !it.recordDate.isBefore(today.minusDays(60)) },
                    )?.averagePerRecordedDayLiters
                },
            ) else null
            val gain = if (stage == GroupStage.GROWTH || stage == GroupStage.FATTENING) {
                val target = targets.firstOrNull { t ->
                    (t.breedId == null || members.any { it.breedId == t.breedId }) &&
                        (t.sex == null || members.any { it.sex == t.sex }) &&
                        ageMedian != null && abs(t.ageDays - ageMedian) <= 45
                }
                if (target != null && ageMedian != null && ageMedian > 0) target.targetWeightKg / ageMedian
                else BreedReference.expectedGmq(profile, ageMedian)
            } else null
            val physio = when (stage) {
                GroupStage.EARLY_GESTATION, GroupStage.LATE_GESTATION -> PhysiologicalStatus.PREGNANT
                GroupStage.LACTATION -> PhysiologicalStatus.LACTATING
                GroupStage.GROWTH -> PhysiologicalStatus.GROWING
                GroupStage.FATTENING -> PhysiologicalStatus.FATTENING
                else -> PhysiologicalStatus.OPEN
            }
            zootechReq = NutritionRequirements.estimate(
                RequirementsInput(
                    weightKg = weight, sex = members.first().sex, physiologicalStatus = physio,
                    ageDays = ageMedian, targetDailyGainKg = gain, litterSize = litter,
                    milkYieldKgPerDay = milkYield, lateGestation = stage == GroupStage.LATE_GESTATION,
                    matingSeasonRam = stage == GroupStage.RAM_MATING,
                ),
            ).valueOrNull()
            zootechReq?.let { r ->
                val water = (r.dryMatterIntakeKg * WATER_L_PER_KG_DM *
                    (if (stage == GroupStage.LACTATION) WATER_LACTATION_FACTOR else 1.0) *
                    (if (hot) WATER_HEAT_FACTOR else 1.0)).coerceAtLeast(WATER_MIN_L)
                requirements = GroupRequirements(
                    r.dryMatterIntakeKg, r.energyMeMjPerDay, r.crudeProteinGPerDay,
                    r.calciumGPerDay, r.phosphorusGPerDay, water,
                )
            }
        }

        // ---- Construction de la ration ----
        val forageShareTarget = when (stage) {
            GroupStage.MAINTENANCE, GroupStage.RAM_MAINTENANCE, GroupStage.RAM_MATING -> 0.70
            GroupStage.EARLY_GESTATION -> 0.65
            GroupStage.LATE_GESTATION -> 0.50
            GroupStage.LACTATION -> 0.55
            GroupStage.GROWTH -> 0.45
            GroupStage.FATTENING -> 0.35
        }
        var stockFallback = false
        var quantities: Map<String, Double> = emptyMap()
        if (zootechReq != null && feeds.isNotEmpty()) {
            quantities = buildQuantities(feeds, zootechReq, forageShareTarget) { f ->
                (availableByFeed[f.id] ?: 0.0) / heads / STOCK_GUARD_DAYS
            }
            val me = totalsOf(quantities, feedsById).second
            if (me < zootechReq.energyMeMjPerDay * 0.80) {
                // Stocks insuffisants pour couvrir 80 % de l'énergie : repli catalogue (approvisionnement requis).
                quantities = buildQuantities(feeds, zootechReq, forageShareTarget) { Double.MAX_VALUE }
                stockFallback = true
                gaps += "gap_stock_for_ration"
            }
        } else if (zootechReq != null) {
            gaps += "gap_ration_no_feed"
        }

        // ---- Évaluation recalculée depuis les quantités arrondies ----
        val inputs = quantities.entries.filter { it.value > 0.0 }.mapNotNull { (id, kg) ->
            val f = feedsById[id] ?: return@mapNotNull null
            RationIngredientInput(
                name = f.name, quantityAsFedKg = kg, dryMatterPct = f.dryMatterPct,
                energyMeMjPerKgDm = f.energyMeMjPerKgDm, crudeProteinPctDm = f.crudeProteinPctDm,
                calciumPctDm = f.calciumPctDm, phosphorusPctDm = f.phosphorusPctDm,
                pricePerKgAsFed = f.pricePerKgAsFed,
            )
        }
        val evaluation = if (inputs.isNotEmpty() && zootechReq != null)
            NutritionRequirements.evaluateRation(inputs, zootechReq).valueOrNull() else null
        val issues = mutableListOf<RationIssue>()
        evaluation?.flags?.forEach { issues += mapFlag(it) }
        val totalDm = evaluation?.totals?.dryMatterKg ?: 0.0
        val forageDm = quantities.entries.sumOf { (id, kg) ->
            val f = feedsById[id]
            if (f != null && f.category == FeedCategory.FORAGE) kg * f.dryMatterPct / 100.0 else 0.0
        }
        val forageShare = if (totalDm > 0.0) forageDm / totalDm * 100.0 else null
        if (inputs.isNotEmpty() && (forageShare == null || forageShare < MIN_FORAGE_SHARE * 100.0)) issues += RationIssue.NO_FORAGE

        // ---- Transition (vs distributions tracées 14 j du groupe) ----
        val lotIds = members.mapNotNull { it.lotId }.toSet()
        val idSet = ids.toSet()
        val recent = distributions.filter {
            !it.distributionDate.isBefore(today.minusDays(14)) && !it.distributionDate.isAfter(today) &&
                (it.animalId in idSet || (it.lotId != null && it.lotId in lotIds))
        }
        val observedFeedIds = recent.mapNotNull { it.feedStockId?.let { s -> stockToFeed[s] } }.toSet()
        val newFeeds = if (observedFeedIds.isNotEmpty() && totalDm > 0.0) {
            quantities.entries.filter { (id, kg) ->
                val f = feedsById[id]
                f != null && id !in observedFeedIds && kg * f.dryMatterPct / 100.0 / totalDm >= TRANSITION_SHARE
            }.mapNotNull { feedsById[it.key]?.name }
        } else emptyList()
        if (newFeeds.isNotEmpty()) issues += RationIssue.TRANSITION_NEEDED

        // ---- Coûts (null si un prix manque) + comparaison à l'existant observé ----
        val ingredients = quantities.entries.filter { it.value > 0.0 }.mapNotNull { (id, kg) ->
            val f = feedsById[id] ?: return@mapNotNull null
            RationIngredientAdvice(
                feedstuffId = id, feedName = f.name, category = f.category,
                quantityKgPerHeadDay = kg, dryMatterKg = kg * f.dryMatterPct / 100.0,
                costPerHeadDay = f.pricePerKgAsFed?.let { it * kg },
                availableKg = availableByFeed[id] ?: 0.0,
            )
        }.sortedWith(compareByDescending<RationIngredientAdvice> { it.quantityKgPerHeadDay }.thenBy { it.feedName })
        val allPriced = ingredients.isNotEmpty() && ingredients.all { it.costPerHeadDay != null }
        val costHead = if (allPriced) ingredients.sumOf { it.costPerHeadDay!! } else null
        if (ingredients.any { feedsById[it.feedstuffId]?.pricePerKgAsFed == null }) gaps += "gap_feed_prices"
        if (ingredients.any { feedsById[it.feedstuffId]?.let { f -> f.calciumPctDm == null || f.phosphorusPctDm == null } == true })
            gaps += "gap_feed_minerals"
        val window30 = distributions.filter {
            !it.distributionDate.isBefore(today.minusDays(29)) && !it.distributionDate.isAfter(today) &&
                (it.animalId in idSet || (it.lotId != null && it.lotId in lotIds))
        }
        val observedCostHead = if (window30.isNotEmpty() && heads > 0) {
            var sum = 0.0; var priced = 0
            window30.forEach { d ->
                val feed = d.feedStockId?.let { stockToFeed[it] }?.let { feedsById[it] }
                val price = feed?.pricePerKgAsFed
                if (price != null) { sum += d.quantityKg * price; priced++ }
            }
            if (priced == window30.size) sum / 30.0 / heads else null
        } else null

        return GroupRationAdvice(
            groupKey = groupKey, category = category, stage = stage, animalIds = ids, headCount = heads,
            representativeWeightKg = weight, weightEvidence = weightEvidence, weightStale = weightStale,
            requirements = requirements, ingredients = ingredients,
            energyCoveragePercent = evaluation?.energyCoveragePercent,
            proteinCoveragePercent = evaluation?.proteinCoveragePercent,
            caPRatio = evaluation?.caPRatio, issues = issues.distinct(),
            costPerHeadDay = costHead, costPerDayTotal = costHead?.let { it * heads },
            observedCostPerHeadDay = observedCostHead, forageSharePercent = forageShare,
            evidence = if (requirements != null && ingredients.isNotEmpty()) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
            transitionNewFeedNames = newFeeds, dataGapKeys = gaps.distinct(),
        )
    }

    /** Heuristique déterministe : fourrage → énergie (coût/MJ) → protéines (coût/kg PB, échange ≤ 40 %) → minéral. */
    private fun buildQuantities(
        feeds: List<Feedstuff>,
        req: NutrientRequirements,
        forageShareTarget: Double,
        stockCap: (Feedstuff) -> Double,
    ): Map<String, Double> {
        val q = mutableMapOf<String, Double>()
        fun dmOf(id: String): Double = (q[id] ?: 0.0) * (feeds.first { it.id == id }.dryMatterPct / 100.0)
        fun totals(): Triple<Double, Double, Double> {
            var dm = 0.0; var me = 0.0; var cp = 0.0
            q.forEach { (id, kg) ->
                val f = feeds.first { it.id == id }
                val d = kg * f.dryMatterPct / 100.0
                dm += d; me += d * f.energyMeMjPerKgDm; cp += d * f.crudeProteinPctDm * 10.0
            }
            return Triple(dm, me, cp)
        }
        fun costPerMj(f: Feedstuff): Double {
            val p = f.pricePerKgAsFed ?: return Double.MAX_VALUE
            val perKg = f.dryMatterPct / 100.0 * f.energyMeMjPerKgDm
            return if (perKg > 0.0) p / perKg else Double.MAX_VALUE
        }
        fun costPerCp(f: Feedstuff): Double {
            val p = f.pricePerKgAsFed ?: return Double.MAX_VALUE
            val perKg = f.dryMatterPct / 100.0 * f.crudeProteinPctDm * 10.0
            return if (perKg > 0.0) p / perKg else Double.MAX_VALUE
        }
        fun inStockFirst(f: Feedstuff): Int = if (stockCap(f) > 0.0) 0 else 1
        fun add(f: Feedstuff, asFedKg: Double) {
            val capped = minOf(asFedKg, stockCap(f))
            if (capped > 0.0) q[f.id] = (q[f.id] ?: 0.0) + capped
        }

        val forages = feeds.filter { it.category == FeedCategory.FORAGE }
            .sortedWith(compareBy({ inStockFirst(it) }, { costPerMj(it) }, { -it.energyMeMjPerKgDm }, { it.name }))
        val concentrates = feeds.filter { it.category != FeedCategory.FORAGE && it.category != FeedCategory.MINERAL }
        // 1) Fourrage
        var forageDmLeft = req.dryMatterIntakeKg * forageShareTarget
        for (f in forages) {
            if (forageDmLeft <= 0.005) break
            val dmFrac = f.dryMatterPct / 100.0
            add(f, forageDmLeft / dmFrac)
            forageDmLeft -= dmOf(f.id)
        }
        // 2) Énergie
        val energyOrder = concentrates.sortedWith(compareBy({ inStockFirst(it) }, { costPerMj(it) }, { -it.energyMeMjPerKgDm }, { it.name }))
        for (f in energyOrder) {
            var (dm, me, _) = totals()
            val gap = req.energyMeMjPerDay - me
            val dmLeft = req.dryMatterIntakeKg - dm
            if (gap <= req.energyMeMjPerDay * 0.02 || dmLeft <= 0.01) break
            val mePerKg = f.dryMatterPct / 100.0 * f.energyMeMjPerKgDm
            if (mePerKg <= 0.0) continue
            add(f, minOf(gap / mePerKg, dmLeft / (f.dryMatterPct / 100.0)))
        }
        // 3) Protéines
        run {
            val (_, _, cp) = totals()
            if (cp < req.crudeProteinGPerDay * 0.95) {
                val proteins = concentrates.filter { it.crudeProteinPctDm >= 18.0 }
                    .sortedWith(compareBy({ inStockFirst(it) }, { costPerCp(it) }, { -it.crudeProteinPctDm }, { it.name }))
                val best = proteins.firstOrNull()
                if (best != null) {
                    val (dm, _, cpNow) = totals()
                    val dmLeft = req.dryMatterIntakeKg - dm
                    val cpGap = req.crudeProteinGPerDay - cpNow
                    val cpPerKgDm = best.crudeProteinPctDm * 10.0
                    if (dmLeft > 0.02) {
                        add(best, minOf(cpGap / cpPerKgDm, dmLeft) / (best.dryMatterPct / 100.0))
                    } else {
                        // Échange borné : remplacer ≤ 40 % MS du concentré le moins protéique.
                        val donor = concentrates.filter { it.id != best.id && (q[it.id] ?: 0.0) > 0.0 && it.crudeProteinPctDm < 18.0 }
                            .minByOrNull { it.crudeProteinPctDm }
                        if (donor != null) {
                            val donorDm = dmOf(donor.id)
                            val swapDm = minOf(donorDm * 0.40, cpGap / cpPerKgDm)
                            if (swapDm > 0.01) {
                                q[donor.id] = (q[donor.id] ?: 0.0) - swapDm / (donor.dryMatterPct / 100.0)
                                add(best, swapDm / (best.dryMatterPct / 100.0))
                            }
                        }
                    }
                }
            }
        }
        // 4) Minéral (si données complètes et déficit / ratio hors plage)
        // CORRECTIF C1 (AUDIT 88c8325) : correction minérale DIRIGÉE par simulation.
        // L'ancien code ajoutait un minéral CALCIQUE dès que le ratio Ca:P était hors
        // [1,2 ; 2,5], y compris quand il était TROP HAUT (> 2,5) — l'ajout de calcium
        // aggravait alors le déséquilibre — et le déficit de phosphore n'était jamais
        // traité. Désormais : simulation de l'ajout de MINERAL_ALLOWANCE_KG de chaque
        // minéral candidat (Ca ET P renseignés), choix du candidat qui RÉDUIT le score
        // de déséquilibre (déficits Ca/P + pénalité de ratio) ; aucun ajout si aucun
        // candidat n'améliore (jamais de composition supposée : les alertes existantes
        // RATION_IMBALANCE / DATA_FEED_ANALYSIS prennent le relais).
        run {
            val used = q.keys.mapNotNull { id -> feeds.firstOrNull { it.id == id } }
            if (used.isNotEmpty() && used.all { it.calciumPctDm != null && it.phosphorusPctDm != null }) {
                var ca = 0.0; var p = 0.0
                q.forEach { (id, kg) ->
                    val f = feeds.first { it.id == id }
                    val d = kg * f.dryMatterPct / 100.0
                    ca += d * (f.calciumPctDm ?: 0.0) * 10.0; p += d * (f.phosphorusPctDm ?: 0.0) * 10.0
                }
                val ratio = if (p > 0.0) ca / p else null
                val unbalanced = ca < req.calciumGPerDay * 0.9 || p < req.phosphorusGPerDay * 0.9 ||
                    (ratio != null && (ratio < 1.2 || ratio > 2.5))
                if (unbalanced) {
                    val before = mineralImbalanceScore(ca, p, req)
                    val candidates = feeds.filter {
                        it.category == FeedCategory.MINERAL && it.calciumPctDm != null && it.phosphorusPctDm != null
                    }.sortedWith(compareBy({ inStockFirst(it) }, { it.name }))
                    val best = candidates.mapNotNull { m ->
                        val d = MINERAL_ALLOWANCE_KG * (m.dryMatterPct / 100.0)
                        val after = mineralImbalanceScore(
                            ca + d * m.calciumPctDm!! * 10.0,
                            p + d * m.phosphorusPctDm!! * 10.0,
                            req,
                        )
                        val gain = before - after
                        if (gain > 1e-9) m to gain else null
                    }.maxByOrNull { it.second }?.first
                    if (best != null) add(best, MINERAL_ALLOWANCE_KG)
                }
            }
        }

        // Arrondi au gramme supérieur (pattern optimiseur Nutrition).
        return q.mapValues { (_, raw) ->
            val grams = ceil(raw * 1000.0 - 1e-6)
            if (grams < 1.0) 0.0 else grams / 1000.0
        }.filterValues { it > 0.0 }
    }

    /**
     * CORRECTIF C1 — score de déséquilibre minéral (convention interne DOCUMENTÉE, pas un
     * fait scientifique) : déficits relatifs Ca et P sous 90 % du besoin + pénalité de
     * ratio hors [1,2 ; 2,5] (plage Ca:P ovins usuelle, NRC/INRA simplifié). Un ajout de
     * minéral n'est retenu que s'il RÉDUIT ce score — jamais s'il l'aggrave.
     */
    private fun mineralImbalanceScore(caG: Double, pG: Double, req: NutrientRequirements): Double {
        val caDef = max(0.0, req.calciumGPerDay * 0.9 - caG) / max(req.calciumGPerDay, 1e-9)
        val pDef = max(0.0, req.phosphorusGPerDay * 0.9 - pG) / max(req.phosphorusGPerDay, 1e-9)
        val ratio = if (pG > 0.0) caG / pG else null
        val ratioPenalty = when {
            ratio == null -> 0.0
            ratio < 1.2 -> (1.2 - ratio) / 1.2
            ratio > 2.5 -> (ratio - 2.5) / 2.5
            else -> 0.0
        }
        return caDef + pDef + ratioPenalty
    }

    private fun totalsOf(q: Map<String, Double>, feedsById: Map<String, Feedstuff>): Pair<Double, Double> {
        var dm = 0.0; var me = 0.0
        q.forEach { (id, kg) ->
            val f = feedsById[id] ?: return@forEach
            val d = kg * f.dryMatterPct / 100.0
            dm += d; me += d * f.energyMeMjPerKgDm
        }
        return dm to me
    }

    private fun mapFlag(f: RationFlag): RationIssue = when (f) {
        RationFlag.ENERGY_DEFICIT -> RationIssue.ENERGY_DEFICIT
        RationFlag.ENERGY_EXCESS -> RationIssue.ENERGY_EXCESS
        RationFlag.PROTEIN_DEFICIT -> RationIssue.PROTEIN_DEFICIT
        RationFlag.PROTEIN_EXCESS -> RationIssue.PROTEIN_EXCESS
        RationFlag.CA_P_RATIO_LOW -> RationIssue.CA_P_RATIO_LOW
        RationFlag.CA_P_RATIO_HIGH -> RationIssue.CA_P_RATIO_HIGH
        RationFlag.CALCIUM_DEFICIT -> RationIssue.CALCIUM_DEFICIT
        RationFlag.PHOSPHORUS_DEFICIT -> RationIssue.PHOSPHORUS_DEFICIT
        RationFlag.MINERAL_DATA_MISSING -> RationIssue.MINERAL_DATA_MISSING
        RationFlag.DM_INTAKE_EXCEEDED -> RationIssue.DM_INTAKE_EXCEEDED
    }

    /** Recommandations issues des rations : déséquilibre et transition (une par groupe concerné). */
    fun recommendations(input: DecisionInput, groups: List<GroupRationAdvice>): List<Recommendation> {
        val today = input.today
        val out = mutableListOf<Recommendation>()
        val deficits = setOf(
            RationIssue.ENERGY_DEFICIT, RationIssue.PROTEIN_DEFICIT, RationIssue.CALCIUM_DEFICIT,
            RationIssue.PHOSPHORUS_DEFICIT, RationIssue.CA_P_RATIO_LOW, RationIssue.CA_P_RATIO_HIGH,
            RationIssue.DM_INTAKE_EXCEEDED, RationIssue.NO_FORAGE,
        )
        groups.forEach { g ->
            if (g.issues.any { it in deficits }) {
                val sensitive = g.stage == GroupStage.LATE_GESTATION || g.stage == GroupStage.LACTATION
                out += Recommendation(
                    ActionKind.RATION_IMBALANCE, DecisionHorizon.SHORT_TERM,
                    if (sensitive) DecisionPriority.HIGH else DecisionPriority.MEDIUM, DecisionDomain.NUTRITION,
                    animalIds = g.animalIds, dueDate = today.plusDays(7), evidence = EvidenceLevel.ESTIMATED,
                    sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC, DecisionSourceIds.FAO),
                    params = mapOf(
                        "label" to g.groupKey, "count" to g.headCount.toString(),
                        "value" to ActionPlanner.fmt1(g.energyCoveragePercent ?: 0.0),
                    ),
                )
            }
            if (RationIssue.TRANSITION_NEEDED in g.issues) {
                out += Recommendation(
                    ActionKind.RATION_TRANSITION, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM,
                    DecisionDomain.NUTRITION, animalIds = g.animalIds, dueDate = today.plusDays(14),
                    evidence = EvidenceLevel.ESTABLISHED,
                    sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC, DecisionSourceIds.MERCK),
                    params = mapOf("label" to g.groupKey, "count" to g.headCount.toString(), "days" to "14"),
                )
            }
        }
        return out
    }
}