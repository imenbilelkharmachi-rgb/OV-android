package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.zootech.BcsStatus
import com.ovigest.core.zootech.BodyConditionMetrics
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.ProductionMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Évaluation multicritère individuelle — fonctions PURES.
 *
 * Nouveautés vs version dddb10c :
 *  - composante NEC (réserves corporelles) stade-dépendante (BodyConditionMetrics réutilisé) ;
 *  - composante lait pour brebis laitières (milkEnabled) ;
 *  - ancrage racial nord-africain (BreedReference) quand aucun GrowthTarget ;
 *  - régression bayésienne de la fertilité vers la moyenne du troupeau (faible héritabilité) ;
 *  - qualité maternelle enrichie du GMQ pré-sevrage des agneaux (proxy lait) ;
 *  - économie individuelle = transactions − coût aliment attribué par tête ;
 *  - garde-fou réforme : délai d'attente viande actif BLOQUANT + exclusion du couple
 *    énergétique {croissance, NEC} comme unique paire de signaux.
 */
internal object AnimalScoring {

    const val KEEP_THRESHOLD = 70.0
    const val CULL_THRESHOLD = 45.0
    const val MIN_COVERAGE = 0.60
    const val MIN_CULL_AGE_DAYS = 365
    const val AGED_EWE_DAYS = 7 * 365
    const val RECURRENT_TREATMENTS = 3
    const val HIGH_EPG = 500
    const val HIGH_FAMACHA = 4
    const val CHRONIC_BCS_MAX = 2.0
    const val CHRONIC_BCS_SPAN_DAYS = 60L

    private val youngCategories = setOf(
        AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING,
        AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB,
    )

    private fun weightsFor(animal: Animal, dairy: Boolean): Map<String, Double> = when {
        dairy -> mapOf(
            "repro" to 0.25, "maternal" to 0.10, "growth" to 0.05, "health" to 0.12,
            "genetics" to 0.12, "economics" to 0.08, "bcs" to 0.08, "milk" to 0.20,
        )
        animal.category == AnimalCategory.BREEDING_EWE ||
            (animal.sex == Sex.FEMALE && animal.category !in youngCategories) ->
            mapOf("repro" to 0.30, "maternal" to 0.15, "growth" to 0.08, "health" to 0.12, "genetics" to 0.15, "economics" to 0.10, "bcs" to 0.10)
        animal.category == AnimalCategory.RAM ||
            (animal.sex == Sex.MALE && animal.category !in youngCategories) ->
            mapOf("fertility" to 0.20, "growth" to 0.22, "health" to 0.18, "genetics" to 0.25, "economics" to 0.07, "bcs" to 0.08)
        animal.category == AnimalCategory.EWE_LAMB ->
            mapOf("growth" to 0.32, "genetics" to 0.24, "health" to 0.18, "dam" to 0.18, "bcs" to 0.08)
        animal.category == AnimalCategory.RAM_LAMB ->
            mapOf("growth" to 0.38, "genetics" to 0.28, "health" to 0.26, "bcs" to 0.08)
        else -> mapOf("growth" to 0.50, "health" to 0.25, "economics" to 0.15, "bcs" to 0.10)
    }

    fun evaluate(animal: Animal, ctx: ScoringContext): AnimalEvaluation {
        val today = ctx.today
        val ageDays = animal.birthDate?.let { FlockMetrics.ageDays(it, today).valueOrNull() }
        val flags = mutableSetOf<AnimalFlag>()
        val gaps = mutableListOf<String>()
        val signals = mutableSetOf<NegativeSignal>()

        val weighings = ctx.weighingsByAnimal[animal.id].orEmpty()
        val summary = GrowthMetrics.summarize(weighings.map { it.toWeightPoint() })
        val gmq = summary.recentGmqKgPerDay ?: summary.overallGmqKgPerDay
        val recentGmq = summary.recentGmqKgPerDay
        if (recentGmq != null && recentGmq < 0.0) flags += AnimalFlag.WEIGHT_LOSS

        val dairy = ctx.milkEnabled && animal.sex == Sex.FEMALE && ctx.milkByAnimal[animal.id]?.isNotEmpty() == true

        // ---- Croissance ----
        val growth = growthComponent(animal, ageDays, gmq, weighings.size, ctx)
        if (growth.score == null) gaps += growth.gapKey ?: "gap_growth"
        if (gmq != null && gmq <= 0.05 && weighings.size >= 3 &&
            spanDays(weighings.map { it.weighingDate }) >= 60 &&
            weighings.all { it.kind == WeightKind.MEASURED }
        ) signals += NegativeSignal.CHRONIC_LOW_GROWTH

        // ---- Reproduction / maternelles ----
        val repro = reproComponent(animal, ctx)
        val maternal = maternalComponent(animal, ctx)
        if (repro.weightKey != null && repro.score == null) gaps += repro.gapKey ?: "gap_repro"
        if (maternal.weightKey != null && maternal.score == null) gaps += maternal.gapKey ?: "gap_maternal"
        if (repro.fertility != null && repro.exposedCycles >= 2 && repro.fertility <= 0.34) {
            signals += NegativeSignal.INFERTILITY_CONFIRMED
        }
        if (maternal.kindlings >= 2 && maternal.survival != null && maternal.survival <= 0.50) {
            signals += NegativeSignal.LOW_MATERNAL_PERFORMANCE
        }

        // ---- Fertilité bélier ----
        val fertility = sireFertilityComponent(animal, ctx)
        if (fertility.weightKey != null && fertility.score == null) gaps += fertility.gapKey ?: "gap_sire_fertility"

        // ---- Santé ----
        val health = healthComponent(animal, ctx, flags)
        if (health.score == null) gaps += health.gapKey ?: "gap_health"
        val treatments12mo = ctx.treatmentsByAnimal[animal.id].orEmpty()
            .count { !it.startDate.isBefore(today.minusDays(365)) }
        val diagnosisCounts = ctx.recordsByAnimal[animal.id].orEmpty()
            .filter { !it.recordDate.isBefore(today.minusDays(365)) && !it.diagnosis.isNullOrBlank() }
            .groupingBy { it.diagnosis!!.trim().lowercase() }.eachCount()
        if (treatments12mo >= RECURRENT_TREATMENTS || diagnosisCounts.values.any { it >= RECURRENT_TREATMENTS }) {
            signals += NegativeSignal.RECURRENT_DISEASE
        }

        // ---- Génétique ----
        val f = ctx.inbreeding[animal.id]
        val genetics = geneticsComponent(animal, f, ctx)
        if (genetics.score == null) gaps += genetics.gapKey ?: "gap_genetics"
        if (f != null && f > 0.125) flags += AnimalFlag.HIGH_INBREEDING

        // ---- Économie individuelle (transactions − aliment attribué) ----
        val economics = economicsComponent(animal, ctx)
        if (economics.weightKey != null && economics.score == null) gaps += economics.gapKey ?: "gap_economics"
        if (economics.net != null && economics.net < 0.0) signals += NegativeSignal.NEGATIVE_ANIMAL_MARGIN

        // ---- NEC (réserves corporelles) ----
        val bcs = bcsComponent(animal, ctx, flags)
        if (bcs.weightKey != null && bcs.score == null) gaps += bcs.gapKey ?: "gap_bcs"
        val orderedBcs = BodyConditionMetrics.orderedScores(ctx.bcsByAnimal[animal.id].orEmpty())
        val latestBcsScore = orderedBcs.lastOrNull()?.score
        val firstBcsScore = orderedBcs.firstOrNull()?.score
        if (latestBcsScore != null && firstBcsScore != null && orderedBcs.size >= 2 &&
            latestBcsScore <= CHRONIC_BCS_MAX && firstBcsScore <= CHRONIC_BCS_MAX &&
            spanDays(orderedBcs.map { it.scoreDate }) >= CHRONIC_BCS_SPAN_DAYS
        ) signals += NegativeSignal.CHRONIC_LOW_BCS

        // ---- Lait ----
        val milk = milkComponent(animal, ctx, flags, dairy)
        if (milk.weightKey != null && milk.score == null) gaps += milk.gapKey ?: "gap_milk"

        // ---- Mère (agnelles) ----
        val dam = damComponent(animal, ctx)
        if (dam.weightKey != null && dam.score == null) gaps += dam.gapKey ?: "gap_dam"

        // ---- Assemblage pondéré + couverture + fiabilité ----
        val weights = weightsFor(animal, dairy)
        val byKey = listOf(growth, repro, maternal, fertility, health, genetics, economics, bcs, milk, dam)
            .filter { it.weightKey != null }
            .associateBy { it.weightKey!! }
        val components = weights.map { (key, w) ->
            val c = byKey[key]
            ScoreComponent(
                key = key,
                score = c?.score,
                weight = w,
                evidence = c?.evidence ?: EvidenceLevel.INSUFFICIENT,
                gapKey = if (c?.score == null) c?.gapKey ?: "gap_$key" else null,
                reliability = c?.reliability ?: 0.0,
            )
        }
        val available = components.filter { it.score != null }
        val totalWeight = components.sumOf { it.weight }
        val coveredWeight = available.sumOf { it.weight }
        val coverage = if (totalWeight > 0) coveredWeight / totalWeight else 0.0
        val global = if (coveredWeight > 0) available.sumOf { it.score!! * it.weight } / coveredWeight else null
        val reliability = if (coveredWeight > 0) available.sumOf { it.reliability * it.weight } / coveredWeight else 0.0

        // ---- Drapeaux de contexte ----
        if (ageDays != null && ageDays >= AGED_EWE_DAYS && animal.sex == Sex.FEMALE) flags += AnimalFlag.AGED
        val isYoung = ageDays != null && ageDays < MIN_CULL_AGE_DAYS
        if (isYoung && animal.category !in setOf(AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING)) {
            flags += AnimalFlag.YOUNG_UNPROVEN
        }
        val lastCheckResult = ctx.pregnancyChecksByAnimal[animal.id].orEmpty().lastOrNull()?.result
        val pregnant = animal.physiologicalStatus == PhysiologicalStatus.PREGNANT ||
            lastCheckResult in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE)
        if (pregnant) flags += AnimalFlag.PREGNANT
        val nursing = animal.physiologicalStatus == PhysiologicalStatus.LACTATING && ctx.dependentLambs[animal.id] == true
        if (nursing) flags += AnimalFlag.NURSING
        if (animal.id in ctx.activeQuarantineIds) flags += AnimalFlag.ACTIVE_QUARANTINE
        if (animal.id in ctx.activeWithdrawalIds) flags += AnimalFlag.ACTIVE_WITHDRAWAL

        if (ageDays != null && ageDays >= AGED_EWE_DAYS && animal.sex == Sex.FEMALE &&
            ((repro.score != null && repro.score < 45.0) || (health.score != null && health.score < 40.0))
        ) signals += NegativeSignal.AGED_WITH_DECLINE

        // ---- Classement avec garde-fous ABSOLUS ----
        // Le couple énergétique {croissance faible, NEC basse} ne suffit PAS à lui seul (corrélation).
        val energyPairOnly = signals.size == 2 &&
            signals == setOf(NegativeSignal.CHRONIC_LOW_GROWTH, NegativeSignal.CHRONIC_LOW_BCS)
        val cullEligible = global != null && global < CULL_THRESHOLD &&
            coverage >= MIN_COVERAGE && signals.size >= 2 && !energyPairOnly &&
            !isYoung && ageDays != null && !pregnant && !nursing &&
            animal.id !in ctx.activeQuarantineIds &&
            animal.id !in ctx.activeWithdrawalIds // sécurité alimentaire : jamais vendre sous délai d'attente
        val classification = when {
            cullEligible -> AnimalClass.SELL_OR_CULL
            global != null && global >= KEEP_THRESHOLD && coverage >= MIN_COVERAGE && signals.size < 2 -> AnimalClass.KEEP
            else -> AnimalClass.WATCH
        }
        if (global == null) gaps += "gap_no_score"
        gaps += "gap_conformation"

        return AnimalEvaluation(
            animalId = animal.id,
            code = animal.internalCode,
            earTag = animal.earTag,
            sex = animal.sex,
            category = animal.category,
            breedName = ctx.breedNames[animal.breedId],
            ageDays = ageDays,
            lotId = animal.lotId,
            components = components,
            globalScore = global?.let { (it * 10).roundToInt() / 10.0 },
            coverage = coverage,
            classification = classification,
            negativeSignals = signals,
            flags = flags,
            dataGapKeys = gaps.distinct(),
            inbreedingPercent = f?.let { it * 100.0 },
            bcs = latestBcsScore,
            bcsStatusKey = bcs.statusKey,
            milkLitersPerDay = milk.litersPerDay,
            reliability = (reliability * 100).roundToInt() / 100.0,
        )
    }

    // ---------- Composantes ----------

    internal data class Component(
        val weightKey: String?, val score: Double?, val evidence: EvidenceLevel,
        val gapKey: String? = null,
        val fertility: Double? = null, val exposedCycles: Int = 0,
        val kindlings: Int = 0, val survival: Double? = null, val net: Double? = null,
        val reliability: Double = 1.0,
        val statusKey: String? = null, val litersPerDay: Double? = null,
    )

    private fun spanDays(dates: List<LocalDate>): Long =
        if (dates.size < 2) 0 else ChronoUnit.DAYS.between(dates.min(), dates.max())

    private fun growthComponent(a: Animal, ageDays: Int?, gmq: Double?, n: Int, ctx: ScoringContext): Component {
        if (gmq == null || n < 2) return Component("growth", null, EvidenceLevel.INSUFFICIENT, "gap_growth")
        val target = ctx.growthTargets.firstOrNull { t ->
            (t.breedId == null || t.breedId == a.breedId) &&
                (t.sex == null || t.sex == a.sex) &&
                ageDays != null && abs(t.ageDays - ageDays) <= 45
        }
        val score: Double
        val evidence: EvidenceLevel
        if (target != null && ageDays != null && ageDays > 0) {
            val expectedGmq = target.targetWeightKg / ageDays
            score = if (expectedGmq > 0) (gmq / expectedGmq * 70.0).coerceIn(0.0, 100.0) else BreedReference.anchor(gmq, BreedReference.expectedGmq(BreedReference.generic, ageDays))
            evidence = EvidenceLevel.ESTABLISHED
        } else {
            val profile = BreedReference.match(ctx.breedNames[a.breedId]) ?: BreedReference.generic
            score = BreedReference.anchor(gmq, BreedReference.expectedGmq(profile, ageDays))
            evidence = EvidenceLevel.ESTIMATED
        }
        return Component("growth", score, evidence, reliability = (n.toDouble() / 3.0).coerceAtMost(1.0))
    }

    private fun reproComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.FEMALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val cycles = ctx.eweCycles[a.id]
        val kindlings = ctx.kindlingsByMother[a.id].orEmpty()
        if ((cycles == null || cycles.exposed == 0) && kindlings.isEmpty()) {
            return Component("repro", null, EvidenceLevel.INSUFFICIENT, "gap_repro")
        }
        val parts = mutableListOf<Pair<Double, Double>>()
        var fertility: Double? = null
        var reliability = 1.0
        if (cycles != null && cycles.exposed > 0) {
            val raw = cycles.lambed.toDouble() / cycles.exposed
            fertility = raw
            // Régression bayésienne (prior = fertilité troupeau, k = 2) si petit échantillon.
            val prior = ctx.herdFertilityPrior
            val displayed = if (prior != null && cycles.exposed < 3) {
                (cycles.lambed + 2.0 * prior) / (cycles.exposed + 2.0)
            } else raw
            parts += (displayed * 100.0).coerceIn(0.0, 100.0) to 0.5
            reliability = (cycles.exposed.toDouble() / 3.0).coerceAtMost(1.0)
            if (!cycles.fromCampaigns) reliability *= 0.8
        }
        if (kindlings.isNotEmpty()) {
            val prol = ReproductionMetrics.prolificacy(kindlings.sumOf { it.bornAliveCount }, kindlings.size).valueOrNull()
            if (prol != null) {
                val s = when {
                    prol >= 1.8 -> 100.0
                    prol >= 1.4 -> lerp(prol, 1.4, 1.8, 80.0, 100.0)
                    prol >= 1.0 -> lerp(prol, 1.0, 1.4, 60.0, 80.0)
                    prol >= 0.8 -> lerp(prol, 0.8, 1.0, 30.0, 60.0)
                    else -> 20.0
                }
                parts += s to 0.3
            }
            val interval = ReproductionMetrics.meanLambingIntervalDays(kindlings.map { it.kindlingDate }).valueOrNull()
            if (interval != null) {
                val s = when {
                    interval <= 260 -> 90.0
                    interval <= 300 -> lerp(interval, 260.0, 300.0, 90.0, 70.0)
                    interval <= 365 -> lerp(interval, 300.0, 365.0, 70.0, 50.0)
                    else -> 20.0
                }
                parts += s to 0.2
            }
        }
        if (parts.isEmpty()) return Component("repro", null, EvidenceLevel.INSUFFICIENT, "gap_repro")
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        val evidence = if (cycles?.fromCampaigns == true && cycles.exposed >= 3) EvidenceLevel.ESTABLISHED else EvidenceLevel.ESTIMATED
        return Component("repro", score, evidence, fertility = fertility, exposedCycles = cycles?.exposed ?: 0, reliability = reliability)
    }

    private fun maternalComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.FEMALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val kindlings = ctx.kindlingsByMother[a.id].orEmpty()
        if (kindlings.isEmpty()) return Component("maternal", null, EvidenceLevel.INSUFFICIENT, "gap_maternal")
        val born = kindlings.sumOf { it.bornAliveCount }
        if (born == 0) return Component("maternal", null, EvidenceLevel.INSUFFICIENT, "gap_maternal")
        val lambs = kindlings.flatMap { ctx.lambsByKindling[it.id].orEmpty() }.filter { it.outcome == LambOutcome.LIVE }
        val survived = lambs.count { l ->
            l.weaningDate != null ||
                (l.deathDate == null && ctx.kindlingDates[l.kindlingId]?.let { !ctx.today.isBefore(it.plusDays(90)) } == true)
        }
        val survival = survived.toDouble() / born
        val parts = mutableListOf((survival * 100.0).coerceIn(0.0, 100.0) to 0.5)
        val weaningWeights = lambs.mapNotNull { it.weaningWeightKg }
        if (weaningWeights.isNotEmpty()) {
            val mean = weaningWeights.average()
            val s = when {
                mean >= 20.0 -> 95.0
                mean >= 16.0 -> lerp(mean, 16.0, 20.0, 70.0, 95.0)
                mean >= 12.0 -> lerp(mean, 12.0, 16.0, 45.0, 70.0)
                else -> 30.0
            }
            parts += s to 0.3
        }
        // Proxy laitier : GMQ pré-sevrage des agneaux vs médiane troupeau.
        val lambGmq = lambs.mapNotNull { l ->
            val aid = l.animalId ?: return@mapNotNull null
            val w = ctx.weighingsByAnimal[aid].orEmpty()
            if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).overallGmqKgPerDay else null
        }
        val herdLamb = ctx.herdMedianLambGmq
        if (lambGmq.size >= 2 && herdLamb != null && herdLamb > 0) {
            parts += (50.0 * (lambGmq.average() / herdLamb)).coerceIn(0.0, 100.0) to 0.2
        }
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        return Component("maternal", score, EvidenceLevel.ESTABLISHED,
            kindlings = kindlings.size, survival = survival,
            reliability = (kindlings.size.toDouble() / 2.0).coerceAtMost(1.0))
    }

    private fun sireFertilityComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.MALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val matingIds = ctx.matings.filter { it.ramId == a.id }.map { it.id }.toSet()
        val checks = ctx.pregnancyChecks.filter { it.matingId in matingIds }
        val pos = checks.count { it.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) }
        val neg = checks.count { it.result == PregnancyResult.NEGATIVE }
        if (pos + neg < 5) return Component("fertility", null, EvidenceLevel.INSUFFICIENT, "gap_sire_fertility")
        return Component("fertility", pos.toDouble() / (pos + neg) * 100.0, EvidenceLevel.ESTABLISHED,
            reliability = ((pos + neg).toDouble() / 10.0).coerceAtMost(1.0))
    }

    private fun healthComponent(a: Animal, ctx: ScoringContext, flags: MutableSet<AnimalFlag>): Component {
        val treatments = ctx.treatmentsByAnimal[a.id].orEmpty()
        val records = ctx.recordsByAnimal[a.id].orEmpty()
        val copro = ctx.coprologyByAnimal[a.id].orEmpty()
        if (treatments.isEmpty() && records.isEmpty() && copro.isEmpty()) {
            flags += AnimalFlag.NO_HEALTH_RECORDS
            return Component("health", null, EvidenceLevel.INSUFFICIENT, "gap_health")
        }
        var score = 100.0
        val recent = treatments.count { !it.startDate.isBefore(ctx.today.minusDays(365)) }
        score -= (recent * 15.0).coerceAtMost(60.0)
        val diag = records.filter { !it.recordDate.isBefore(ctx.today.minusDays(365)) && !it.diagnosis.isNullOrBlank() }
            .groupingBy { it.diagnosis!!.trim().lowercase() }.eachCount()
        if (diag.values.any { it >= 2 }) score -= 20.0
        val lastCopro = copro.maxByOrNull { it.testDate }
        val epg = lastCopro?.epg
        if (epg != null && epg >= HIGH_EPG) score -= 15.0
        val famacha = lastCopro?.famachaScore
        if (famacha != null && famacha >= HIGH_FAMACHA) score -= 10.0
        if (a.id in ctx.activeQuarantineIds) score -= 10.0
        return Component("health", score.coerceIn(0.0, 100.0), EvidenceLevel.ESTABLISHED)
    }

    private fun geneticsComponent(a: Animal, f: Double?, ctx: ScoringContext): Component {
        val link = ctx.pedigreeById[a.id]
        val pedigreeKnown = link != null && (link.motherId != null || link.fatherId != null)
        if (f == null && !pedigreeKnown) return Component("genetics", null, EvidenceLevel.INSUFFICIENT, "gap_genetics")
        val parts = mutableListOf<Pair<Double, Double>>()
        if (f != null) parts += (100.0 - (f / 0.25 * 100.0)).coerceIn(0.0, 100.0) to 0.6
        val offspring = ctx.offspringIds[a.id].orEmpty()
        val offspringGmq = offspring.mapNotNull { id ->
            val w = ctx.weighingsByAnimal[id].orEmpty()
            if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).recentGmqKgPerDay else null
        }
        val herdMedian = ctx.herdMedianGmq
        if (offspringGmq.size >= 3 && herdMedian != null && herdMedian > 0) {
            parts += (50.0 * (offspringGmq.average() / herdMedian)).coerceIn(0.0, 100.0) to 0.4
        }
        if (parts.isEmpty()) return Component("genetics", null, EvidenceLevel.INSUFFICIENT, "gap_genetics")
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        return Component("genetics", score, EvidenceLevel.ESTABLISHED, reliability = if (f != null) 1.0 else 0.7)
    }

    private fun economicsComponent(a: Animal, ctx: ScoringContext): Component {
        val tx = ctx.transactionsByAnimal[a.id].orEmpty()
            .filter { !it.transactionDate.isBefore(ctx.today.minusDays(365)) }
        val feedCost = ctx.feedCostByAnimal[a.id] ?: 0.0
        if (tx.isEmpty() && feedCost <= 0.0) return Component("economics", null, EvidenceLevel.INSUFFICIENT, "gap_economics")
        val txNet = tx.sumOf { if (it.type == TransactionType.INCOME) it.amount else -it.amount }
        val net = txNet - feedCost
        val scale = ctx.herdMedianAbsNet ?: 1.0
        val score = (50.0 + 50.0 * (net / (scale + 1e-9))).coerceIn(0.0, 100.0)
        return Component("economics", score, EvidenceLevel.ESTIMATED, net = net, reliability = 0.6)
    }

    private fun bcsComponent(a: Animal, ctx: ScoringContext, flags: MutableSet<AnimalFlag>): Component {
        val scores = ctx.bcsByAnimal[a.id].orEmpty()
        if (scores.isEmpty()) return Component("bcs", null, EvidenceLevel.INSUFFICIENT, "gap_bcs")
        val snap = BodyConditionMetrics.animalSnapshot(a, scores, ctx.today, a.id in ctx.lateGestationIds)
        val latest = snap.latest ?: return Component("bcs", null, EvidenceLevel.INSUFFICIENT, "gap_bcs")
        val assessment = snap.assessment
        val status = assessment?.status
        val dev = assessment?.deviation
        val score = when (status) {
            BcsStatus.IN_BAND -> 100.0
            BcsStatus.BELOW -> if (dev != null) (100.0 + 60.0 * dev).coerceIn(0.0, 100.0) else 70.0
            BcsStatus.ABOVE -> if (dev != null) (100.0 - 30.0 * dev).coerceIn(0.0, 100.0) else 70.0
            else -> 70.0
        }
        if (status == BcsStatus.BELOW) flags += AnimalFlag.LOW_BCS
        if (status == BcsStatus.ABOVE) flags += AnimalFlag.HIGH_BCS
        if (snap.stale) flags += AnimalFlag.BCS_STALE
        val statusKey = when (status) {
            BcsStatus.BELOW -> "bcs_below"
            BcsStatus.ABOVE -> "bcs_above"
            BcsStatus.IN_BAND -> "bcs_in"
            else -> "bcs_unknown"
        }
        return Component("bcs", score, if (snap.stale) EvidenceLevel.ESTIMATED else EvidenceLevel.ESTABLISHED,
            reliability = if (snap.stale) 0.6 else 1.0, statusKey = statusKey)
    }

    private fun milkComponent(a: Animal, ctx: ScoringContext, flags: MutableSet<AnimalFlag>, dairy: Boolean): Component {
        if (!dairy) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val records = ctx.milkByAnimal[a.id].orEmpty().filter { !it.recordDate.isBefore(ctx.today.minusDays(60)) }
        if (records.isEmpty()) return Component("milk", null, EvidenceLevel.INSUFFICIENT, "gap_milk")
        val mean = ProductionMetrics.summarizeMilk(records)?.averagePerRecordedDayLiters
            ?: return Component("milk", null, EvidenceLevel.INSUFFICIENT, "gap_milk")
        val herd = ctx.herdMedianMilk
        val score = if (herd != null && herd > 0) (50.0 * (mean / herd)).coerceIn(0.0, 100.0) else 70.0
        // Tendance : chute > 25 % entre les 7 derniers jours et les 30 précédents.
        val recent = records.filter { !it.recordDate.isBefore(ctx.today.minusDays(7)) }
        val previous = records.filter { it.recordDate.isBefore(ctx.today.minusDays(7)) }
        val rMean = ProductionMetrics.summarizeMilk(recent)?.averagePerRecordedDayLiters
        val pMean = ProductionMetrics.summarizeMilk(previous)?.averagePerRecordedDayLiters
        if (rMean != null && pMean != null && pMean > 0 && rMean < 0.75 * pMean) flags += AnimalFlag.LOW_MILK
        return Component("milk", score, EvidenceLevel.ESTIMATED, reliability = 0.7, litersPerDay = mean)
    }

    private fun damComponent(a: Animal, ctx: ScoringContext): Component {
        val motherId = a.motherId ?: return Component("dam", null, EvidenceLevel.INSUFFICIENT, "gap_dam")
        val damEval = ctx.damScores[motherId] ?: return Component("dam", null, EvidenceLevel.INSUFFICIENT, "gap_dam")
        return Component("dam", damEval, EvidenceLevel.ESTABLISHED, reliability = 0.8)
    }

    private fun lerp(x: Double, x0: Double, x1: Double, y0: Double, y1: Double): Double =
        y0 + (x - x0) / (x1 - x0) * (y1 - y0)
}

internal data class EweCycles(val exposed: Int, val lambed: Int, val fromCampaigns: Boolean)

internal class ScoringContext(
    val today: LocalDate,
    val breedNames: Map<String, String>,
    val pedigreeById: Map<String, com.ovigest.core.domain.model.PedigreeLink>,
    val pedigreeMap: Map<String, com.ovigest.core.zootech.PedigreeAnimal>,
    val inbreeding: Map<String, Double>,
    val weighingsByAnimal: Map<String, List<com.ovigest.core.domain.model.Weighing>>,
    val growthTargets: List<com.ovigest.core.domain.model.GrowthTarget>,
    val kindlingsByMother: Map<String, List<com.ovigest.core.domain.model.Kindling>>,
    val kindlingDates: Map<String, LocalDate>,
    val lambsByKindling: Map<String, List<com.ovigest.core.domain.model.LambBirth>>,
    val eweCycles: Map<String, EweCycles>,
    val matings: List<com.ovigest.core.domain.model.Mating>,
    val pregnancyChecks: List<com.ovigest.core.domain.model.PregnancyCheck>,
    val pregnancyChecksByAnimal: Map<String, List<com.ovigest.core.domain.model.PregnancyCheck>>,
    val treatmentsByAnimal: Map<String, List<com.ovigest.core.domain.model.Treatment>>,
    val recordsByAnimal: Map<String, List<com.ovigest.core.domain.model.HealthRecord>>,
    val coprologyByAnimal: Map<String, List<com.ovigest.core.domain.model.CoprologyTest>>,
    val transactionsByAnimal: Map<String, List<com.ovigest.core.domain.model.FinancialTransaction>>,
    val offspringIds: Map<String, List<String>>,
    val herdMedianGmq: Double?,
    val herdMedianAbsNet: Double?,
    val activeQuarantineIds: Set<String>,
    val activeWithdrawalIds: Set<String>,
    val dependentLambs: Map<String, Boolean>,
    val damScores: Map<String, Double>,
    // ---- Ajouts ----
    val milkEnabled: Boolean,
    val bcsByAnimal: Map<String, List<com.ovigest.core.domain.model.BodyConditionScore>>,
    val lateGestationIds: Set<String>,
    val milkByAnimal: Map<String, List<com.ovigest.core.domain.model.MilkRecord>>,
    val herdMedianMilk: Double?,
    val herdMedianLambGmq: Double?,
    val herdFertilityPrior: Double?,
    val feedCostByAnimal: Map<String, Double>,
)

internal fun median(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val s = values.sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
}