package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.HerdGenetics
import com.ovigest.core.zootech.toWeightPoint
import kotlin.math.ceil

/**
 * LOT DECISION COPILOT — stratégie d'amélioration génétique pluri-générationnelle (pur, JVM).
 *
 * Références documentées :
 *  - besoin de renouvellement = réformes ∪ brebis âgées (≥ 7 ans, seuil existant du module),
 *    plancher 15 % de l'effectif reproducteur (FAO / Massey : 15–25 %/an, valeur prudente) ;
 *  - capacité de saillie : 35 brebis/bélier adulte (Merck Vet Manual / Pugh : 25–50, prudent) ;
 *  - gain génétique/génération = différentiel de sélection × h² ; h² médians publiés
 *    (Safari et al. 2005, Livest. Prod. Sci. 92:271–289) : croissance 0,30 ; prolificité 0,10 ;
 *    poids au sevrage 0,25. Intervalle de génération 2,5 ans (troupeaux extensifs nord-africains).
 *    Projection LINÉAIRE prudente sur 3 générations — la réponse réelle décélère (Bulmer) :
 *    à réévaluer à chaque campagne, jamais présentée comme une certitude ;
 *  - affectations anti-consanguinité : HerdGenetics.matingPlan RÉUTILISÉ (solveur tabulaire
 *    de Wright, aucune duplication de logique génétique), capacité par bélier appliquée ;
 *  - rotation : même seuil de domination paternelle que ActionPlanner (60 % des agnelages
 *    récents), calculé via HerdGenetics.herdSummary (réutilisé).
 *
 * LOT COPILOT v2 : classement multicritère des béliers (sireEvaluations) + candidates de
 * renouvellement « à confirmer » (watchCandidateIds) pour les petits troupeaux.
 *
 * Échantillons minimaux : ≥ 3 sélectionnés et ≥ 5 population, sinon AUCUNE projection
 * (lacune honnête). Les brebis gestantes et candidates à la réforme sont exclues du plan.
 */
internal object BreedingStrategyPlanner {

    const val RAM_CAPACITY = 35
    const val MIN_REPLACEMENT_RATE = 0.15
    const val MIN_EWES_FOR_RATE = 10
    const val SIRE_ROTATION_SHARE = 0.60
    const val GENERATION_INTERVAL_YEARS = 2.5
    const val GENERATIONS = 3
    const val H2_GMQ = 0.30
    const val H2_PROLIFICACY = 0.10
    const val H2_WEANING_WEIGHT = 0.25
    const val MIN_SELECTED = 3
    const val MIN_POPULATION = 5
    const val MAX_ASSIGNMENTS = 40
    const val WATCH_CANDIDATE_MIN_SCORE = 55.0
    const val SIRE_KEEP_COMPONENT_MIN = 60.0

    fun plan(
        input: DecisionInput,
        alive: List<Animal>,
        evals: List<AnimalEvaluation>,
        ctx: ScoringContext,
    ): BreedingStrategy? {
        val ewes = alive.filter { it.sex == Sex.FEMALE && it.category == AnimalCategory.BREEDING_EWE }
        val rams = alive.filter { it.sex == Sex.MALE && it.category == AnimalCategory.RAM && it.id !in ctx.activeQuarantineIds }
        if (ewes.isEmpty() && rams.isEmpty()) return null
        val today = input.today
        val evalById = evals.associateBy { it.animalId }
        val eweIds = ewes.map { it.id }.toSet()

        // ---- Renouvellement ----
        val agedIds = ewes.filter { (evalById[it.id]?.ageDays ?: -1) >= AnimalScoring.AGED_EWE_DAYS }.map { it.id }.toSet()
        val cullIds = ewes.filter { evalById[it.id]?.classification == AnimalClass.SELL_OR_CULL }.map { it.id }.toSet()
        val exitIds = agedIds + cullIds
        val candidates = evals
            .filter { it.category == AnimalCategory.EWE_LAMB && it.classification == AnimalClass.KEEP }
            .sortedByDescending { it.globalScore ?: 0.0 }
            .map { it.animalId }
        val floor = if (ewes.size >= MIN_EWES_FOR_RATE) ceil(ewes.size * MIN_REPLACEMENT_RATE).toInt() else 0
        val need = if (ewes.isNotEmpty()) maxOf(exitIds.size, floor) else null
        val replacement = ReplacementPlan(
            eweCount = ewes.size, agedEweCount = agedIds.size, cullCandidateCount = cullIds.size,
            replacementNeed = need, candidateIds = candidates,
            deficit = need?.let { (it - candidates.size).coerceAtLeast(0) },
            surplus = need?.let { (candidates.size - it).coerceAtLeast(0) },
            evidence = if (need != null) EvidenceLevel.ESTIMATED else EvidenceLevel.INSUFFICIENT,
        )

        // ---- Brebis ouvertes (ni gestantes, ni réformables) ----
        val pregnantIds = ewes.filter { ewe ->
            if (ewe.physiologicalStatus == PhysiologicalStatus.PREGNANT) return@filter true
            val latest = ctx.pregnancyChecksByAnimal[ewe.id].orEmpty().maxByOrNull { it.checkDate } ?: return@filter false
            val kindledAfter = ctx.kindlingsByMother[ewe.id].orEmpty().any { !it.kindlingDate.isBefore(latest.checkDate) }
            !kindledAfter &&
                latest.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) &&
                (latest.expectedKindlingDate == null || !latest.expectedKindlingDate!!.isBefore(today))
        }.map { it.id }.toSet()
        val openEweIds = ewes.filter { it.id !in pregnantIds && it.id !in exitIds }.map { it.id }

        // ---- Accouplements (HerdGenetics réutilisé, capacité par bélier) ----
        val matingPlan = HerdGenetics.matingPlan(openEweIds, rams.map { it.id }, ctx.pedigreeMap, capacityPerRam = RAM_CAPACITY)
        val assignments = matingPlan.entries.take(MAX_ASSIGNMENTS).map {
            MatingAssignment(it.eweId, it.sireId, it.offspringInbreeding?.times(100.0), it.level.name.lowercase())
        }
        val summary = HerdGenetics.herdSummary(ctx.pedigreeMap, alive.map { it.id }.toSet())
        val topShare = summary.sireUsage.maxOfOrNull { it.share }
        val capacityNeeded = if (openEweIds.isNotEmpty()) ceil(openEweIds.size.toDouble() / RAM_CAPACITY).toInt() else null

        // ---- Progrès génétique attendu ----
        val gains = listOfNotNull(
            gmqGain(evals, candidates, ctx),
            prolificacyGain(eweIds, evals, ctx),
            weaningWeightGain(eweIds, evals, ctx),
        )

        // ---- COPILOT v2 : classement multicritère des béliers + candidates « à confirmer » ----
        val usageBySire = summary.sireUsage.associateBy { it.sireId }
        val sireEvals = rams.mapNotNull { ram ->
            val e = evalById[ram.id] ?: return@mapNotNull null
            val matingIds = ctx.matings.filter { it.ramId == ram.id }.map { it.id }.toSet()
            val ramChecks = ctx.pregnancyChecks.filter { it.matingId in matingIds }
            val pos = ramChecks.count { it.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) }
            val neg = ramChecks.count { it.result == PregnancyResult.NEGATIVE }
            val children = ctx.offspringIds[ram.id].orEmpty()
            val childGmq = children.mapNotNull { id ->
                val w = ctx.weighingsByAnimal[id].orEmpty()
                if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).recentGmqKgPerDay else null
            }
            val mateF = openEweIds.mapNotNull { eweId ->
                val entry = matingPlan.entries.firstOrNull { it.eweId == eweId && it.sireId == ram.id }
                entry?.offspringInbreeding
            }
            val growthScore = e.components.firstOrNull { it.key == "growth" }?.score
            val healthScore = e.components.firstOrNull { it.key == "health" }?.score
            val usage = usageBySire[ram.id]?.share?.times(100.0)
            val key = when {
                usage != null && usage > SIRE_ROTATION_SHARE * 100.0 -> "sire_rotate"
                growthScore != null && healthScore != null &&
                    growthScore >= SIRE_KEEP_COMPONENT_MIN && healthScore >= SIRE_KEEP_COMPONENT_MIN &&
                    (e.globalScore ?: 0.0) >= AnimalScoring.KEEP_THRESHOLD -> "sire_keep"
                else -> "sire_watch"
            }
            SireEvaluation(
                ramId = ram.id, code = e.code, ageDays = e.ageDays, globalScore = e.globalScore,
                fertilityPercent = if (pos + neg > 0) pos.toDouble() / (pos + neg) * 100.0 else null,
                fertilitySample = pos + neg,
                offspringCount = children.size,
                offspringMeanGmqKgPerDay = childGmq.takeIf { it.isNotEmpty() }?.average(),
                herdMedianGmqKgPerDay = ctx.herdMedianGmq,
                meanMateInbreedingPercent = mateF.takeIf { it.isNotEmpty() }?.average()?.times(100.0),
                usageSharePercent = usage,
                recommendationKey = key,
                dataGapKeys = buildList {
                    if (pos + neg < 5) add("gap_sire_fertility")
                    if (childGmq.isEmpty()) add("gap_growth")
                },
                evidence = EvidenceLevel.ESTIMATED,
            )
        }.sortedWith(compareByDescending<SireEvaluation> { it.globalScore ?: -1.0 }.thenBy { it.code })

        val watchCandidates = evals
            .filter {
                it.category == AnimalCategory.EWE_LAMB && it.classification == AnimalClass.WATCH &&
                    (it.globalScore ?: 0.0) >= WATCH_CANDIDATE_MIN_SCORE
            }
            .sortedByDescending { it.globalScore ?: 0.0 }
            .take(10)
            .map { it.animalId }

        val gaps = buildList {
            if (rams.isEmpty() && openEweIds.isNotEmpty()) add("gap_ram")
            if (capacityNeeded != null && rams.size < capacityNeeded) add("gap_ram_capacity")
            if (need != null && need > 0 && candidates.isEmpty()) add("gap_replacement_candidates")
            if ((summary.knownSireShare ?: 0.0) < 0.5) add("herd_gap_pedigree")
        }
        return BreedingStrategy(
            replacement = replacement, gains = gains, assignments = assignments,
            unassignedEweIds = matingPlan.unassignedEweIds,
            meanOffspringInbreedingPercent = matingPlan.averageOffspringInbreeding?.times(100.0),
            activeRamCount = rams.size, openEweCount = openEweIds.size,
            ramCapacityNeeded = capacityNeeded, ramCapacityPerRam = RAM_CAPACITY,
            sireRotationDue = topShare != null && topShare > SIRE_ROTATION_SHARE,
            topSireSharePercent = topShare?.times(100.0),
            sireEvaluations = sireEvals,
            watchCandidateIds = watchCandidates,
            dataGapKeys = gaps.distinct(), evidence = EvidenceLevel.ESTIMATED,
        )
    }

    private fun gmqGain(evals: List<AnimalEvaluation>, candidateIds: List<String>, ctx: ScoringContext): GeneticGainProjection? {
        val youngIds = evals.filter { it.ageDays != null && it.ageDays!! < 365 }.map { it.animalId }.toSet()
        fun gmqOf(id: String): Double? {
            val w = ctx.weighingsByAnimal[id].orEmpty()
            if (w.size < 2) return null
            val s = GrowthMetrics.summarize(w.map { it.toWeightPoint() })
            return s.recentGmqKgPerDay ?: s.overallGmqKgPerDay
        }
        val population = youngIds.mapNotNull { gmqOf(it) }
        val selected = candidateIds.filter { it in youngIds }.mapNotNull { gmqOf(it) }
        return projection("gmq", "kg_day", selected, population, H2_GMQ)
    }

    private fun prolificacyGain(eweIds: Set<String>, evals: List<AnimalEvaluation>, ctx: ScoringContext): GeneticGainProjection? {
        fun prolOf(id: String): Double? {
            val ks = ctx.kindlingsByMother[id].orEmpty()
            if (ks.isEmpty()) return null
            val born = ks.sumOf { it.bornAliveCount }
            return if (born > 0) born.toDouble() / ks.size else null
        }
        val population = eweIds.mapNotNull { prolOf(it) }
        val selectedIds = evals.filter { it.animalId in eweIds && it.classification == AnimalClass.KEEP }.map { it.animalId }
        val selected = selectedIds.mapNotNull { prolOf(it) }
        return projection("prolificacy", "lamb_per_ewe", selected, population, H2_PROLIFICACY)
    }

    private fun weaningWeightGain(eweIds: Set<String>, evals: List<AnimalEvaluation>, ctx: ScoringContext): GeneticGainProjection? {
        fun weightsOf(id: String): List<Double> =
            ctx.kindlingsByMother[id].orEmpty().flatMap { k -> ctx.lambsByKindling[k.id].orEmpty() }
                .mapNotNull { it.weaningWeightKg }.filter { it > 0.0 }
        val population = eweIds.flatMap { weightsOf(it) }
        val selectedIds = evals.filter { it.animalId in eweIds && it.classification == AnimalClass.KEEP }.map { it.animalId }
        val selected = selectedIds.flatMap { weightsOf(it) }
        if (selected.size < MIN_POPULATION) return null
        return projection("weaning_weight", "kg", selected, population, H2_WEANING_WEIGHT)
    }

    private fun projection(
        traitKey: String,
        unitKey: String,
        selected: List<Double>,
        population: List<Double>,
        h2: Double,
    ): GeneticGainProjection? {
        if (selected.size < MIN_SELECTED || population.size < MIN_POPULATION) return null
        val selMean = selected.average()
        val popMean = population.average()
        val differential = selMean - popMean
        val gain = differential * h2
        return GeneticGainProjection(
            traitKey = traitKey, unitKey = unitKey,
            selectedMean = selMean, populationMean = popMean,
            selectionDifferential = differential, heritability = h2,
            gainPerGeneration = gain, generations = GENERATIONS,
            generationIntervalYears = GENERATION_INTERVAL_YEARS,
            projectedGain = gain * GENERATIONS,
            sampleSize = selected.size, evidence = EvidenceLevel.ESTIMATED,
        )
    }
}