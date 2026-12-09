package com.ovigest.core.advice

import java.text.Normalizer

/**
 * Déduplication des conseils PAR CONTENU (titre + corps), à la source du service de
 * catalogue — jamais dans l'interface. Deux conseils sont des doublons dès que leur texte
 * rendu est identique, MÊME si leurs identifiants, sources, catégorie ou module diffèrent
 * (variantes d'une famille dont le modèle n'utilise pas tous les axes, ou conseils reformulés
 * à l'identique entre modules).
 *
 * Le contenu distinct est toujours préservé : deux conseils sur le même sujet mais avec des
 * repères/chiffres/contextes différents ont des empreintes différentes et ne sont pas fusionnés.
 *
 * L'empreinte est insensible à la casse, aux espaces et aux formes de compatibilité Unicode
 * (NFKC : formes de présentation arabes, chiffres pleine chasse, ligatures…). Elle n'inclut NI
 * l'identifiant, NI les sources, NI la catégorie, NI le module : le critère est purement textuel.
 * Chaque langue est dédupliquée séparément (une traduction n'est pas un doublon de sa source).
 *
 * Représentant conservé : priorité la plus haute, puis le plus de sources, puis l'identifiant le
 * plus petit (déterministe). Les identifiants écartés sont conservés dans [Result.aliases] afin
 * que favoris, liens profonds et détails continuent de résoudre vers le représentant.
 */
internal object AdviceDedup {

    /** Conseils uniques (ordre stable) + alias des identifiants écartés vers le représentant. */
    data class Result(val tips: List<AdviceTip>, val aliases: Map<String, String>)

    fun fingerprint(tip: AdviceTip): String = fingerprint(tip.title, tip.body)

    fun fingerprint(title: String, body: String): String {
        val normalized = Normalizer.normalize(title + "\n" + body, Normalizer.Form.NFKC)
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