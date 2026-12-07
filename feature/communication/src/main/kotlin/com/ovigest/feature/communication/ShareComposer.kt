package com.ovigest.feature.communication

import java.text.Normalizer
import java.util.Locale

/** Préparation PURE du partage (testée JVM) : noms de fichiers, type MIME, sujet, corps. */
object ShareComposer {

    /** Nom de fichier sûr (pattern module Rapports) : minuscules ASCII, [a-z0-9-_], borné. */
    fun sanitizeFileName(raw: String): String {
        val ascii = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        val cleaned = ascii.replace(Regex("[^a-z0-9-_]+"), "-").trim('-').take(60)
        return cleaned.ifBlank { "dossier" }
    }

    /** Type MIME du Intent : précis si homogène, image générique si tout est image, sinon tout type. */
    fun mimeFor(mimes: List<String>): String = when {
        mimes.isEmpty() -> "*/*"
        mimes.distinct().size == 1 -> mimes.first()
        mimes.all { it.startsWith("image/") } -> "image/*"
        else -> "*/*"
    }

    /** Sujet lisible et borné : « Dossier sanitaire — A123, B456 (+2) ». */
    fun subject(title: String, codes: List<String>): String {
        if (codes.isEmpty()) return title
        val shown = codes.take(3).joinToString(", ")
        val extra = if (codes.size > 3) " (+${codes.size - 3})" else ""
        return "$title — $shown$extra"
    }

    fun body(lines: List<String>): String = lines.joinToString("\n")
}