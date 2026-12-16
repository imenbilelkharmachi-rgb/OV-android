package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.GrowthMetrics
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
 * Principes (cahier des charges §2/§3/§5) :
 *  1. Chaque composante est notée 0–100 depuis des données RÉELLES ; null si insuffisantes.
 *  2. Le score global est la moyenne pondérée des composantes disponibles ; la couverture
 *     (poids disponible / poids total) est affichée et conditionne le classement.
 *  3. JAMAIS de réforme sur un seul indicateur : ≥ 2 [NegativeSignal] indépendants,
 *     couverture ≥ 60 %, score < 45, âge ≥ 12 mois, ni gestante ni allaitante.
 *  4. Les seuils absolus de croissance sont INDICATIFS (systèmes extensifs nord-africains)
 *     et marqués ESTIMATED ; dès qu'un objectif de croissance (GrowthTarget) existe pour
 *     la race/sexe/âge, il prime et le calcul devient CALCULATED/ESTABLISHED.
 *
 * CORRECTIF K2 — les propriétés nullables des types d'AUTRES modules (GrowthSummary de
 * core:zootech, CoprologyTest de core:domain) ne peuvent pas être smart-castées :
 * chaque lecture conditionnelle est capturée dans un val LOCAL avant comparaison.
 *
 * Références : INRA (2018), NRC (2007), Safari et al. (2005, Livestock Production Science
 * 92:271–289), FAO, Sargison (2008), Pugh & Baird (2012). La NEC et la conformation ne sont
 * PAS notées ici : la NEC est déjà couverte par l'onglet dédié du module Croissance
 * (aucune duplication) ; la conformation n'est pas enregistrée par l'app (lacune signalée).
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

    private val youngCategories = setOf(
        AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING,
        AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB,
    )

    /** Pondérations par profil (somme = 1.0) — affichées dans la méthodologie UI. */
    private fun weightsFor(animal: Animal): Map<String, Double> = when {
        animal.category == AnimalCategory.BREEDING_EWE ||
            (animal.sex == Sex.FEMALE && animal.category !in youngCategories) ->
            mapOf("repro" to 0.35, "maternal" to 0.15, "growth" to 0.10, "health" to 0.15, "genetics" to 0.15, "economics" to 0.10)
        animal.category == AnimalCategory.RAM ||
            (animal.sex == Sex.MALE && animal.category !in youngCategories) ->
            mapOf("fertility" to 0.20, "growth" to 0.25, "health" to 0.20, "genetics" to 0.25, "economics" to 0.10)
        animal.category == AnimalCategory.EWE_LAMB ->
            mapOf("growth" to 0.35, "genetics" to 0.25, "health" to 0.20, "dam" to 0.20)
        animal.category == AnimalCategory.RAM_LAMB ->
            mapOf("growth" to 0.40, "genetics" to 0.30, "health" to 0.30)
        else -> mapOf("growth" to 0.50, "health" to 0.30, "economics" to 0.20)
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
        // CORRECTIF K2 : val local (recentGmqKgPerDay vient de core:zootech, pas de smart cast).
        val recentGmq = summary.recentGmqKgPerDay
        if (recentGmq != null && recentGmq < 0.0) flags += AnimalFlag.WEIGHT_LOSS

        // ---- Composante croissance ----
        val growth = growthComponent(animal, ageDays, gmq, weighings.size, ctx)
        if (growth.score == null) gaps += growth.gapKey ?: "gap_growth"
        if (gmq != null && gmq <= 0.05 && weighings.size >= 3 &&
            spanDays(weighings.map { it.weighingDate }) >= 60 &&
            weighings.all { it.kind == com.ovigest.core.domain.model.WeightKind.MEASURED }
        ) signals += NegativeSignal.CHRONIC_LOW_GROWTH

        // ---- Composantes reproduction / maternelles (brebis) ----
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

        // ---- Fertilité bélier (diagnostics liés aux saillies) ----
        val fertility = sireFertilityComponent(animal, ctx)
        if (fertility.weightKey != null && fertility.score == null) gaps += fertility.gapKey ?: "gap_sire_fertility"

        // ---- Composante sanitaire ----
        val health = healthComponent(animal, ctx, flags, gaps)
        if (health.score == null) gaps += health.gapKey ?: "gap_health"
        val treatments12mo = ctx.treatmentsByAnimal[animal.id].orEmpty()
            .count { !it.startDate.isBefore(today.minusDays(365)) }
        val diagnosisCounts = ctx.recordsByAnimal[animal.id].orEmpty()
            .filter { !it.recordDate.isBefore(today.minusDays(365)) && !it.diagnosis.isNullOrBlank() }
            .groupingBy { it.diagnosis!!.trim().lowercase() }.eachCount()
        if (treatments12mo >= RECURRENT_TREATMENTS || diagnosisCounts.values.any { it >= RECURRENT_TREATMENTS }) {
            signals += NegativeSignal.RECURRENT_DISEASE
        }

        // ---- Composante génétique (consanguinité Wright + descendance) ----
        val f = ctx.inbreeding[animal.id]
        val genetics = geneticsComponent(animal, f, ctx)
        if (genetics.score == null) gaps += genetics.gapKey ?: "gap_genetics"
        if (f != null && f > 0.125) flags += AnimalFlag.HIGH_INBREEDING

        // ---- Composante économique individuelle ----
        val economics = economicsComponent(animal, ctx)
        if (economics.weightKey != null && economics.score == null) gaps += economics.gapKey ?: "gap_economics"
        if (economics.net != null && economics.net < 0.0) signals += NegativeSignal.NEGATIVE_ANIMAL_MARGIN

        // ---- Performance de la mère (agnelles de renouvellement) ----
        val dam = damComponent(animal, ctx)
        if (dam.weightKey != null && dam.score == null) gaps += dam.gapKey ?: "gap_dam"

        // ---- Assemblage pondéré + couverture ----
        val weights = weightsFor(animal)
        val byKey = listOf(growth, repro, maternal, fertility, health, genetics, economics, dam)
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
            )
        }
        val available = components.filter { it.score != null }
        val totalWeight = components.sumOf { it.weight }
        val coveredWeight = available.sumOf { it.weight }
        val coverage = if (totalWeight > 0) coveredWeight / totalWeight else 0.0
        val global = if (coveredWeight > 0) available.sumOf { it.score!! * it.weight } / coveredWeight else null

        // ---- Drapeaux de contexte (jamais des signaux de réforme à eux seuls) ----
        if (ageDays != null && ageDays >= AGED_EWE_DAYS && animal.sex == Sex.FEMALE) flags += AnimalFlag.AGED
        val isYoung = ageDays != null && ageDays < MIN_CULL_AGE_DAYS
        if (isYoung && animal.category !in setOf(AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING)) {
            flags += AnimalFlag.YOUNG_UNPROVEN
        }
        val pregnant = animal.physiologicalStatus == PhysiologicalStatus.PREGNANT ||
            ctx.pregnancyChecksByAnimal[animal.id].orEmpty().lastOrNull()?.result in
            setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE)
        if (pregnant) flags += AnimalFlag.PREGNANT
        val nursing = animal.physiologicalStatus == PhysiologicalStatus.LACTATING &&
            ctx.dependentLambs[animal.id] == true
        if (nursing) flags += AnimalFlag.NURSING
        if (animal.id in ctx.activeQuarantineIds) flags += AnimalFlag.ACTIVE_QUARANTINE
        if (animal.id in ctx.activeWithdrawalIds) flags += AnimalFlag.ACTIVE_WITHDRAWAL

        // ---- Vieillissement + déclin (signal composite, jamais l'âge seul) ----
        if (ageDays != null && ageDays >= AGED_EWE_DAYS && animal.sex == Sex.FEMALE &&
            ((repro.score != null && repro.score < 45.0) || (health.score != null && health.score < 40.0))
        ) signals += NegativeSignal.AGED_WITH_DECLINE

        // ---- Classement avec garde-fous ABSOLUS ----
        val cullEligible = global != null && global < CULL_THRESHOLD &&
            coverage >= MIN_COVERAGE && signals.size >= 2 &&
            !isYoung && ageDays != null && !pregnant && !nursing &&
            animal.id !in ctx.activeQuarantineIds
        val classification = when {
            cullEligible -> AnimalClass.SELL_OR_CULL
            global != null && global >= KEEP_THRESHOLD && coverage >= MIN_COVERAGE &&
                signals.size < 2 -> AnimalClass.KEEP
            else -> AnimalClass.WATCH
        }
        if (global == null) gaps += "gap_no_score"
        gaps += "gap_conformation" // non enregistrée par l'app : lacune structurelle déclarée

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
        )
    }

    // ---------- Composantes ----------

    internal data class Component(
        val weightKey: String?, val score: Double?, val evidence: EvidenceLevel,
        val gapKey: String? = null,
        val fertility: Double? = null, val exposedCycles: Int = 0,
        val kindlings: Int = 0, val survival: Double? = null, val net: Double? = null,
    )

    private fun spanDays(dates: List<LocalDate>): Long =
        if (dates.size < 2) 0 else ChronoUnit.DAYS.between(dates.min(), dates.max())

    /**
     * Croissance : ancrage sur objectif de race si disponible (CALCULATED), sinon barème
     * indicatif documenté (ESTIMATED) : GMQ 0,25 kg/j → 100 ; 0,15 → 70 ; 0,10 → 45 ;
     * 0,05 → 20 ; ≤ 0 → 0. Références : INRA 2018, NRC 2007 (systèmes extensifs).
     */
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
            score = if (expectedGmq > 0) (gmq / expectedGmq * 70.0).coerceIn(0.0, 100.0) else anchorGmq(gmq)
            evidence = EvidenceLevel.ESTABLISHED
        } else {
            score = anchorGmq(gmq)
            evidence = EvidenceLevel.ESTIMATED
        }
        return Component("growth", score, evidence)
    }

    private fun anchorGmq(gmq: Double): Double = when {
        gmq <= 0.0 -> 0.0
        gmq <= 0.05 -> lerp(gmq, 0.0, 0.05, 0.0, 20.0)
        gmq <= 0.10 -> lerp(gmq, 0.05, 0.10, 20.0, 45.0)
        gmq <= 0.15 -> lerp(gmq, 0.10, 0.15, 45.0, 70.0)
        gmq <= 0.25 -> lerp(gmq, 0.15, 0.25, 70.0, 100.0)
        else -> 100.0
    }

    private fun lerp(x: Double, x0: Double, x1: Double, y0: Double, y1: Double): Double =
        y0 + (x - x0) / (x1 - x0) * (y1 - y0)

    private fun reproComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.FEMALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val cycles = ctx.eweCycles[a.id]
        val kindlings = ctx.kindlingsByMother[a.id].orEmpty()
        if ((cycles == null || cycles.exposed == 0) && kindlings.isEmpty()) {
            return Component("repro", null, EvidenceLevel.INSUFFICIENT, "gap_repro")
        }
        val parts = mutableListOf<Pair<Double, Double>>() // (score, poids)
        var fertility: Double? = null
        if (cycles != null && cycles.exposed > 0) {
            fertility = cycles.lambed.toDouble() / cycles.exposed
            parts += (fertility * 100.0).coerceIn(0.0, 100.0) to 0.5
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
        val evidence = if (cycles?.fromCampaigns == true) EvidenceLevel.ESTABLISHED else EvidenceLevel.ESTIMATED
        return Component("repro", score, evidence, fertility = fertility, exposedCycles = cycles?.exposed ?: 0)
    }

    private fun maternalComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.FEMALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val kindlings = ctx.kindlingsByMother[a.id].orEmpty()
        if (kindlings.isEmpty()) return Component("maternal", null, EvidenceLevel.INSUFFICIENT, "gap_maternal")
        val born = kindlings.sumOf { it.bornAliveCount }
        if (born == 0) return Component("maternal", null, EvidenceLevel.INSUFFICIENT, "gap_maternal")
        val lambs = kindlings.flatMap { ctx.lambsByKindling[it.id].orEmpty() }
            .filter { it.outcome == com.ovigest.core.domain.model.LambOutcome.LIVE }
        val survived = lambs.count { l ->
            l.weaningDate != null ||
                (l.deathDate == null && ctx.kindlingDates[l.kindlingId]?.let {
                    !ctx.today.isBefore(it.plusDays(90))
                } == true)
        }
        val survival = survived.toDouble() / born
        val parts = mutableListOf((survival * 100.0).coerceIn(0.0, 100.0) to 0.7)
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
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        return Component("maternal", score, EvidenceLevel.ESTABLISHED,
            kindlings = kindlings.size, survival = survival)
    }

    private fun sireFertilityComponent(a: Animal, ctx: ScoringContext): Component {
        if (a.sex != Sex.MALE) return Component(null, null, EvidenceLevel.INSUFFICIENT)
        val matingIds = ctx.matings.filter { it.ramId == a.id }.map { it.id }.toSet()
        val checks = ctx.pregnancyChecks.filter { it.matingId in matingIds }
        val pos = checks.count { it.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) }
        val neg = checks.count { it.result == PregnancyResult.NEGATIVE }
        if (pos + neg < 5) return Component("fertility", null, EvidenceLevel.INSUFFICIENT, "gap_sire_fertility")
        return Component("fertility", pos.toDouble() / (pos + neg) * 100.0, EvidenceLevel.ESTABLISHED)
    }

    private fun healthComponent(
        a: Animal, ctx: ScoringContext, flags: MutableSet<AnimalFlag>, gaps: MutableList<String>,
    ): Component {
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
        // CORRECTIF K2 : epg/famachaScore viennent de core:domain → capture en vals locaux.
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
            val ratio = offspringGmq.average() / herdMedian
            parts += (50.0 * ratio).coerceIn(0.0, 100.0) to 0.4
        }
        if (parts.isEmpty()) return Component("genetics", null, EvidenceLevel.INSUFFICIENT, "gap_genetics")
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        return Component("genetics", score, EvidenceLevel.ESTABLISHED)
    }

    private fun economicsComponent(a: Animal, ctx: ScoringContext): Component {
        val tx = ctx.transactionsByAnimal[a.id].orEmpty()
            .filter { !it.transactionDate.isBefore(ctx.today.minusDays(365)) }
        if (tx.isEmpty()) return Component("economics", null, EvidenceLevel.INSUFFICIENT, "gap_economics")
        val net = tx.sumOf {
            if (it.type == com.ovigest.core.domain.model.TransactionType.INCOME) it.amount else -it.amount
        }
        val scale = ctx.herdMedianAbsNet ?: 1.0
        val score = (50.0 + 50.0 * (net / (scale + 1e-9))).coerceIn(0.0, 100.0)
        return Component("economics", score, EvidenceLevel.ESTIMATED, net = net)
    }

    private fun damComponent(a: Animal, ctx: ScoringContext): Component {
        val motherId = a.motherId ?: return Component("dam", null, EvidenceLevel.INSUFFICIENT, "gap_dam")
        val damEval = ctx.damScores[motherId] ?: return Component("dam", null, EvidenceLevel.INSUFFICIENT, "gap_dam")
        return Component("dam", damEval, EvidenceLevel.ESTABLISHED)
    }
}

/** Contexte pré-calculé (index par animal) — construit une seule fois par analyse. */
internal data class EweCycles(val exposed: Int, val lambed: Int, val fromCampaigns: Boolean)

internal class ScoringContext(
    val today: LocalDate,
    val breedNames: Map<String, String>,
    val pedigreeById: Map<String, com.ovigest.core.domain.model.PedigreeLink>,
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
)

internal fun median(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val s = values.sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
}