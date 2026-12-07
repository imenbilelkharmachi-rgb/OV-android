package com.ovigest.feature.taskassistant


/**
 * Noyau PUR de validation des saisies (pattern SettingsLogic / MilkingSessionLogic).
 * Aucune I/O, aucune dépendance Android. La validation finale reste dans le repository.
 */
internal object TaskInput {

    /** Coût : vide → null (pas de coût) ; virgule décimale acceptée ; FINI et ≥ 0 (NF-1). */
    fun parseCost(text: String): Double? {
        val normalized = text.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        val value = normalized.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it >= 0.0 }
    }

    fun workerName(raw: String): String? = raw.trim().takeIf { it.length in 1..80 }

    fun templateTitle(raw: String): String? = raw.trim().takeIf { it.length in 1..120 }

    fun expenseLabel(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it.length <= 120 }

    fun phone(raw: String): String? = raw.trim().ifBlank { null }?.takeIf { it.length <= 30 }

    fun notes(raw: String): String? = raw.trim().ifBlank { null }
}