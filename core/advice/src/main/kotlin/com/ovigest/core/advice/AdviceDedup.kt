package com.ovigest.core.advice

import com.ovigest.core.advice.markdown.TextNormalizer

/**
 * Déduplication des conseils PAR TITRE RENDU, à la source du service de catalogue — jamais
 * dans l'interface. Le TITRE est l'unité d'affichage de la liste déroulante : deux conseils
 * dont le titre rendu est identique sont LE MÊME conseil (par exemple les 28 variantes
 * contextuelles d'une même famille « Boucle : pose correcte ») et ne doivent apparaître
 * qu'UNE SEULE FOIS. Ils sont fusionnés quels que soient leur identifiant, leur corps, leurs
 * sources, leur catégorie ou leur module.
 *
 * La clé est le titre normalisé (NFKC + casse + espaces), délégué à [TextNormalizer.titleKey].
 * Chaque langue est dédupliquée séparément. Les titres DISTINCTS sont toujours préservés :
 * un conseil dont le titre diffère (ex. « Eau : 3 L/j » vs « Eau : 6 L/j ») reste une entrée
 * à part entière. Aucune collision de titre n'existe entre familles différentes dans les
 * catalogues livrés : la fusion ne concerne que les variantes d'un même conseil.
 *
 * [fingerprint] (titre + corps) reste disponible comme signature de CONTENU pour les tests
 * d'unicité ; elle est strictement plus fine que la clé de titre.
 *
 * Représentant conservé : priorité la plus haute, puis le plus de sources, puis l'identifiant
 * le plus petit (déterministe). Les identifiants écartés sont conservés dans [Result.aliases]
 * (variante → représentant) afin que favoris, lus et masqués soient canonicalisés.
 */
internal object AdviceDedup {

    /** Conseils uniques (ordre stable) + alias des identifiants écartés vers le représentant. */
    data class Result(val tips: List<AdviceTip>, val aliases: Map<String, String>)

    /** Signature de CONTENU (titre + corps) — utilisée par les tests d'unicité. */
    fun fingerprint(tip: AdviceTip): String = fingerprint(tip.title, tip.body)

    fun fingerprint(title: String, body: String): String = TextNormalizer.fingerprint(title, body)

    fun dedupe(tips: List<AdviceTip>): Result {
        if (tips.size <= 1) return Result(tips, emptyMap())
        val best = LinkedHashMap<String, AdviceTip>()
        for (tip in tips) {
            val key = TextNormalizer.titleKey(tip.title)
            val current = best[key]
            if (current == null || better(tip, current)) best[key] = tip
        }
        if (best.size == tips.size) return Result(tips, emptyMap())
        val aliases = HashMap<String, String>(tips.size - best.size)
        for (tip in tips) {
            val kept = best.getValue(TextNormalizer.titleKey(tip.title))
            if (tip.id != kept.id) aliases[tip.id] = kept.id
        }
        return Result(best.values.toList(), aliases)
    }

    private fun better(candidate: AdviceTip, current: AdviceTip): Boolean {
        val pc = rank(candidate.priority)
        val pp = rank(current.priority)
        if (pc != pp) return pc > pp
        if (candidate.sources.size != current.sources.size) return candidate.sources.size > current.sources.size
        return candidate.id < current.id
    }

    private fun rank(priority: AdvicePriority): Int = when (priority) {
        AdvicePriority.ESSENTIAL -> 3
        AdvicePriority.RECOMMENDED -> 2
        AdvicePriority.ADVANCED -> 1
    }
}