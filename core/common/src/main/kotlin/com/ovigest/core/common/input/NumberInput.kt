package com.ovigest.core.common.input

/**
 * Saisies numériques de l'éleveur — analyse STRICTE, bornée et finie.
 *
 * Pourquoi ce module existe (anomalie critique « saisie non finie ») :
 * `String.toDoubleOrNull()` délègue à `java.lang.Double.parseDouble`, qui accepte
 * des formes destructrices pour les calculs zootechniques :
 *   - "NaN"      -> Double.NaN : TOUTES les comparaisons sont fausses, donc un
 *                   garde-fou `v == null || v <= 0.0` ne le rejette JAMAIS ;
 *   - "Infinity" -> Double.POSITIVE_INFINITY ;
 *   - "1e999"    -> Double.POSITIVE_INFINITY (dépassement silencieux) ;
 *   - "5f"/"5d"  -> 5.0 (suffixes de littéraux Java) ;
 *   - "0x1p3"    -> 8.0 (littéral hexadécimal).
 *
 * SQLite n'a pas de NaN : la valeur devient NULL à la liaison et viole les
 * colonnes REAL NOT NULL. L'infini, lui, est stocké et empoisonne GMQ, indice
 * de consommation, courbes de lactation, totaux économiques et rapports.
 *
 * Règles appliquées :
 *   1. normalisation : virgule décimale, espaces de groupement, chiffres arabes ;
 *   2. forme décimale simple (exposant borné, ni suffixe ni hexadécimal) ;
 *   3. résultat FINI obligatoire ;
 *   4. bornes métier explicites : [positive], [nonNegative], [inRange].
 *
 * Pur JVM : testable sans instrumentation, aligné sur core/zootech.
 */
object NumberInput {

    /** Anti-saisie aberrante : longueur maximale avant analyse. */
    private const val MAX_LENGTH = 24

    /**
     * Chiffres arabes-indiens (٠١٢…) et persans (۰۱۲…) ramenés à 0-9,
     * séparateur décimal arabe U+066B vers '.', séparateur de milliers U+066C
     * et espaces de groupement (dont insécables) supprimés, virgule vers point.
     */
    private fun normalize(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                in '\u0660'..'\u0669' -> append('0' + (ch - '\u0660'))
                in '\u06F0'..'\u06F9' -> append('0' + (ch - '\u06F0'))
                '\u066B' -> append('.')
                '\u066C' -> {}
                ' ', '\u00A0', '\u202F', '\u2009' -> {}
                ',' -> append('.')
                else -> append(ch)
            }
        }
    }

    /**
     * Décimal simple, exposant facultatif borné à 3 chiffres.
     * Accepte « 12,5 », « 1 234,5 », « .5 », « 5. », « ٣٥٫٥ », « 1E3 ».
     * Refuse « NaN », « Infinity », « 5f », « 0x1p3 », « 1e9999 ».
     */
    private val DECIMAL =
        Regex("[+-]?([0-9]{1,12}(\\.[0-9]{0,6})?|\\.[0-9]{1,6})([eE][+-]?[0-9]{1,3})?")

    /** Valeur finie, ou null. Ne lève jamais. */
    fun decimal(raw: String?): Double? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) return null
        val normalized = normalize(trimmed)
        if (!DECIMAL.matches(normalized)) return null
        val value = normalized.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    /** Strictement positif : poids, quantités distribuées, prix, doses. */
    fun positive(raw: String?): Double? = decimal(raw)?.takeIf { it > 0.0 }

    /** Positif ou nul : stock, seuil, effectif, remise. */
    fun nonNegative(raw: String?): Double? = decimal(raw)?.takeIf { it >= 0.0 }

    /** Bornes inclusives : NEC 0..5, note de lactation, pourcentages. */
    fun inRange(raw: String?, min: Double, max: Double): Double? =
        decimal(raw)?.takeIf { it in min..max }
}