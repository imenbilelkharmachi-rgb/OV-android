package com.ovigest.feature.screenstreaming.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Jeton d'appairage 128 bits, régénéré à CHAQUE session. Comparaison en temps constant. */
object PairingToken {

    const val LENGTH = 22 // base64url sans padding de 16 octets
    private val random = SecureRandom()
    private val format = Regex("[A-Za-z0-9_-]{22}")

    fun generate(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun buildUrl(host: String, port: Int, token: String): String = "http://$host:$port/?t=$token"

    fun isValidFormat(token: String?): Boolean = token != null && format.matches(token)

    fun matches(expected: String, provided: String?): Boolean {
        if (provided == null) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.US_ASCII),
            provided.toByteArray(Charsets.US_ASCII),
        )
    }
}