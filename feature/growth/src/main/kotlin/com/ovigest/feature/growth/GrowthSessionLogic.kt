package com.ovigest.feature.growth

import com.ovigest.core.domain.model.Weighing
import java.time.LocalDate

/**
 * LOT G1 — feuille de pesée de lot (pur, testé JVM — clone du pattern MilkingSessionLogic).
 * Champ vide = animal ignoré ; texte invalide = signalé (jamais de saisie perdue en silence).
 * Une pesée déjà saisie ce jour est AFFICHÉE ; enregistrer ajoute une nouvelle ligne
 * (la synthèse GrowthMetrics retient la dernière du jour : correction honnête, pas d'écrasement).
 */
internal object GrowthSessionLogic {

    /** kg : virgule ou point acceptés (convention app), strictement positif et fini. */
    fun parseWeight(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /** Dernière pesée du jour par animal (individuelle ou taguée lot, animalId requis). */
    fun recordedByAnimal(weighings: List<Weighing>, date: LocalDate): Map<String, Double> =
        weighings.filter {
            it.deletedAt == null && it.weighingDate == date && it.animalId != null && it.weightKg > 0.0
        }.groupBy { it.animalId!! }
            .mapValues { (_, list) -> list.last().weightKg }

    data class SessionDraft(
        val weightsByAnimal: Map<String, Double>,
        val invalidAnimalIds: Set<String>,
    )

    fun buildDraft(inputs: Map<String, String>): SessionDraft {
        val valid = linkedMapOf<String, Double>()
        val invalid = linkedSetOf<String>()
        inputs.forEach { (animalId, text) ->
            if (text.isBlank()) return@forEach
            val weight = parseWeight(text)
            if (weight == null) invalid += animalId else valid[animalId] = weight
        }
        return SessionDraft(valid, invalid)
    }
}