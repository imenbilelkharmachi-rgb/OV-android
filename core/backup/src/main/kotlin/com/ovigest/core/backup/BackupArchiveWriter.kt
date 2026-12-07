package com.ovigest.core.backup

import com.ovigest.core.security.AesGcm
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * Écrit une archive .ovgbak en FLUX (aucune charge intégrale en mémoire).
 * Chaque chunk de 1 Mio est chiffré AES-256-GCM avec un IV aléatoire et un AAD
 * liant : SHA-256(header) || index du chunk || drapeau final. Le dernier chunk
 * (même vide) authentifie la fin : toute troncature est détectée à la lecture.
 *
 * Flux d'entrées interne : [4B longueur nom][nom UTF-8][8B taille][contenu].
 * Usage : writeEntry(...) pour chaque entrée, puis finish() OBLIGATOIRE.
 */
class BackupArchiveWriter(
    output: OutputStream,
    headerJson: String,
    private val key: ByteArray,
) {
    private val out = DataOutputStream(output)
    private val headerHash: ByteArray
    private val buffer = ByteArray(BackupFormat.CHUNK_SIZE)
    private var buffered = 0
    private var chunkIndex = 0L
    private var finished = false

    init {
        val headerBytes = headerJson.toByteArray(Charsets.UTF_8)
        headerHash = MessageDigest.getInstance("SHA-256").digest(headerBytes)
        out.write(BackupFormat.MAGIC)
        out.writeInt(headerBytes.size)
        out.write(headerBytes)
    }

    fun writeEntry(name: String, size: Long, content: InputStream) {
        check(!finished) { "Archive déjà finalisée." }
        require(size >= 0) { "Taille négative." }
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        feedInt(nameBytes.size)
        feed(nameBytes, nameBytes.size)
        feedLong(size)
        var remaining = size
        val copyBuffer = ByteArray(64 * 1024)
        while (remaining > 0) {
            val read = content.read(copyBuffer, 0, minOf(copyBuffer.size.toLong(), remaining).toInt())
            if (read == -1) throw IllegalStateException("Source tronquée pour l'entrée : $name")
            if (read == 0) continue
            feed(copyBuffer, read)
            remaining -= read
        }
    }

    /** Émet le chunk final authentifié (drapeau last=1) puis flush. */
    fun finish() {
        if (finished) return
        flushChunk(last = true)
        finished = true
        out.flush()
    }

    private fun feedInt(value: Int) {
        feed(byteArrayOf(
            (value ushr 24).toByte(), (value ushr 16).toByte(),
            (value ushr 8).toByte(), value.toByte(),
        ), 4)
    }

    private fun feedLong(value: Long) {
        val bytes = ByteArray(8)
        for (i in 0..7) bytes[i] = (value ushr (56 - 8 * i)).toByte()
        feed(bytes, 8)
    }

    private fun feed(bytes: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val n = minOf(buffer.size - buffered, length - offset)
            System.arraycopy(bytes, offset, buffer, buffered, n)
            buffered += n
            offset += n
            if (buffered == buffer.size) flushChunk(last = false)
        }
    }

    private fun flushChunk(last: Boolean) {
        val aad = headerHash + longBytes(chunkIndex) + byteArrayOf(if (last) 1 else 0)
        val encrypted = AesGcm.encrypt(buffer.copyOf(buffered), key, aad)
        out.writeInt(encrypted.size)
        out.write(encrypted)
        buffered = 0
        chunkIndex++
    }

    private fun longBytes(value: Long): ByteArray {
        val bytes = ByteArray(8)
        for (i in 0..7) bytes[i] = (value ushr (56 - 8 * i)).toByte()
        return bytes
    }
}