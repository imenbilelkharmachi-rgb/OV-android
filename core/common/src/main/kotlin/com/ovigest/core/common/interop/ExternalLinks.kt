package com.ovigest.core.common.interop

import java.net.URLDecoder
import java.util.Locale

/** Type de ressource externe reconnu (classification pure, testée sur JVM). */
enum class ExternalLinkKind { YOUTUBE, MAPS, WEB }

/**
 * LOT INTEROP — intelligence des liens partagés depuis les applications externes
 * (YouTube, Gmail, navigateur, Google Maps…). Module JVM pur : aucune dépendance
 * Android, testable unitairement (même politique que DeepLinks / NfcUid).
 *
 * Sécurité : seuls les schémas http/https sont acceptés pour l'enregistrement et
 * l'ouverture (javascript:, data:, file:, content:, ovigest:… sont refusés).
 */
object ExternalLinks {

    const val MAX_URL_LENGTH = 2048

    private val URL_REGEX = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val HOST_REGEX = Regex("""^https?://([^/?#]+)""", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '\u00BB')

    /** Normalise une saisie utilisateur ou un lien extrait : null si inutilisable ou dangereux. */
    fun normalizeUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        if (trimmed.any { it.isWhitespace() }) return null
        val candidate = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.contains("://") -> return null // autre schéma (javascript:, data:, file:…) : refus
            trimmed.contains('.') && !trimmed.startsWith(".") -> "https://$trimmed"
            else -> return null
        }
        val host = hostOf(candidate) ?: return null
        if (!host.contains('.') || host.none { it.isLetter() }) return null
        return candidate
    }

    /** Hôte normalisé (minuscules, sans port ni préfixe www./m./mobile.) ; null si absent. */
    fun hostOf(url: String): String? {
        val match = HOST_REGEX.find(url) ?: return null
        var host = match.groupValues[1].lowercase(Locale.ROOT).substringBefore(':')
        host = host.substringAfterLast('@') // userinfo éventuel (user@host) : seul l'hôte compte.
        for (prefix in listOf("www.", "m.", "mobile.")) {
            if (host.startsWith(prefix)) {
                host = host.removePrefix(prefix)
                break
            }
        }
        return host.ifEmpty { null }
    }

    /** Classe un lien http/https (normalisé ou non) ou une URI geo:. */
    fun classify(url: String): ExternalLinkKind {
        if (url.startsWith("geo:", true)) return ExternalLinkKind.MAPS
        val host = hostOf(url) ?: return ExternalLinkKind.WEB
        val path = pathOf(url)
        return when {
            host == "youtu.be" || host.endsWith(".youtu.be") ||
                host == "youtube.com" || host.endsWith(".youtube.com") -> ExternalLinkKind.YOUTUBE
            host == "maps.google.com" || host == "maps.app.goo.gl" ||
                (host == "goo.gl" && path.startsWith("/maps")) ||
                (host == "google.com" && path.startsWith("/maps")) ||
                host == "openstreetmap.org" || host.endsWith(".openstreetmap.org") ||
                host == "osm.org" || host.endsWith(".osm.org") ||
                host == "waze.com" || host.endsWith(".waze.com") -> ExternalLinkKind.MAPS
            else -> ExternalLinkKind.WEB
        }
    }

    private fun pathOf(url: String): String {
        val withoutScheme = url.substringAfter("://", "")
        if (withoutScheme.isEmpty()) return ""
        val slash = withoutScheme.indexOf('/')
        return if (slash < 0) ""
        else withoutScheme.substring(slash).substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
    }

    /** Extrait les URLs http/https d'un texte libre (corps d'e-mail, message partagé…). */
    fun extractUrls(text: String): List<String> =
        URL_REGEX.findAll(text)
            .map { it.value.trimEnd(*TRAILING_PUNCTUATION) }
            .filter { it.length > "https://a.b".length }
            .distinct()
            .toList()

    /** Identifiant vidéo YouTube (11 caractères ASCII) si l'URL en contient un ; null sinon. */
    fun youTubeVideoId(url: String): String? {
        if (classify(url) != ExternalLinkKind.YOUTUBE) return null
        val host = hostOf(url) ?: return null
        val path = url.substringAfter("://", "").substringAfter('/', "")
        val cleanPath = path.substringBefore('?').substringBefore('#')
        val candidate = when {
            host == "youtu.be" || host.endsWith(".youtu.be") -> cleanPath.substringBefore('/')
            cleanPath.startsWith("shorts/") || cleanPath.startsWith("embed/") ||
                cleanPath.startsWith("live/") || cleanPath.startsWith("v/") ->
                cleanPath.substringAfter('/').substringBefore('/')
            else -> queryParam(url, "v")
        } ?: return null
        return candidate.takeIf { id ->
            id.length == 11 && id.all { c ->
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_'
            }
        }
    }

    /** Valeur décodée d'un paramètre de requête ; null si absent ou vide. */
    fun queryParam(url: String, name: String): String? {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            if (pair.substringBefore('=') == name) {
                val value = pair.substringAfter('=', "")
                return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()?.ifEmpty { null }
            }
        }
        return null
    }
}