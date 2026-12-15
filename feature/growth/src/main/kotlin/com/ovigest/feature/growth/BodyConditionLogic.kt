package com.ovigest.feature.growth

import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.zootech.BodyConditionMetrics
import java.time.LocalDate

/**
 * LOT G4 — feuille de notation NEC (pur, testé JVM — clone du pattern GrowthSessionLogic).
 * Champ vide = animal ignoré ; texte invalide = signalé (jamais de saisie perdue en silence).
 * Une note déjà saisie ce jour est AFFICHÉE ; enregistrer ajoute une nouvelle ligne (la
 * synthèse retient la plus récente : correction honnête, pas d'écrasement).
 */
internal object BodyConditionLogic {

    /** NEC : virgule ou point acceptés (convention app), finie et bornée [0, 5]. */
    fun parseScore(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { BodyConditionMetrics.isValidScore(it) }

    /** Dernière note du jour par animal (la plus récente créée départage les égalités de date). */
    fun recordedByAnimal(scores: List<BodyConditionScore>, date: LocalDate): Map<String, Double> =
        scores.filter { it.deletedAt == null && it.scoreDate == date && BodyConditionMetrics.isValidScore(it.score) }
            .groupBy { it.animalId }
            .mapValues { (_, list) -> list.maxByOrNull { it.createdAt }!!.score }

    data class SessionDraft(
        val scoresByAnimal: Map<String, Double>,
        val invalidAnimalIds: Set<String>,
    )

    fun buildDraft(inputs: Map<String, String>): SessionDraft {
        val valid = linkedMapOf<String, Double>()
        val invalid = linkedSetOf<String>()
        inputs.forEach { (animalId, text) ->
            if (text.isBlank()) return@forEach
            val score = parseScore(text)
            if (score == null) invalid += animalId else valid[animalId] = score
        }
        return SessionDraft(valid, invalid)
    }
}