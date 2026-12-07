package com.ovigest.core.zootech

/**
 * Indicateurs économiques. Fonctions pures, unités explicites, devise agnostique
 * (les montants sont exprimés dans la devise active de l'exploitation).
 * Une marge négative (perte) est un résultat VALIDE et calculé.
 */
object EconomicsMetrics {

    /** Marge = revenus − dépenses (CALCULATED). Entrées négatives → INVALID_INPUT. */
    fun margin(revenue: Double, expenses: Double): ZootechResult<Double> {
        if (revenue < 0.0 || expenses < 0.0) return invalidInput()
        return ZootechResult.Calculated(revenue - expenses, Units.AMOUNT)
    }

    /** Marge (%) = marge / revenus × 100. Revenus = 0 → ZERO_DENOMINATOR (pas de % inventé). */
    fun marginPercent(revenue: Double, expenses: Double): ZootechResult<Double> {
        if (revenue < 0.0 || expenses < 0.0) return invalidInput()
        if (revenue == 0.0) return zeroDenominator()
        return ZootechResult.Calculated((revenue - expenses) / revenue * 100.0, Units.PERCENT)
    }

    /** Coût alimentaire par kg de gain (CALCULATED). Gain = 0 → ZERO_DENOMINATOR ; gain < 0 → INVALID_INPUT. */
    fun feedCostPerKgGain(feedCost: Double, weightGainKg: Double): ZootechResult<Double> {
        if (feedCost < 0.0) return invalidInput()
        if (weightGainKg == 0.0) return zeroDenominator()
        if (weightGainKg < 0.0) return invalidInput()
        return ZootechResult.Calculated(feedCost / weightGainKg, Units.AMOUNT_PER_KG)
    }

    /**
     * Part de l'alimentation dans les dépenses (%). Total = 0 → ZERO_DENOMINATOR.
     * Peut dépasser 100 si les périmètres diffèrent (documenté, pas d'écrêtage silencieux).
     */
    fun feedCostSharePercent(feedCost: Double, totalExpenses: Double): ZootechResult<Double> {
        if (feedCost < 0.0 || totalExpenses < 0.0) return invalidInput()
        if (totalExpenses == 0.0) return zeroDenominator()
        return ZootechResult.Calculated(feedCost / totalExpenses * 100.0, Units.PERCENT)
    }

    /** Prix de revient (seuil de rentabilité) par kg produit. Production = 0 → ZERO_DENOMINATOR. */
    fun breakEvenPricePerKg(totalCost: Double, producedKg: Double): ZootechResult<Double> {
        if (totalCost < 0.0 || producedKg < 0.0) return invalidInput()
        if (producedKg == 0.0) return zeroDenominator()
        return ZootechResult.Calculated(totalCost / producedKg, Units.AMOUNT_PER_KG)
    }

    /** Revenu par tête (CALCULATED). Effectif = 0 → ZERO_DENOMINATOR. */
    fun revenuePerHead(revenue: Double, heads: Int): ZootechResult<Double> {
        if (revenue < 0.0 || heads < 0) return invalidInput()
        if (heads == 0) return zeroDenominator()
        return ZootechResult.Calculated(revenue / heads, Units.AMOUNT_PER_HEAD)
    }
}