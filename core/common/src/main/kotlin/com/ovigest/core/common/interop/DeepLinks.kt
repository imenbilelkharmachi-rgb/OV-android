package com.ovigest.core.common.interop

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * LOT INTEROP — liens profonds officiels d'OVIGEST PRO (schéma `ovigest://`).
 * Source de vérité UNIQUE : raccourcis launcher, navDeepLink, QR de fiche, badges NFC.
 * Module JVM pur : aucune dépendance Android, testable unitairement.
 */
object DeepLinks {
    const val SCHEME = "ovigest"
    const val ANIMAL_PATTERN = "ovigest://animal/{animalId}"
    const val FLOCK_PATTERN = "ovigest://flock?search={search}"
    const val ADD_ANIMAL = "ovigest://add-animal"
    const val FLOCK = "ovigest://flock"
    const val TASKS = "ovigest://tasks"
    const val REPORTS = "ovigest://reports"
    const val DASHBOARD = "ovigest://dashboard"

    /** Bibliothèque de ressources externes (liens, vidéos, lieux GPS, notes, fichiers). */
    const val RESOURCES = "ovigest://resources"

    /** Ressources filtrées sur un propriétaire (animal, lot, emplacement, tâche). */
    const val RESOURCES_PATTERN = "ovigest://resources?ownerType={ownerType}&ownerId={ownerId}"

    /** URI de fiche animal (QR imprimé sur boucle, badge NFC, partage). */
    fun animal(animalId: String): String {
        require(animalId.isNotBlank()) { "Identifiant animal vide : URI impossible." }
        val segment = URLEncoder.encode(animalId, "UTF-8").replace("+", "%20")
        return "ovigest://animal/$segment"
    }

    /** URI du cheptel avec recherche pré-remplie (recherche express du tableau de bord). */
    fun flock(search: String? = null): String =
        if (search.isNullOrBlank()) FLOCK
        else "ovigest://flock?search=" + URLEncoder.encode(search.trim(), "UTF-8")

    /** URI de la bibliothèque, éventuellement filtrée sur un propriétaire métier. */
    fun resources(ownerType: String? = null, ownerId: String? = null): String =
        if (ownerType.isNullOrBlank() || ownerId.isNullOrBlank()) RESOURCES
        else "ovigest://resources?ownerType=" + URLEncoder.encode(ownerType.trim(), "UTF-8") +
            "&ownerId=" + URLEncoder.encode(ownerId.trim(), "UTF-8").replace("+", "%20")

    /** Extrait l'identifiant d'une URI ovigest://animal/<id> ; strict, jamais d'exception. */
    fun parseAnimalId(uri: String): String? {
        val prefix = "$SCHEME://animal/"
        if (!uri.startsWith(prefix, ignoreCase = true)) return null
        val raw = uri.substring(prefix.length)
        if (raw.isEmpty() || raw.any { it == '/' || it == '?' || it == '#' }) return null
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrNull() ?: return null
        return decoded.takeIf { it.isNotBlank() }
    }
}