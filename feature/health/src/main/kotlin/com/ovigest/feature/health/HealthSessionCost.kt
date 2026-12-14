package com.ovigest.feature.health

/**
 * LOT H4 — parsing PUR du coût optionnel d'une session de soins.
 *
 * Règles (alignées sur les garde-fous NF-1 des repositories) :
 *  - texte vide → null (pas de coût saisi, aucune dépense inventée) ;
 *  - virgule décimale acceptée (pattern NumberInput / MilkingSessionLogic) ;
 *  - valeur FINIE et >= 0 obligatoire : NaN, ±Infinity et négatifs refusés ;
 *  - zéro est valide mais ne déclenche aucune écriture comptable.
 *
 * Aucune I/O : testé JVM (HealthSessionCostTest).
 */
object HealthSessionCost {

    fun parseOptionalCost(text: String): Double? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val value = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0) return null
        return value
    }

    /** true si l'utilisateur a saisi un coût mais qu'il est invalide (blocage de la session). */
    fun isInvalid(text: String): Boolean = text.isNotBlank() && parseOptionalCost(text) == null
}