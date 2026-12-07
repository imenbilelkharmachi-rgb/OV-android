package com.ovigest.core.zootech

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Indicateurs de reproduction. Formules du cahier des charges, unités explicites.
 */
object ReproductionMetrics {

    /**
     * Fertilité (%) = brebis mises bas / brebis mises en lutte × 100.
     * - mises en lutte = 0 → ZERO_DENOMINATOR ; effectifs négatifs ou mises bas > mises en lutte → INVALID_INPUT.
     */
    fun fertilityPercent(ewesLambed: Int, ewesExposed: Int): ZootechResult<Double> {
        if (ewesLambed < 0 || ewesExposed < 0 || ewesLambed > ewesExposed) return invalidInput()
        if (ewesExposed == 0) return zeroDenominator()
        return ZootechResult.Calculated(ewesLambed.toDouble() / ewesExposed * 100.0, Units.PERCENT)
    }

    /**
     * Prolificité = agneaux nés vivants / brebis mises bas (agneaux/brebis, peut dépasser 1).
     * - brebis mises bas = 0 → ZERO_DENOMINATOR.
     */
    fun prolificacy(lambsBornAlive: Int, ewesLambed: Int): ZootechResult<Double> {
        if (lambsBornAlive < 0 || ewesLambed < 0) return invalidInput()
        if (ewesLambed == 0) return zeroDenominator()
        return ZootechResult.Calculated(lambsBornAlive.toDouble() / ewesLambed, Units.LAMBS_PER_EWE)
    }

    /**
     * Fécondité = agneaux nés vivants / brebis présentes à la lutte (agneaux/brebis).
     * - brebis présentes = 0 → ZERO_DENOMINATOR.
     */
    fun fecundity(lambsBornAlive: Int, ewesPresentAtMating: Int): ZootechResult<Double> {
        if (lambsBornAlive < 0 || ewesPresentAtMating < 0) return invalidInput()
        if (ewesPresentAtMating == 0) return zeroDenominator()
        return ZootechResult.Calculated(lambsBornAlive.toDouble() / ewesPresentAtMating, Units.LAMBS_PER_EWE)
    }

    /**
     * Productivité numérique (%) = agneaux sevrés / brebis mises en lutte × 100.
     * Peut dépasser 100 % (gémellité). - mises en lutte = 0 → ZERO_DENOMINATOR.
     */
    fun numericalProductivityPercent(lambsWeaned: Int, ewesExposed: Int): ZootechResult<Double> {
        if (lambsWeaned < 0 || ewesExposed < 0) return invalidInput()
        if (ewesExposed == 0) return zeroDenominator()
        return ZootechResult.Calculated(lambsWeaned.toDouble() / ewesExposed * 100.0, Units.PERCENT)
    }

    /**
     * Intervalle mise bas = date(n) − date(n−1), en jours (CALCULATED).
     * Intervalle nul ou négatif → INVALID_INPUT / NEGATIVE_TIME_INTERVAL (biologiquement invalide).
     */
    fun lambingIntervalDays(previousKindling: LocalDate, nextKindling: LocalDate): ZootechResult<Int> {
        val days = ChronoUnit.DAYS.between(previousKindling, nextKindling)
        if (days < 0) return undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL)
        if (days == 0L) return invalidInput()
        return ZootechResult.Calculated(days.toInt(), Units.DAYS)
    }

    /**
     * Intervalle mise bas moyen (jours) sur une liste de dates (triées en interne, doublons ignorés).
     * Moins de 2 dates distinctes → INSUFFICIENT_DATA.
     */
    fun meanLambingIntervalDays(kindlingDates: List<LocalDate>): ZootechResult<Double> {
        val dates = kindlingDates.sorted().distinct()
        if (dates.size < 2) return insufficientData()
        val intervals = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toDouble() }
        return ZootechResult.Calculated(intervals.average(), Units.DAYS)
    }

    /**
     * Date prévisionnelle de mise bas = date de saillie + durée de gestation de la race (jours).
     * Unité : date (CALCULATED depuis la durée moyenne configurable par race).
     * Durée ≤ 0 → INVALID_INPUT.
     */
    fun expectedKindlingDate(matingDate: LocalDate, gestationLengthDays: Int): ZootechResult<LocalDate> {
        if (gestationLengthDays <= 0) return invalidInput()
        return ZootechResult.Calculated(matingDate.plusDays(gestationLengthDays.toLong()), Units.DATE)
    }
}