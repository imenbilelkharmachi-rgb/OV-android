package com.ovigest.core.advice

import com.ovigest.core.advice.markdown.TextNormalizer

/**
 * Déduplication des conseils PAR CONTENU (titre + corps), à la source du service de
 * catalogue — jamais dans l'interface. Deux conseils sont des doublons dès que leur texte
 * rendu est identique, MÊME si leurs identifiants, sources, catégorie ou module diffèrent.
 *
 * Le contenu distinct est toujours préservé. L'empreinte est insensible à la casse, aux
 * espaces et aux formes de compatibilité Unicode (NFKC). Elle n'inclut NI l'identifiant,
 * NI les sources, NI la catégorie, NI le module. Chaque langue est dédupliquée séparément.
 *
 * LOT ADVICE-MD — l'empreinte est déléguée à [TextNormalizer] (partagée avec la recherche),
 * comportement strictement identique au contrat historique. Depuis la correction des
 * gabarits et dictionnaires, les catalogues livrés ne contiennent PLUS de doublon : ce
 * mécanisme reste un filet de sécurité pour tout contenu futur.
 *
 * Représentant conservé : priorité la plus haute, puis le plus de sources, puis l'identifiant
 * le plus petit (déterministe). Les identifiants écartés sont conservés dans [Result.aliases].
 */
internal object AdviceDedup {

    /** Conseils uniques (ordre stable) + alias des identifiants écartés vers le représentant. */
    data class Result(val tips: List<AdviceTip>, val aliases: Map<String, String>)

    fun fingerprint(tip: AdviceTip): String = fingerprint(tip.title, tip.body)

    fun fingerprint(title: String, body: String): String = TextNormalizer.fingerprint(title, body)

    fun dedupe(tips: List<AdviceTip>): Result {
        if (tips.size <= 1) return Result(tips, emptyMap())
        val best = LinkedHashMap<String, AdviceTip>()
        for (tip in tips) {
            val key = fingerprint(tip)
            val current = best[key]
            if (current == null || better(tip, current)) best[key] = tip
        }
        if (best.size == tips.size) return Result(tips, emptyMap())
        val aliases = HashMap<String, String>(tips.size - best.size)
        for (tip in tips) {
            val kept = best.getValue(fingerprint(tip))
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