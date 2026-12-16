package com.ovigest.feature.growth

import com.ovigest.core.common.input.NumberInput
import java.util.Locale
import kotlin.math.roundToInt

/**
 * LOT G5 — logique PURE de la barymétrie (testée JVM, pattern GrowthSessionLogic).
 *
 * Parsing délégué à NumberInput (core/common) : virgule ou point, chiffres arabes-indiens
 * et persans normalisés, espaces de groupement supprimés, NaN/Infinity/suffixes/hexadécimal
 * REJETÉS, résultat fini strictement positif. Aucune réimplémentation de parsing.
 *
 * L'estimation elle-même est calculée par le moteur pur WeightEstimation (core/zootech) ;
 * ce fichier ne fait que préparer les saisies et l'arrondi d'enregistrement.
 */
internal object BarymetryLogic {

    /** Tour de poitrine (cm) : fini, strictement positif, ou null. Ne lève jamais. */
    fun parseGirth(text: String): Double? = NumberInput.positive(text)

    /** Poids réel connu (kg) pour l'étalonnage : mêmes règles strictes. */
    fun parseMeasuredWeight(text: String): Double? = NumberInput.positive(text)

    /**
     * Arrondi d'enregistrement au 0,1 kg : la précision affichée ne doit pas dépasser
     * la précision du modèle (±6–9 %). Entrée invalide → renvoyée telle quelle
     * (les gardes d'écriture restent dans AddWeighingUseCase / le ViewModel).
     */
    fun roundForRecord(kg: Double): Double =
        if (!kg.isFinite() || kg <= 0.0) kg else (kg * 10.0).roundToInt() / 10.0

    /** Texte kg stable (Locale.ROOT, 1 décimale) pour la persistance, jamais localisé. */
    fun weightText(kg: Double): String = String.format(Locale.ROOT, "%.1f", roundForRecord(kg))
}