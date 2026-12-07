package com.ovigest.core.zootech

/**
 * Indicateurs de mortalité.
 */
object MortalityMetrics {

    /**
     * Mortalité néonatale (%) = morts 0–7 jours / nés vivants × 100.
     * - nés vivants = 0 → ZERO_DENOMINATOR ; morts > nés vivants ou négatifs → INVALID_INPUT.
     */
    fun neonatalMortalityPercent(deaths0to7Days: Int, bornAlive: Int): ZootechResult<Double> {
        if (deaths0to7Days < 0 || bornAlive < 0 || deaths0to7Days > bornAlive) return invalidInput()
        if (bornAlive == 0) return zeroDenominator()
        return ZootechResult.Calculated(deaths0to7Days.toDouble() / bornAlive * 100.0, Units.PERCENT)
    }

    /**
     * Mortalité globale (%) = morts / effectif moyen × 100.
     * L'effectif moyen peut être fractionnaire (moyenne de début/fin de période).
     * - effectif moyen = 0 → ZERO_DENOMINATOR ; négatifs → INVALID_INPUT.
     */
    fun overallMortalityPercent(deaths: Int, averagePopulation: Double): ZootechResult<Double> {
        if (deaths < 0 || averagePopulation < 0.0) return invalidInput()
        if (averagePopulation == 0.0) return zeroDenominator()
        return ZootechResult.Calculated(deaths / averagePopulation * 100.0, Units.PERCENT)
    }

    /**
     * Effectif moyen simplifié = (effectif début + effectif fin) / 2 (têtes).
     * Sert de dénominateur à la mortalité globale quand on ne dispose pas de comptages journaliers.
     */
    fun averagePopulation(beginCount: Int, endCount: Int): ZootechResult<Double> {
        if (beginCount < 0 || endCount < 0) return invalidInput()
        return ZootechResult.Calculated((beginCount + endCount) / 2.0, Units.HEADS)
    }
}