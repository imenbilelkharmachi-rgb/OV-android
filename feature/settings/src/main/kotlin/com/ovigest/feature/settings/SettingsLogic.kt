package com.ovigest.feature.settings

import com.ovigest.core.domain.model.CurrencyCatalog

/**
 * Noyau PUR du module Réglages (testé JVM, pattern EconomicsPlanning / HealthSessionLogic).
 *
 * Aucune I/O, aucune dépendance Android : normalisation des saisies du profil
 * d'exploitation et règles de changement de devise. La validation finale reste
 * dans SettingsRepositoryImpl (transaction DataStore) ; ces helpers donnent un
 * retour immédiat et évitent les écritures inutiles.
 */
internal object SettingsLogic {

    /** Nom d'exploitation : espaces de bord retirés (le repository re-valide). */
    fun normalizeFarmName(raw: String): String = raw.trim()

    /** Responsable : vide/espaces → null (jamais une chaîne vide persistée). */
    fun ownerOrNull(raw: String): String? = raw.trim().ifBlank { null }

    /** Clé d'erreur stable (traduite par ErrorText du design system), null si valide. */
    fun farmNameErrorKey(raw: String): String? =
        if (normalizeFarmName(raw).isEmpty()) "error_farm_name_required" else null

    /**
     * Un changement de devise ne convertit PAS l'historique (contrat du repository,
     * conseil sourcé econ_currency_consistency) : l'UI doit confirmer avant d'écrire.
     */
    fun isCurrencyChange(currentCode: String, newCode: String): Boolean = currentCode != newCode

    /** Décimales de la devise active (TND = 3, autres = 2) ; null si code inconnu. */
    fun decimalsOf(code: String): Int? =
        CurrencyCatalog.supported.firstOrNull { it.code == code }?.decimals
}