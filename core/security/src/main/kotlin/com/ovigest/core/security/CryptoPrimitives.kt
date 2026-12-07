package com.ovigest.core.security

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM authentifié. Format de sortie : IV(12 octets) || ciphertext+tag(16 octets).
 * [aad] permet de lier le chiffrement à un contexte (ex : manifest de sauvegarde) — LOT 9.
 * Les clés ne sont JAMAIS stockées en clair : Keystore (appareil) ou dérivation mot de passe.
 */
object AesGcm {
    const val KEY_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BITS = 128

    fun encrypt(plaintext: ByteArray, key: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == KEY_BYTES) { "Clé AES-256 requise (32 octets)" }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        aad?.let { cipher.updateAAD(it) }
        return iv + cipher.doFinal(plaintext)
    }

    fun decrypt(ivAndCiphertext: ByteArray, key: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == KEY_BYTES) { "Clé AES-256 requise (32 octets)" }
        require(ivAndCiphertext.size > IV_BYTES) { "Charge chiffrée trop courte" }
        val iv = ivAndCiphertext.copyOfRange(0, IV_BYTES)
        val ciphertext = ivAndCiphertext.copyOfRange(IV_BYTES, ivAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        aad?.let { cipher.updateAAD(it) }
        return cipher.doFinal(ciphertext)
    }
}

/** SHA-256 : intégrité des fichiers importés, sauvegardes et chunks de synchronisation. */
object Sha256 {
    fun hex(bytes: ByteArray): String = digest(bytes).toHex()

     fun ofStream(input: InputStream): String {
         val md = MessageDigest.getInstance("SHA-256")
         val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
         while (true) {
             val read = input.read(buffer)
             if (read == -1) break
             if (read == 0) continue
             md.update(buffer, 0, read)
         }
         return md.digest().toHex()
     }

    fun ofFile(file: File): String = FileInputStream(file).use { ofStream(it) }

    private fun digest(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}