package com.ovigest.feature.taskassistant

import com.ovigest.core.common.input.NumberInput

/**
 * Noyau PUR de validation des saisies (pattern SettingsLogic / MilkingSessionLogic).
 * LOT ASSISTANT+ : le coût délègue au parseur STRICT du socle commun (NumberInput) :
 * chiffres arabes normalisés, formes finies, rejet NaN/Infinity/suffixes/hexadécimal.
 * La validation finale reste dans le repository.
 */
internal object TaskInput {

    /** Coût : vide → null ; virgule décimale acceptée ; FINI et ≥ 0 (NF-1). */
    fun parseCost(text: String): Double? = NumberInput.nonNegative(text)

    fun workerName(raw: String): String? = raw.trim().takeIf { it.length in 1..80 }

    fun templateTitle(raw: String): String? = raw.trim().takeIf { it.length in 1..120 }

    fun expenseLabel(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it.length <= 120 }

    fun phone(raw: String): String? = raw.trim().ifBlank { null }?.takeIf { it.length <= 30 }

    fun notes(raw: String): String? = raw.trim().ifBlank { null }

    /** Durée estimée : 1..1440 minutes. */
    fun minutes(raw: String): Int? = NumberInput.inRange(raw, 1.0, 1440.0)?.toInt()

    /** Tolérance : 0..60 jours (même borne que le repository). */
    fun graceDays(raw: String): Int? = NumberInput.inRange(raw, 0.0, 60.0)?.toInt()
}