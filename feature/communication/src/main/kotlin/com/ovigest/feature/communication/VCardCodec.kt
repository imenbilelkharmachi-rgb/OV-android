package com.ovigest.feature.communication

import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import java.text.Normalizer

/**
 * LOT C5 — codec vCard 3.0 PUR (testé JVM) : portabilité du carnet 100 % hors ligne.
 *
 * Encodage : BEGIN/VERSION/N/FN/ORG/TEL/EMAIL/NOTE/CATEGORIES, échappement RFC 2426
 * (\\, \;, \,, \n), fins de ligne CRLF, pliage conservateur à 75 caractères.
 * CATEGORIES porte le NOM d'enum (round-trip stable) ; l'import accepte aussi quelques
 * libellés courants fr/en (tolérance documentée, jamais de catégorie inventée : null sinon).
 *
 * Parsing défensif : dépliage des lignes continuées, insensible à la casse des propriétés,
 * première valeur TEL/EMAIL retenue, FN prioritaire sur N, cartes sans nom IGNORÉES,
 * nombre de cartes borné ([MAX_CARDS]). La taille du texte est bornée côté IO (1 Mo).
 */
internal object VCardCodec {

    const val MAX_CARDS = 500
    const val MAX_LINE_LENGTH = 75
    private const val CRLF = "\r\n"

    /** Carte importée (champs bruts — validation métier appliquée par le ViewModel). */
    data class Draft(
        val name: String,
        val phone: String? = null,
        val email: String? = null,
        val organization: String? = null,
        val notes: String? = null,
        val category: ContactCategory? = null,
    )

    // ==================== Encodage ====================

    fun encode(contacts: List<Contact>): String = buildString {
        contacts.filter { it.deletedAt == null }.take(MAX_CARDS).forEach { contact ->
            linesOf(contact).forEach { line ->
                fold(line).forEach { folded ->
                    append(folded).append(CRLF)
                }
            }
        }
    }

    fun encodeOne(contact: Contact): String = encode(listOf(contact))

    private fun linesOf(contact: Contact): List<String> = buildList {
        add("BEGIN:VCARD")
        add("VERSION:3.0")
        add("N:${escape(contact.name)};;;;")
        add("FN:${escape(contact.name)}")
        contact.organization?.takeIf { it.isNotBlank() }?.let { add("ORG:${escape(it)}") }
        contact.phone?.takeIf { it.isNotBlank() }?.let { add("TEL;TYPE=WORK:${escape(it)}") }
        contact.email?.takeIf { it.isNotBlank() }?.let { add("EMAIL;TYPE=WORK:${escape(it)}") }
        contact.notes?.takeIf { it.isNotBlank() }?.let { add("NOTE:${escape(it)}") }
        add("CATEGORIES:${contact.category.name}")
        add("END:VCARD")
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace("\r", "\\n")

    /** Pliage conservateur (caractères) : toute ligne repliée est dépliée par tout parseur vCard. */
    private fun fold(line: String): List<String> {
        if (line.length <= MAX_LINE_LENGTH) return listOf(line)
        val out = mutableListOf(line.take(MAX_LINE_LENGTH))
        var rest = line.drop(MAX_LINE_LENGTH)
        while (rest.isNotEmpty()) {
            out += " " + rest.take(MAX_LINE_LENGTH - 1)
            rest = rest.drop(MAX_LINE_LENGTH - 1)
        }
        return out
    }

    // ==================== Décodage ====================

    fun parse(text: String, maxCards: Int = MAX_CARDS): List<Draft> {
        val lines = unfold(text)
        val drafts = mutableListOf<Draft>()
        var current: MutableMap<String, String>? = null
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.equals("BEGIN:VCARD", ignoreCase = true) -> current = mutableMapOf()
                line.equals("END:VCARD", ignoreCase = true) -> {
                    current?.let { card -> toDraft(card)?.let { drafts += it } }
                    current = null
                    if (drafts.size >= maxCards) return drafts
                }
                current != null -> {
                    val sep = line.indexOf(':')
                    if (sep > 0) {
                        val key = line.substring(0, sep).substringBefore(';').uppercase()
                        val value = unescape(line.substring(sep + 1)).trim()
                        if (value.isNotEmpty() && key !in current) current[key] = value
                    }
                }
            }
        }
        return drafts
    }

    /** Normalise CRLF/CR puis fusionne les lignes continuées (espace/tabulation en tête). */
    private fun unfold(text: String): List<String> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val out = mutableListOf<String>()
        normalized.split('\n').forEach { line ->
            if ((line.startsWith(" ") || line.startsWith("\t")) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + line.drop(1)
            } else {
                out += line
            }
        }
        return out
    }

    private fun unescape(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n', 'N' -> append('\n')
                    else -> append(next)
                }
                i += 2
            } else {
                append(c)
                i += 1
            }
        }
    }

    private fun toDraft(card: Map<String, String>): Draft? {
        val name = card["FN"]?.takeIf { it.isNotBlank() }
            ?: card["N"]?.let { nameFromN(it) }
            ?: return null
        if (name.isBlank()) return null
        return Draft(
            name = name.trim(),
            phone = card["TEL"]?.takeIf { it.isNotBlank() },
            email = card["EMAIL"]?.takeIf { it.isNotBlank() },
            organization = card["ORG"]?.takeIf { it.isNotBlank() },
            notes = card["NOTE"]?.takeIf { it.isNotBlank() },
            category = card["CATEGORIES"]?.let { mapCategory(it) },
        )
    }

    /** N = famille;prénom;… → « prénom famille » (champs vides ignorés). */
    private fun nameFromN(value: String): String? {
        val parts = splitUnescaped(value).map { it.trim() }
        val family = parts.getOrElse(0) { "" }
        val given = parts.getOrElse(1) { "" }
        val full = listOf(given, family).filter { it.isNotBlank() }.joinToString(" ")
        return full.ifBlank { null }
    }

    private fun splitUnescaped(value: String): List<String> {
        val out = mutableListOf(StringBuilder())
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c == '\\' && i + 1 < value.length -> { out.last().append(value[i + 1]); i += 2 }
                c == ';' -> { out += StringBuilder(); i += 1 }
                else -> { out.last().append(c); i += 1 }
            }
        }
        return out.map { it.toString() }
    }

    private fun mapCategory(raw: String): ContactCategory? {
        val first = raw.split(',').firstOrNull()?.trim().orEmpty()
        val key = Normalizer.normalize(first, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .uppercase()
        return when (key) {
            "VETERINARIAN", "VETERINAIRE", "VET" -> ContactCategory.VETERINARIAN
            "ADVISOR", "CONSEILLER" -> ContactCategory.ADVISOR
            "SUPPLIER", "FOURNISSEUR" -> ContactCategory.SUPPLIER
            "BUYER", "ACHETEUR", "CLIENT" -> ContactCategory.BUYER
            "LABORATORY", "LABORATOIRE", "LAB" -> ContactCategory.LABORATORY
            "COOPERATIVE", "COOP" -> ContactCategory.COOPERATIVE
            "OTHER", "AUTRE" -> ContactCategory.OTHER
            else -> null
        }
    }
}