package com.ovigest.feature.growth

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Écart à l'objectif interpolé à l'âge de la dernière pesée. */
data class TargetProgress(
    val expectedWeightKg: Double,
    val deviationPercent: Double,
    val alert: Boolean,
)

/**
 * Ligne de pilotage d'un animal du lot (tri / vente / retard).
 * LOT G5 (additif) : [forecastSaleDate] expose la date prévisionnelle d'atteinte du
 * poids commercial (déjà calculée pour readySoon, désormais conservée) ; null =
 * non prévisible (jamais pesé, GMQ ≤ 0, une seule pesée, horizon > 60 j, déjà prêt).
 */
data class LotAnimalRow(
    val animalId: String,
    val latestWeightKg: Double?,
    val lastWeighingDate: LocalDate?,
    val gmqKgPerDay: Double?,
    val targetWeightKg: Double,
    val targetIsUserDefined: Boolean,
    val ready: Boolean,
    val readySoon: Boolean,
    val stale: Boolean,
    val laggard: Boolean,
    val forecastSaleDate: LocalDate? = null,
)

/**
 * LOT G5 (additif) : [readySoon] = liste des animaux prêts sous ≤ 30 j, triée par date
 * prévisionnelle puis code (le compteur historique [readySoonCount] est conservé à
 * l'identique) ; [totalLatestWeightKg] = somme des derniers poids des animaux pesés
 * (null si aucun pesé — jamais de total inventé), argument de négociation du lot.
 */
data class LotSummary(
    val animalCount: Int,
    val weighedCount: Int,
    val meanLatestWeightKg: Double?,
    val medianLatestWeightKg: Double?,
    val meanGmqKgPerDay: Double?,
    val gmqSample: Int,
    val inBandPercent: Double?,
    val laggards: List<LotAnimalRow>,
    val stale: List<LotAnimalRow>,
    val ready: List<LotAnimalRow>,
    val readySoonCount: Int,
    val readySoon: List<LotAnimalRow> = emptyList(),
    val totalLatestWeightKg: Double? = null,
    val defaultTargetUsed: Boolean,
    val rows: List<LotAnimalRow>,
)

/** IC par lot — ESTIMÉ : uniquement les distributions dont l'aliment (MS) est résolu. */
data class LotFcr(
    val dryMatterKg: Double,
    val gainKg: Double?,
    val ratio: Double?,
    val tracedDistributions: Int,
    val totalDistributions: Int,
    val from: LocalDate,
    val to: LocalDate,
    val animalSample: Int,
)

/**
 * LOT G1/G2 — analyse PURE du module Croissance (testée JVM, pattern ProductionAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout ; dénominateur nul → null → « — » ;
 * - GMQ moyen = moyenne des GMQ individuels (un animal = une voix), dernière pesée
 *   du jour retenue (pattern GrowthMetrics.summarize / DashboardDomainMetrics) ;
 * - seuils SOURCÉS (module Conseils, module croissance) :
 *   homogénéité ±20 % et queue de lot < 80 % du poids médian (growth.lot_homogeneity),
 *   écart objectif > 10 % à mi-parcours (growth.target_by_age),
 *   retard de pesée > 30 j (aligné DashboardIntelligence.STALE_WEIGHING_DAYS).
 *
 * LOT G5 (additif, sémantiques historiques strictement préservées) : la prévision
 * de date de vente calculée pour readySoon est exposée par animal (forecastSaleDate),
 * la liste readySoon est triée par date, et le poids vif cumulé des animaux pesés
 * est fourni (totalLatestWeightKg). Aucune signature existante modifiée.
 */
internal object GrowthAnalytics {
    const val HOMOGENEITY_BAND = 0.20
    const val LAGGARD_RATIO = 0.80
    const val TARGET_ALERT_PERCENT = 10.0
    const val SALE_SOON_DAYS = 30L
    const val SALE_FORECAST_HORIZON_DAYS = 60
    const val MIN_LOT_SAMPLE = 3

    /**
     * Sémantique EXACTE de GrowthDao.observeTargets : un objectif null (race/sexe)
     * s'applique à tous ; sinon correspondance exacte. Permet l'appariement par lot
     * en mémoire depuis observeAllTargets (une seule lecture).
     */
    fun applicableTargets(targets: List<GrowthTarget>, breedId: String?, sex: Sex?): List<GrowthTarget> =
        targets.filter {
            it.deletedAt == null &&
                (it.breedId == null || it.breedId == breedId) &&
                (it.sex == null || it.sex == sex)
        }.sortedBy { it.ageDays }

    /** Cible commerciale dérivée : objectif à l'âge le plus élevé saisi par l'éleveur. */
    fun commercialTargetKg(targets: List<GrowthTarget>): Double? =
        targets.filter { it.deletedAt == null && it.targetWeightKg > 0.0 }
            .maxByOrNull { it.ageDays }?.targetWeightKg

    /**
     * Poids attendu interpolé linéairement entre les objectifs encadrants, à l'âge
     * de la DERNIÈRE PESÉE (pas à aujourd'hui : comparer un poids ancien à une cible
     * d'aujourd'hui serait trompeur). Hors plage des objectifs → null (pas d'extrapolation).
     */
    fun targetProgress(ageDays: Int?, latestWeightKg: Double?, targets: List<GrowthTarget>): TargetProgress? {
        if (ageDays == null || ageDays < 0 || latestWeightKg == null || latestWeightKg <= 0.0) return null
        val sorted = targets.filter { it.deletedAt == null && it.targetWeightKg > 0.0 && it.ageDays >= 0 }
            .sortedBy { it.ageDays }
            .distinctBy { it.ageDays }
        if (sorted.isEmpty()) return null
        if (ageDays < sorted.first().ageDays || ageDays > sorted.last().ageDays) return null
        val lower = sorted.last { it.ageDays <= ageDays }
        val upper = sorted.first { it.ageDays >= ageDays }
        val expected = if (lower.ageDays == upper.ageDays) {
            lower.targetWeightKg
        } else {
            val fraction = (ageDays - lower.ageDays).toDouble() / (upper.ageDays - lower.ageDays)
            lower.targetWeightKg + fraction * (upper.targetWeightKg - lower.targetWeightKg)
        }
        if (expected <= 0.0) return null
        val deviation = (latestWeightKg - expected) / expected * 100.0
        return TargetProgress(expected, deviation, abs(deviation) > TARGET_ALERT_PERCENT)
    }

    /** GMQ requis pour tenir la cible à date. Cible déjà atteinte → 0.0 ; délai nul/passé → null. */
    fun requiredGmqKgPerDay(latestWeightKg: Double?, targetWeightKg: Double?, days: Int?): Double? {
        if (latestWeightKg == null || latestWeightKg <= 0.0) return null
        if (targetWeightKg == null || targetWeightKg <= 0.0) return null
        if (days == null || days <= 0) return null
        if (targetWeightKg <= latestWeightKg) return 0.0
        return (targetWeightKg - latestWeightKg) / days
    }

    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /**
     * Synthèse de lot. [weighings] doit déjà être restreint aux animaux du lot ;
     * le filtrage interne est défensif. Homogénéité et retardataires ne sont calculés
     * que sur ≥ MIN_LOT_SAMPLE animaux pesés (garde anti-bruit, pattern DashboardIntelligence).
     */
    fun lotSummary(
        animals: List<Animal>,
        weighings: List<Weighing>,
        targets: List<GrowthTarget>,
        today: LocalDate,
    ): LotSummary {
        val active = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val ids = active.map { it.id }.toSet()
        val byAnimal = weighings
            .filter { it.deletedAt == null && it.weightKg > 0.0 && it.animalId != null && it.animalId in ids }
            .groupBy { it.animalId!! }
        var defaultUsed = false
        val rows = active.map { animal ->
            val points = byAnimal[animal.id].orEmpty()
                .groupBy { it.weighingDate }.toSortedMap().values.map { it.last() }
            val latest = points.lastOrNull()
            val gmq = if (points.size >= 2) {
                val first = points.first(); val last = points.last()
                GrowthMetrics.averageDailyGainKg(
                    first.weightKg, last.weightKg,
                    ChronoUnit.DAYS.between(first.weighingDate, last.weighingDate).toInt(),
                ).valueOrNull()
            } else null
            val applicable = applicableTargets(targets, animal.breedId, animal.sex)
            val userTarget = commercialTargetKg(applicable)
            if (userTarget == null) defaultUsed = true
            val target = userTarget ?: GrowthMetrics.DEFAULT_COMMERCIAL_WEIGHT_KG
            val ready = latest != null && latest.weightKg >= target
            // G5 : la prévision (déjà calculée pour readySoon) est CONSERVÉE et exposée.
            // Sémantique readySoon strictement identique à l'historique.
            val forecast = if (!ready && latest != null) {
                GrowthMetrics.forecastCommercialWeightDate(
                    points.map { it.toWeightPoint() }, target, SALE_FORECAST_HORIZON_DAYS,
                ).valueOrNull()
            } else null
            val readySoon = forecast != null && !forecast.isAfter(today.plusDays(SALE_SOON_DAYS))
            val stale = latest == null ||
                latest.weighingDate.isBefore(today.minusDays(DashboardIntelligence.STALE_WEIGHING_DAYS))
            LotAnimalRow(
                animalId = animal.id,
                latestWeightKg = latest?.weightKg,
                lastWeighingDate = latest?.weighingDate,
                gmqKgPerDay = gmq,
                targetWeightKg = target,
                targetIsUserDefined = userTarget != null,
                ready = ready,
                readySoon = readySoon,
                stale = stale,
                laggard = false,
                forecastSaleDate = forecast,
            )
        }
        val weighed = rows.mapNotNull { it.latestWeightKg }
        val median = median(weighed)
        val guarded = median != null && median > 0.0 && weighed.size >= MIN_LOT_SAMPLE
        val withLaggard = if (guarded) {
            rows.map { it.copy(laggard = it.latestWeightKg != null && it.latestWeightKg < LAGGARD_RATIO * median!!) }
        } else rows
        val inBand = if (guarded) {
            weighed.count { abs(it - median!!) <= HOMOGENEITY_BAND * median }.toDouble() / weighed.size * 100.0
        } else null
        val gmqs = rows.mapNotNull { it.gmqKgPerDay }
        return LotSummary(
            animalCount = active.size,
            weighedCount = weighed.size,
            meanLatestWeightKg = weighed.takeIf { it.isNotEmpty() }?.average(),
            medianLatestWeightKg = median,
            meanGmqKgPerDay = gmqs.takeIf { it.isNotEmpty() }?.average(),
            gmqSample = gmqs.size,
            inBandPercent = inBand,
            laggards = withLaggard.filter { it.laggard }.sortedBy { it.latestWeightKg ?: Double.MAX_VALUE },
            stale = withLaggard.filter { it.stale }.sortedBy { it.animalId },
            ready = withLaggard.filter { it.ready }.sortedByDescending { it.latestWeightKg ?: 0.0 },
            readySoonCount = withLaggard.count { it.readySoon },
            readySoon = withLaggard.filter { it.readySoon }
                .sortedWith(compareBy({ it.forecastSaleDate }, { it.animalId })),
            totalLatestWeightKg = weighed.takeIf { it.isNotEmpty() }?.sum(),
            defaultTargetUsed = defaultUsed,
            rows = withLaggard.sortedWith(
                compareBy({ it.latestWeightKg == null }, { it.latestWeightKg ?: Double.MAX_VALUE }, { it.animalId }),
            ),
        )
    }

    /**
     * LOT G2 — IC par lot (ESTIMÉ, indicatif). Fenêtre = première → dernière pesée du lot.
     * MS = Σ quantités distribuées × %MS de l'aliment résolu (stock → aliment) ;
     * une distribution sans aliment résolu est comptée dans la couverture, jamais dans la MS.
     * Gain = Σ (dernière − première pesée) par animal sur la fenêtre. Gain nul/négatif →
     * ratio null via GrowthMetrics.feedConversionRatio (fonction testée, désormais consommée).
     */
    fun lotFeedConversion(
        weighings: List<Weighing>,
        distributions: List<FeedDistribution>,
        stocks: List<FeedStock>,
        feedstuffs: List<Feedstuff>,
    ): LotFcr? {
        val active = weighings.filter { it.deletedAt == null && it.weightKg > 0.0 && it.animalId != null }
        val dates = active.map { it.weighingDate }.distinct().sorted()
        if (dates.size < 2) return null
        val from = dates.first(); val to = dates.last()
        val inWindow = distributions.filter {
            it.deletedAt == null && !it.distributionDate.isBefore(from) && !it.distributionDate.isAfter(to)
        }
        if (inWindow.isEmpty()) return null
        val stockById = stocks.filter { it.deletedAt == null }.associateBy { it.id }
        val feedById = feedstuffs.filter { it.deletedAt == null }.associateBy { it.id }
        var dryMatter = 0.0
        var traced = 0
        inWindow.forEach { distribution ->
            val feed = distribution.feedStockId?.let { stockById[it] }?.let { feedById[it.feedstuffId] }
            if (feed != null && distribution.quantityKg > 0.0) {
                dryMatter += distribution.quantityKg * feed.dryMatterPct / 100.0
                traced++
            }
        }
        val gains = active.groupBy { it.animalId!! }.mapNotNull { (_, list) ->
            val points = list.filter { !it.weighingDate.isBefore(from) && !it.weighingDate.isAfter(to) }
                .groupBy { it.weighingDate }.toSortedMap().values.map { it.last() }
            if (points.size < 2) null else points.last().weightKg - points.first().weightKg
        }
        val gain = gains.takeIf { it.isNotEmpty() }?.sum()
        val ratio = gain?.let { GrowthMetrics.feedConversionRatio(dryMatter, it).valueOrNull() }
        return LotFcr(dryMatter, gain, ratio, traced, inWindow.size, from, to, gains.size)
    }
}