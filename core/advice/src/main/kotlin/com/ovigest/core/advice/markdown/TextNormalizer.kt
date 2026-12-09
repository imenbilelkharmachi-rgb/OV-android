package com.ovigest.core.advice.markdown

import java.text.Normalizer

/**
 * Normalisation de texte PARTAGÉE par la déduplication du catalogue et la recherche
 * (conseils + wiki). 100 % hors ligne, sans dépendance externe, identique JVM/Android.
 *
 * - [titleKey] : clé de DÉDUPLICATION « un conseil = un titre rendu » (NFKC + casse + espaces).
 *   C'est l'unité d'affichage de la liste : les variantes contextuelles d'une même famille
 *   qui partagent le même titre ne doivent apparaître qu'une seule fois.
 * - [fingerprint] : signature de CONTENU (titre + corps), strictement plus fine que [titleKey].
 *   Conservée pour les tests d'unicité (des titres uniques impliquent des empreintes uniques).
 * - [searchFold] : repli de RECHERCHE (empreinte + diacritiques arabes + tatweel + chiffres
 *   arabo-indiens unifiés + formes alef/hamza, ta marbuta et alef maqsura). Jamais utilisé
 *   pour dédupliquer ni pour stocker.
 */
object TextNormalizer {

    /** Diacritiques arabes (harakat), marques coraniques et tatweel (élongation). */
    private val ARABIC_MARKS = Regex("[\u064B-\u065F\u0670\u06D6-\u06ED\u0640]")

    /** Clé de déduplication par TITRE rendu : insensible à la casse, aux espaces et aux formes Unicode. */
    fun titleKey(title: String): String = collapse(title)

    /** Signature de contenu (titre + corps) — utilisée par les tests d'unicité du catalogue. */
    fun fingerprint(title: String, body: String): String = collapse(title + "\n" + body)

    private fun collapse(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val sb = StringBuilder(normalized.length)
        var pendingSpace = false
        for (ch in normalized) {
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty()) pendingSpace = true
            } else {
                if (pendingSpace) { sb.append(' '); pendingSpace = false }
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    fun searchFold(text: String): String {
        val base = collapse(text)
        val sb = StringBuilder(base.length)
        for (ch in ARABIC_MARKS.replace(base, "")) {
            sb.append(
                when (ch) {
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                    '\u0623', '\u0625', '\u0622', '\u0671' -> '\u0627'
                    '\u0629' -> '\u0647'
                    '\u0649' -> '\u064A'
                    else -> ch
                },
            )
        }
        return sb.toString()
    }
}