package com.ovigest.core.zootech

import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord

/** Synthèse laine — CALCULATED depuis des enregistrements MESURÉS (jamais estimé). */
data class WoolSummary(val totalKg: Double, val averageKg: Double, val count: Int)

/**
 * Synthèse lait — CALCULATED. [averagePerRecordedDayLiters] = total / nombre de jours
 * DISTINCTS enregistrés (pas d'extrapolation sur les jours non saisis : honnêteté des données).
 */
data class MilkSummary(
    val totalLiters: Double,
    val averagePerRecordLiters: Double,
    val recordedDays: Int,
    val averagePerRecordedDayLiters: Double,
)

object ProductionMetrics {

    /**
     * LOT FINAL — références de paiement du lait de brebis fromager (TAUX DE RÉFÉRENCE).
     * Sources : INRA (2018) Alimentation des ruminants ; FAO — composition du lait de brebis.
     * Ce sont des RÉFÉRENCES de calcul, jamais des valeurs substituées à une mesure :
     * un taux non mesuré n'entre pas dans la modulation (bonus nul, pas de taux inventé).
     */
    const val REFERENCE_FAT_PCT = 7.0
    const val REFERENCE_PROTEIN_PCT = 5.5

    /** Ignore les poids invalides (≤ 0). Liste vide/invalides → null (pas de moyenne inventée). */
    fun summarizeWool(records: List<ShearingRecord>): WoolSummary? {
        val valid = records.filter { it.fleeceWeightKg > 0.0 }
        if (valid.isEmpty()) return null
        val total = valid.sumOf { it.fleeceWeightKg }
        return WoolSummary(total, total / valid.size, valid.size)
    }

    fun summarizeMilk(records: List<MilkRecord>): MilkSummary? {
        val valid = records.filter { it.quantityLiters > 0.0 }
        if (valid.isEmpty()) return null
        val total = valid.sumOf { it.quantityLiters }
        val days = valid.map { it.recordDate }.distinct().size
        return MilkSummary(total, total / valid.size, days, total / days)
    }

    /**
     * LOT FINAL — prix du litre modulé par la composition (paiement à la qualité).
     *
     * prix = base + (TB − 7,0) × bonusTB + (TP − 5,5) × bonusTP
     *
     * - Seuls les taux MESURÉS dont le bonus est renseigné participent : un TB inconnu
     *   ne génère ni bonus ni pénalité (jamais de composition supposée).
     * - Un écart négatif (lait sous la référence) produit une PÉNALITÉ : résultat valide.
     * - Entrées invalides (base ≤ 0, taux hors 0–100, bonus négatif) → INVALID_INPUT.
     * - Prix final ≤ 0 → INVALID_INPUT (une livraison ne se paie pas négativement).
     * Unité : montant par litre (devise agnostique).
     */
    fun modulatedMilkPricePerLiter(
        basePricePerLiter: Double,
        fatPct: Double? = null,
        proteinPct: Double? = null,
        fatBonusPerPoint: Double? = null,
        proteinBonusPerPoint: Double? = null,
    ): ZootechResult<Double> {
        if (basePricePerLiter <= 0.0) return invalidInput()
        if (fatPct != null && fatPct !in 0.0..100.0) return invalidInput()
        if (proteinPct != null && proteinPct !in 0.0..100.0) return invalidInput()
        if ((fatBonusPerPoint ?: 0.0) < 0.0 || (proteinBonusPerPoint ?: 0.0) < 0.0) return invalidInput()
        var price = basePricePerLiter
        if (fatPct != null && fatBonusPerPoint != null) {
            price += (fatPct - REFERENCE_FAT_PCT) * fatBonusPerPoint
        }
        if (proteinPct != null && proteinBonusPerPoint != null) {
            price += (proteinPct - REFERENCE_PROTEIN_PCT) * proteinBonusPerPoint
        }
        if (price <= 0.0) return invalidInput()
        return ZootechResult.Calculated(price, Units.AMOUNT_PER_LITER)
    }

    /**
     * LOT FINAL — montant d'une livraison = litres × prix final (CALCULATED).
     * Entrées ≤ 0 → INVALID_INPUT. Le repository RECALCULE toujours ce produit :
     * aucun montant incohérent ne peut être persisté.
     */
    fun milkDeliveryAmount(liters: Double, pricePerLiter: Double): ZootechResult<Double> {
        if (liters <= 0.0 || pricePerLiter <= 0.0) return invalidInput()
        return ZootechResult.Calculated(liters * pricePerLiter, Units.AMOUNT)
    }
}