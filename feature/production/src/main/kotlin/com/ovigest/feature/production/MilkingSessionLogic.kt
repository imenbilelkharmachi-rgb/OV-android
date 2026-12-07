package com.ovigest.feature.production

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate

/**
 * Feuille de traite de session (pur, testé JVM — pattern LambingCareLogic).
 *
 * Éligibilité : femelles VIVANTES au statut LACTATING. Ce statut est posé automatiquement
 * par ReproductionRepository.recordKindling dès qu'un agneau naît vivant : la chaîne
 * agnelage → traite est cohérente sans double saisie.
 *
 * LOT FINAL — anti-doublon EXACT : la session (matin / soir / unique) fait partie de la clé.
 * Deux traites le même jour sont légitimes si les sessions diffèrent ; une seconde saisie
 * de la MÊME session est signalée à l'éleveur (volume déjà enregistré affiché), jamais
 * silencieusement fusionnée ni écrasée. Champ vide = brebis ignorée.
 *
 * CORRECTIF CRITIQUE NF-1 — analyse STRICTEMENT FINIE.
 * `toDoubleOrNull()` accepte « Infinity » et fait déborder « 1e999 » vers +∞ ;
 * `> 0.0` et `>= 0.0` ne les rejettent pas (seul un intervalle borné le fait).
 * Ces parseurs alimentent la feuille de traite, la traite individuelle, le prix de base
 * des livraisons ET l'aperçu de prix modulé : sans ce garde-fou, l'aperçu affiche « ∞ »,
 * le bouton Enregistrer s'active, et la valeur n'est arrêtée qu'au repository.
 * Le refus est désormais immédiat et cohérent avec NumberInput (core/common).
 */
internal object MilkingSessionLogic {

    fun eligibleEwes(animals: List<Animal>): List<Animal> =
        animals.filter {
            it.deletedAt == null &&
                it.lifeStatus == LifeStatus.ALIVE &&
                it.sex == Sex.FEMALE &&
                it.physiologicalStatus == PhysiologicalStatus.LACTATING
        }.sortedBy { it.internalCode }

    /** Litres déjà enregistrés par brebis pour ce jour ET cette session. */
    fun recordedByEwe(
        records: List<MilkRecord>,
        date: LocalDate,
        session: MilkSession,
    ): Map<String, Double> =
        records.filter {
            it.deletedAt == null && it.recordDate == date &&
                it.session == session && it.quantityLiters > 0.0
        }.groupBy { it.animalId }
            .mapValues { (_, list) -> list.sumOf { it.quantityLiters } }

    /** Litres : virgule ou point acceptés (convention app), FINI et strictement positif. */
    fun parseLiters(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /** Taux optionnel 0–100 ; texte vide → null (non mesuré, jamais forcé à 0). */
    fun parsePct(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }

    /** Bonus de modulation : montant par point, FINI, positif ou nul ; vide → null. */
    fun parseBonus(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

    data class SessionDraft(
        val litersByEwe: Map<String, Double>,
        val invalidEweIds: Set<String>,
    )

    /** Texte vide = ignoré ; texte non vide invalide = signalé (jamais de saisie perdue en silence). */
    fun buildDraft(inputs: Map<String, String>): SessionDraft {
        val valid = mutableMapOf<String, Double>()
        val invalid = mutableSetOf<String>()
        inputs.forEach { (eweId, text) ->
            if (text.isBlank()) return@forEach
            val liters = parseLiters(text)
            if (liters == null) invalid += eweId else valid[eweId] = liters
        }
        return SessionDraft(valid, invalid)
    }
}