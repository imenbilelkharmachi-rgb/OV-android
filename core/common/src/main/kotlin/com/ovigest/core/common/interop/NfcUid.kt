package com.ovigest.core.common.interop

/**
 * LOT INTEROP — normalisation des identifiants de badges NFC/RFID.
 * Deux formes hexadécimales valides se comparent après normalisation (casse, séparateurs) ;
 * sinon repli sur l'égalité exacte insensible à la casse (codes décimaux propriétaires).
 */
object NfcUid {
    /** Forme canonique d'un UID brut : hexadécimal MAJUSCULE, sans séparateur. */
    fun format(uid: ByteArray): String =
        uid.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }

    /** Normalise une chaîne hex (séparateurs tolérés) ; null si non conforme. */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw.filterNot { it == ':' || it == ' ' || it == '-' || it == '.' || it == '\u00A0' || it == '\t' || it == '\n' || it == '\r' }
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        if (!cleaned.all { it in "0123456789abcdefABCDEF" }) return null
        return cleaned.uppercase()
    }

    /** Un code stocké correspond-il au badge scanné ? */
    fun matches(stored: String?, scanned: String): Boolean {
        if (stored.isNullOrBlank() || scanned.isBlank()) return false
        val a = normalize(stored)
        val b = normalize(scanned)
        if (a != null && b != null) return a == b
        return stored.trim().equals(scanned.trim(), ignoreCase = true)
    }
}