package com.ovigest.core.common.interop

import java.net.URLEncoder
import java.util.Locale

/**
 * LOT INTEROP+ — constructeurs d'URI vers les applications externes (YouTube, Google Maps,
 * messagerie électronique…). Module JVM pur : aucune dépendance Android, testable
 * unitairement (même politique que DeepLinks / ExternalLinks / GeoLinks).
 *
 * Ce fichier ne fait que CONSTRUIRE des chaînes sûres ; le lancement réel des Intent
 * appartient à la couche Android (ExternalApps, design system). Sorties ASCII garanties
 * (Locale.ROOT) : une URI ne doit jamais contenir de chiffres arabes ni de virgule décimale.
 */
object AppLinks {

    /** Longueur maximale d'une requête de recherche (borne anti-abus, alignée sur les URI courtes). */
    const val MAX_QUERY_LENGTH = 200

    /**
     * URI native de l'application YouTube pour une vidéo (schéma `vnd.youtube:`).
     * Null si l'identifiant n'est pas un identifiant YouTube valide (11 caractères URL-safe).
     */
    fun youTubeAppUri(videoId: String): String? {
        val valid = videoId.length == 11 && videoId.all { c ->
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_'
        }
        return if (valid) "vnd.youtube:$videoId" else null
    }

    /** Recherche YouTube : l'app YouTube (si installée) ou le navigateur affiche les résultats. */
    fun youTubeSearchUrl(query: String): String? {
        val q = query.trim()
        if (q.isEmpty() || q.length > MAX_QUERY_LENGTH) return null
        return "https://www.youtube.com/results?search_query=" + encode(q)
    }

    /**
     * Recherche cartographique SANS lire la position de l'appareil : `geo:0,0?q=…`.
     * C'est l'application de cartographie choisie par l'éleveur qui localise la recherche
     * (avec SA propre permission) ; OVIGEST ne demande aucune permission de localisation.
     */
    fun mapsSearchGeoUri(query: String): String? {
        val q = query.trim()
        if (q.isEmpty() || q.length > MAX_QUERY_LENGTH) return null
        return "geo:0,0?q=" + encode(q)
    }

    /** Repli navigateur de la recherche cartographique (Google Maps web, API 1 universelle). */
    fun mapsSearchWebUrl(query: String): String? {
        val q = query.trim()
        if (q.isEmpty() || q.length > MAX_QUERY_LENGTH) return null
        return "https://www.google.com/maps/search/?api=1&query=" + encode(q)
    }

    /** Itinéraire Google Maps (navigation guidée si l'app est installée). Null si coordonnées invalides. */
    fun navigationUri(latitude: Double, longitude: Double): String? {
        if (!valid(latitude, longitude)) return null
        return "google.navigation:q=" + ascii(latitude) + "," + ascii(longitude)
    }

    /** Repli navigateur de l'itinéraire (Google Maps web, API 1 universelle). */
    fun directionsWebUrl(latitude: Double, longitude: Double): String? {
        if (!valid(latitude, longitude)) return null
        return "https://www.google.com/maps/dir/?api=1&destination=" + ascii(latitude) + "," + ascii(longitude)
    }

    /**
     * URI `mailto:` avec objet et corps pré-remplis. Gmail et les clients mail standards
     * lisent ces paramètres ; les extras Intent (EXTRA_SUBJECT / EXTRA_TEXT) restent la
     * source prioritaire quand ils sont aussi fournis. Destinataire vide = composeur libre.
     */
    fun mailtoUri(address: String?, subject: String?, body: String?): String {
        val to = address?.trim().orEmpty()
        val params = buildList {
            subject?.trim()?.ifEmpty { null }?.let { add("subject=" + encode(it)) }
            body?.ifEmpty { null }?.let { add("body=" + encode(it)) }
        }
        val base = "mailto:" + encode(to)
        return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
    }

    private fun valid(lat: Double, lng: Double): Boolean =
        lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)

    private fun ascii(value: Double): String = String.format(Locale.ROOT, "%.6f", value)

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}