package com.ovigest.core.backup

import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import com.ovigest.core.security.AesGcm
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import javax.crypto.AEADBadTagException

/** Entrée lue : lire EXACTEMENT [size] octets sur [BackupArchiveReader.content] avant nextEntry(). */
data class ArchiveEntry(val name: String, val size: Long)

data class BackupHeaderResult(val header: BackupHeader, val headerHash: ByteArray)

/**
 * Lecture en flux d'une archive .ovgbak. Vérifie : magic, version de format,
 * authentification GCM de chaque chunk (AAD = header || index || final),
 * absence de troncature (chunk final obligatoire) et de réordonnancement.
 * Toute défaillance lève AppException("backup_invalid") — mot de passe erroné
 * et altération sont volontairement indistinguables.
 */
class BackupArchiveReader(
    frames: DataInputStream,
    key: ByteArray,
    headerHash: ByteArray,
) {
    private val payload = ChunkInputStream(frames, key, headerHash)
    private val data = DataInputStream(payload)

    /** Flux du contenu de l'entrée courante. */
    val content: InputStream get() = data

    fun nextEntry(): ArchiveEntry? {
        val nameLength = try {
            data.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (nameLength <= 0 || nameLength > 4096) throw invalid()
        val nameBytes = ByteArray(nameLength)
        data.readFully(nameBytes)
        val size = data.readLong()
        if (size < 0) throw invalid()
        return ArchiveEntry(String(nameBytes, Charsets.UTF_8), size)
    }

    companion object {
        /** Lit et valide l'en-tête ; retourne aussi son SHA-256 (base de l'AAD). */
        fun readHeader(input: DataInputStream): BackupHeaderResult {
            val magic = ByteArray(BackupFormat.MAGIC.size)
            try {
                input.readFully(magic)
            } catch (_: EOFException) {
                throw invalid()
            }
            if (!magic.contentEquals(BackupFormat.MAGIC)) throw invalid()
            val length = input.readInt()
            if (length <= 0 || length > 1 shl 20) throw invalid()
            val bytes = ByteArray(length)
            input.readFully(bytes)
            val header = try {
                BackupJson.instance.decodeFromString(BackupHeader.serializer(), bytes.decodeToString())
            } catch (_: Exception) {
                throw invalid()
            }
            if (header.formatVersion != BackupFormat.FORMAT_VERSION) {
                throw AppException(appError("backup_version", "error_backup_version"))
            }
            return BackupHeaderResult(header, MessageDigest.getInstance("SHA-256").digest(bytes))
        }

        /** Copie exactement [expected] octets en calculant le SHA-256 (vérification d'intégrité). */
        fun copyExactly(input: InputStream, expected: Long, output: OutputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var remaining = expected
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read == -1) throw invalid()
                if (read == 0) continue
                digest.update(buffer, 0, read)
                output.write(buffer, 0, read)
                remaining -= read
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun invalid(): AppException = AppException(appError("backup_invalid", "error_backup_invalid"))
    }
}

/** InputStream déchiffré : consomme les frames [longueur][IV||ct||tag] et sert le clair. */
private class ChunkInputStream(
    private val frames: DataInputStream,
    private val key: ByteArray,
    private val headerHash: ByteArray,
) : InputStream() {
    private var current = ByteArray(0)
    private var position = 0
    private var ended = false
    private var chunkIndex = 0L

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n == -1) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (position >= current.size && !loadNext()) return -1
        val n = minOf(len, current.size - position)
        System.arraycopy(current, position, b, off, n)
        position += n
        return n
    }

    private fun loadNext(): Boolean {
        if (ended) return false
        while (true) {
            val frameLength = try {
                frames.readInt()
            } catch (_: EOFException) {
                // Fin de fichier SANS chunk final authentifié → troncature.
                throw AppException(appError("backup_invalid", "error_backup_invalid"))
            }
            if (frameLength <= AesGcm.IV_BYTES || frameLength > BackupFormat.CHUNK_SIZE + 4096) {
                throw AppException(appError("backup_invalid", "error_backup_invalid"))
            }
            val frame = ByteArray(frameLength)
            frames.readFully(frame)
            val plain = decryptChunk(frame)
            current = plain
            position = 0
            chunkIndex++
            if (plain.isNotEmpty()) return true
            if (ended) return false
            // Chunk vide non final : continuer vers le suivant.
        }
    }

    private fun decryptChunk(frame: ByteArray): ByteArray = try {
        AesGcm.decrypt(frame, key, aad(last = false))
    } catch (_: AEADBadTagException) {
        try {
            val plain = AesGcm.decrypt(frame, key, aad(last = true))
            ended = true
            plain
        } catch (_: AEADBadTagException) {
            throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
    }

    private fun aad(last: Boolean): ByteArray {
        val index = ByteArray(8)
        for (i in 0..7) index[i] = (chunkIndex ushr (56 - 8 * i)).toByte()
        return headerHash + index + byteArrayOf(if (last) 1 else 0)
    }
}