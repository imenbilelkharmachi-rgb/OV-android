package com.ovigest.core.common.interop

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** Point géographique extrait d'un partage Maps, d'une URI geo: ou d'une saisie manuelle. */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val label: String? = null,
)

/**
 * LOT INTEROP — extraction et émission de coordonnées géographiques SANS permission
 * de localisation (aucune position appareil n'est lue : l'éleveur partage un lieu
 * depuis Google Maps / OSM / Waze, ou saisit des coordonnées).
 *
 * Formats reconnus : geo:lat,lng (?q=lat,lng(libellé), z=), URLs Google Maps
 * (@lat,lng ; !3dlat!4dlng ; q/ll/sll=lat,lng ; /place/lat,lng), paires décimales
 * nues « lat,lng ». Les liens courts maps.app.goo.gl ne contiennent pas de
 * coordonnées : ils restent des liens MAPS (classification ExternalLinks).
 *
 * Module JVM pur : testable unitairement. Sorties ASCII garanties (Locale.ROOT) :
 * une URI geo: ne doit jamais contenir de chiffres arabes ou de virgule décimale.
 */
object GeoLinks {

    private val BARE_PAIR = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*[,;]\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")
    private val AT_PAIR = Regex("""@(-?\d{1,2}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)""")
    private val DATA_PAIR = Regex("""!3d(-?\d{1,2}(?:\.\d+)?)!4d(-?\d{1,3}(?:\.\d+)?)""")
    private val PLACE_PAIR = Regex("""/place/(-?\d{1,2}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)(?:/|@|$|\?)""")
    private val PLACE_LABEL = Regex("""/place/([^/@?]+)""")
    private val PAIR = Regex("""(-?\d{1,2}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)""")

    /** Extrait un point d'un texte partagé ou saisi ; null si aucune coordonnée valide. */
    fun parse(raw: String?): GeoPoint? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > ExternalLinks.MAX_URL_LENGTH) return null
        if (text.startsWith("geo:", ignoreCase = true)) return parseGeoUri(text)
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) return parseMapsUrl(text)
        return BARE_PAIR.matchEntire(text)?.let { point(it.groupValues[1], it.groupValues[2], null) }
    }

    /** URI geo: ouvrable par toutes les applications de cartographie installées. */
    fun uriFor(point: GeoPoint): String {
        val lat = ascii(point.latitude)
        val lng = ascii(point.longitude)
        val label = point.label?.trim()?.ifEmpty { null } ?: return "geo:$lat,$lng"
        val encoded = URLEncoder.encode(label, "UTF-8").replace("+", "%20")
        return "geo:$lat,$lng?q=$lat,$lng($encoded)"
    }

    /** Repli navigateur (aucune application carto installée) : Google Maps web. */
    fun webUrlFor(point: GeoPoint): String =
        "https://www.google.com/maps?q=" + ascii(point.latitude) + "," + ascii(point.longitude)

    private fun ascii(value: Double): String = String.format(Locale.ROOT, "%.6f", value)

    private fun point(latText: String?, lngText: String?, label: String?): GeoPoint? {
        val lat = latText?.toDoubleOrNull() ?: return null
        val lng = lngText?.toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        if (lat == 0.0 && lng == 0.0) return null // « Null Island » : partage sans coordonnées réelles.
        return GeoPoint(lat, lng, label?.trim()?.ifEmpty { null })
    }

    private fun parseGeoUri(text: String): GeoPoint? {
        val body = text.substring(4)
        val main = body.substringBefore('?')
        val query = body.substringAfter('?', "")
        val parts = main.split(',')
        var lat = parts.getOrNull(0)
        var lng = parts.getOrNull(1)
        var label: String? = null
        val q = rawParam(query, "q")
        if (q != null) {
            val decoded = runCatching { URLDecoder.decode(q, "UTF-8") }.getOrDefault(q)
            val paren = decoded.indexOf('(')
            val head = (if (paren >= 0) decoded.substring(0, paren) else decoded).trim()
            val pair = PAIR.matchEntire(head)
            if (pair != null) {
                val mainLat = lat?.toDoubleOrNull()
                val mainLng = lng?.toDoubleOrNull()
                if (mainLat == null || mainLng == null || (mainLat == 0.0 && mainLng == 0.0)) {
                    lat = pair.groupValues[1]
                    lng = pair.groupValues[2]
                }
                if (paren >= 0) label = decoded.substring(paren + 1).removeSuffix(")")
            } else if (decoded.isNotBlank()) {
                label = decoded
            }
        }
        return point(lat, lng, label)
    }

    private fun parseMapsUrl(text: String): GeoPoint? {
        val label = placeLabel(text)
        DATA_PAIR.find(text)?.let { return point(it.groupValues[1], it.groupValues[2], label) }
        PLACE_PAIR.find(text)?.let { return point(it.groupValues[1], it.groupValues[2], null) }
        AT_PAIR.find(text)?.let { return point(it.groupValues[1], it.groupValues[2], label) }
        for (param in listOf("q", "ll", "sll", "viewcenter", "destination", "saddr", "daddr")) {
            val value = ExternalLinks.queryParam(text, param) ?: continue
            val head = value.substringBefore('(').trim()
            val match = PAIR.matchEntire(head) ?: continue
            val parenLabel = value.substringAfter('(', "").removeSuffix(")").trim().ifEmpty { null }
            return point(match.groupValues[1], match.groupValues[2], parenLabel ?: label)
        }
        return null
    }

    private fun placeLabel(url: String): String? {
        val raw = PLACE_LABEL.find(url)?.groupValues?.get(1) ?: return null
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).trim()
        if (decoded.isEmpty() || PAIR.matchEntire(decoded) != null) return null
        return decoded
    }

    private fun rawParam(query: String, name: String): String? {
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            if (pair.substringBefore('=') == name) return pair.substringAfter('=', "").ifEmpty { null }
        }
        return null
    }
}