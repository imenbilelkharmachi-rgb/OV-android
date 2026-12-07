package com.ovigest.core.zootech

/**
 * Résultat d'un calcul zootechnique.
 * - [Measured] : valeur directement mesurée (ex : pesée exacte à la date demandée).
 * - [Calculated] : valeur calculée exactement depuis des mesures (ex : GMQ).
 * - [Estimated] : valeur modélisée / interpolée / extrapolée (ex : besoins, prévision).
 * - [Undefined] : calcul impossible, avec raison explicite (division par zéro, données insuffisantes…).
 */
sealed interface ZootechResult<out T> {
    data class Measured<T>(val value: T, val unit: String) : ZootechResult<T>
    data class Calculated<T>(val value: T, val unit: String) : ZootechResult<T>
    data class Estimated<T>(val value: T, val unit: String) : ZootechResult<T>
    data class Undefined(val reason: UndefinedReason) : ZootechResult<Nothing>
}

enum class UndefinedReason {
    ZERO_DENOMINATOR,
    NEGATIVE_TIME_INTERVAL,
    INSUFFICIENT_DATA,
    INVALID_INPUT,
}

enum class ValueKind { MEASURED, CALCULATED, ESTIMATED }

fun <T> ZootechResult<T>.valueOrNull(): T? = when (this) {
    is ZootechResult.Measured -> value
    is ZootechResult.Calculated -> value
    is ZootechResult.Estimated -> value
    is ZootechResult.Undefined -> null
}

val ZootechResult<*>.kindOrNull: ValueKind?
    get() = when (this) {
        is ZootechResult.Measured -> ValueKind.MEASURED
        is ZootechResult.Calculated -> ValueKind.CALCULATED
        is ZootechResult.Estimated -> ValueKind.ESTIMATED
        is ZootechResult.Undefined -> null
    }

/** Codes d'unités stables (identifiants, traduits par l'UI). */
object Units {
    const val KG_PER_DAY = "kg/day"
    const val PERCENT = "%"
    const val DAYS = "days"
    const val KG = "kg"
    const val LAMBS_PER_EWE = "lambs/ewe"
    const val KG_DM_PER_KG_GAIN = "kgDM/kgGain"
    const val FRACTION = "fraction"
    const val DATE = "date"
    const val HEADS = "heads"
    const val PER_DAY = "perDay"
    const val KG_DM = "kgDM"
    const val RATIO = "ratio"
    /** LOT 1 — Économie : montants (devise agnostique), coûts unitaires, revenu par tête. */
    const val AMOUNT = "amount"
    const val AMOUNT_PER_KG = "amount/kg"
    const val AMOUNT_PER_HEAD = "amount/head"
    /** LOT FINAL — Production laitière : prix modulé par litre (TB/TP). */
    const val AMOUNT_PER_LITER = "amount/L"
}

internal fun undefined(reason: UndefinedReason): ZootechResult<Nothing> = ZootechResult.Undefined(reason)
internal fun invalidInput(): ZootechResult<Nothing> = undefined(UndefinedReason.INVALID_INPUT)
internal fun zeroDenominator(): ZootechResult<Nothing> = undefined(UndefinedReason.ZERO_DENOMINATOR)
internal fun insufficientData(): ZootechResult<Nothing> = undefined(UndefinedReason.INSUFFICIENT_DATA)