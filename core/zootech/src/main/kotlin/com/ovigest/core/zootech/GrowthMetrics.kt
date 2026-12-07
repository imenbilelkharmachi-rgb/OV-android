package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind as DomainWeightKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** Point de pesée : le [kind] distingue une mesure réelle d'une estimation saisie. */
data class WeightPoint(
    val date: LocalDate,
    val weightKg: Double,
    val kind: ValueKind = ValueKind.MEASURED,
)

/** Synthèse de croissance réutilisable (fiche animal, module Croissance, tableau de bord). */
data class GrowthSummary(
    val latestWeightKg: Double? = null,
    val overallGmqKgPerDay: Double? = null,
    val recentGmqKgPerDay: Double? = null,
    val commercialDate: LocalDate? = null,
)

/** Conversion pesée métier → point de calcul : la distinction mesuré/estimé/calculé est PRÉSERVÉE. */
fun Weighing.toWeightPoint(): WeightPoint = WeightPoint(
    date = weighingDate,
    weightKg = weightKg,
    kind = when (kind) {
        DomainWeightKind.MEASURED -> ValueKind.MEASURED
        DomainWeightKind.CALCULATED -> ValueKind.CALCULATED
        DomainWeightKind.ESTIMATED -> ValueKind.ESTIMATED
    },
)

/**
 * Indicateurs de croissance. Toutes les fonctions sont pures.
 */
object GrowthMetrics {

    /** Poids commercial par défaut (kg) — configurable par race aux lots suivants. */
    const val DEFAULT_COMMERCIAL_WEIGHT_KG = 45.0

    /**
     * GMQ (Gain Moyen Quotidien) = (poids final − poids initial) / jours.
     * Unité : kg/jour. Un GMQ négatif (perte de poids) est un résultat valide et calculé.
     * - jours = 0 → ZERO_DENOMINATOR ; jours < 0 → NEGATIVE_TIME_INTERVAL ; poids ≤ 0 → INVALID_INPUT.
     */
    fun averageDailyGainKg(initialWeightKg: Double, finalWeightKg: Double, days: Int): ZootechResult<Double> {
        if (initialWeightKg <= 0.0 || finalWeightKg <= 0.0) return invalidInput()
        if (days == 0) return zeroDenominator()
        if (days < 0) return undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL)
        return ZootechResult.Calculated((finalWeightKg - initialWeightKg) / days, Units.KG_PER_DAY)
    }

    /**
     * Estimation de poids par interpolation linéaire entre deux pesées encadrantes.
     * Unité : kg.
     * - Date exacte d'un point → renvoie ce point avec son kind (MEASURED si mesuré).
     * - Entre deux points → ESTIMATED (interpolation).
     * - Hors plage / moins de 2 points distincts → INSUFFICIENT_DATA (pas d'extrapolation ici).
     * Les points peuvent être fournis non triés ; les doublons de date sont tolérés (premier trouvé).
     */
    fun interpolateWeightKg(points: List<WeightPoint>, targetDate: LocalDate): ZootechResult<Double> {
        if (points.isEmpty()) return insufficientData()
        if (points.any { it.weightKg <= 0.0 }) return invalidInput()
        val sorted = points.sortedBy { it.date }
        sorted.firstOrNull { it.date == targetDate }?.let { exact ->
            return when (exact.kind) {
                ValueKind.MEASURED -> ZootechResult.Measured(exact.weightKg, Units.KG)
                ValueKind.CALCULATED -> ZootechResult.Calculated(exact.weightKg, Units.KG)
                ValueKind.ESTIMATED -> ZootechResult.Estimated(exact.weightKg, Units.KG)
            }
        }
        val lower = sorted.lastOrNull { it.date.isBefore(targetDate) } ?: return insufficientData()
        val upper = sorted.firstOrNull { it.date.isAfter(targetDate) } ?: return insufficientData()
        val spanDays = ChronoUnit.DAYS.between(lower.date, upper.date)
        if (spanDays <= 0) return insufficientData()
        val elapsed = ChronoUnit.DAYS.between(lower.date, targetDate).toDouble()
        val fraction = elapsed / spanDays.toDouble()
        val interpolated = lower.weightKg + fraction * (upper.weightKg - lower.weightKg)
        return ZootechResult.Estimated(interpolated, Units.KG)
    }

    /**
     * Prévision de la date d'atteinte du poids commercial.
     * Méthode : GMQ des deux dernières pesées de dates distinctes, extrapolation linéaire.
     * Unité : date (ESTIMATED).
     * - Poids cible déjà atteint → date de la dernière pesée.
     * - GMQ ≤ 0 ou < 2 pesées → INSUFFICIENT_DATA.
     * - Horizon > [maxHorizonDays] → INSUFFICIENT_DATA (prévision jugée non fiable).
     */
    fun forecastCommercialWeightDate(
        points: List<WeightPoint>,
        targetWeightKg: Double,
        maxHorizonDays: Int = 730,
    ): ZootechResult<LocalDate> {
        if (targetWeightKg <= 0.0) return invalidInput()
        if (points.any { it.weightKg <= 0.0 }) return invalidInput()
        val sorted = points.sortedBy { it.date }.distinctBy { it.date }
        if (sorted.size < 2) return insufficientData()
        val previous = sorted[sorted.size - 2]
        val latest = sorted.last()
        val days = ChronoUnit.DAYS.between(previous.date, latest.date).toInt()
        val gain = averageDailyGainKg(previous.weightKg, latest.weightKg, days)
        val gmq = gain.valueOrNull() ?: return insufficientData()
        if (gmq <= 0.0) return insufficientData()
        if (latest.weightKg >= targetWeightKg) return ZootechResult.Estimated(latest.date, Units.DATE)
        val daysNeeded = ceil((targetWeightKg - latest.weightKg) / gmq).toLong()
        if (daysNeeded > maxHorizonDays) return insufficientData()
        return ZootechResult.Estimated(latest.date.plusDays(daysNeeded), Units.DATE)
    }

    /**
     * Synthèse : dernier poids, GMQ global (première → dernière pesée), GMQ récent
     * (deux dernières dates distinctes), prévision de date du poids commercial.
     * Tolère les doublons de date (dernière pesée du jour retenue) et les poids invalides (ignorés).
     */
    fun summarize(
        points: List<WeightPoint>,
        commercialTargetKg: Double = DEFAULT_COMMERCIAL_WEIGHT_KG,
        maxHorizonDays: Int = 730,
    ): GrowthSummary {
        val valid = points.filter { it.weightKg > 0.0 }.sortedBy { it.date }
        if (valid.isEmpty()) return GrowthSummary()
        val ordered = valid.groupBy { it.date }.toSortedMap().values.map { it.last() }
        val latest = ordered.last()
        val overall = if (ordered.size >= 2) {
            val a = ordered.first(); val b = ordered.last()
            averageDailyGainKg(a.weightKg, b.weightKg, ChronoUnit.DAYS.between(a.date, b.date).toInt()).valueOrNull()
        } else null
        val recent = if (ordered.size >= 2) {
            val a = ordered[ordered.size - 2]; val b = ordered.last()
            averageDailyGainKg(a.weightKg, b.weightKg, ChronoUnit.DAYS.between(a.date, b.date).toInt()).valueOrNull()
        } else null
        return GrowthSummary(
            latestWeightKg = latest.weightKg,
            overallGmqKgPerDay = overall,
            recentGmqKgPerDay = recent,
            commercialDate = forecastCommercialWeightDate(ordered, commercialTargetKg, maxHorizonDays).valueOrNull(),
        )
    }

    /**
     * Indice de consommation = aliment consommé (MS) / gain de poids.
     * Unité : kg MS / kg gain. Plus bas = meilleure efficacité.
     * - gain = 0 → ZERO_DENOMINATOR ; gain < 0 → INVALID_INPUT (IC sans sens sur perte) ;
     * - consommation < 0 → INVALID_INPUT.
     */
    fun feedConversionRatio(feedIntakeDryMatterKg: Double, weightGainKg: Double): ZootechResult<Double> {
        if (feedIntakeDryMatterKg < 0.0) return invalidInput()
        if (weightGainKg == 0.0) return zeroDenominator()
        if (weightGainKg < 0.0) return invalidInput()
        return ZootechResult.Calculated(feedIntakeDryMatterKg / weightGainKg, Units.KG_DM_PER_KG_GAIN)
    }

    /**
     * Âge au sevrage = date de sevrage − date de naissance.
     * Unité : jours (CALCULATED). Dates inversées → NEGATIVE_TIME_INTERVAL.
     */
    fun weaningAgeDays(birthDate: LocalDate, weaningDate: LocalDate): ZootechResult<Int> {
        val days = ChronoUnit.DAYS.between(birthDate, weaningDate)
        if (days < 0) return undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL)
        return ZootechResult.Calculated(days.toInt(), Units.DAYS)
    }
}