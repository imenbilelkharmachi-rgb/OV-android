package com.ovigest.core.sync.files

import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.security.Sha256
import com.ovigest.core.storage.PrivateStorage
import com.ovigest.core.sync.protocol.FilePull
import com.ovigest.core.sync.protocol.SyncMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncFileTransfer @Inject constructor(
    private val storage: PrivateStorage,
    private val database: OvigestDatabase,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private fun partial(id: String): File {
        if (id.isBlank() || id.contains('/') || id.contains('\\') || id.contains("..")) {
            throw AppException(appError("sync_protocol", "error_sync_protocol"))
        }
        return File(storage.syncIncomingDir, "$id.part")
    }

    /** Pièces jointes actives dont le binaire est absent/incomplet localement. */
    suspend fun missing(): List<FilePull> = withContext(io) {
        database.attachmentDao().allActive().mapNotNull { att ->
            val file = runCatching { storage.resolve(att.relativePath) }.getOrNull()
            if (file != null && file.isFile && file.length() == att.sizeBytes) null
            else FilePull(att.id, att.relativePath, partial(att.id).length())
        }
    }


    suspend fun receive(begin: SyncMessage.FileBegin, input: InputStream): Boolean = withContext(io) {
        require(begin.relativePath.startsWith("attachments/")) { "sync_protocol" }
        if (begin.sizeBytes < 0 || begin.offsetBytes < 0 || begin.offsetBytes > begin.sizeBytes) {
            return@withContext false
        }
        val temp = partial(begin.attachmentId)
        if (begin.offsetBytes != temp.length()) {
            temp.delete()
            if (begin.offsetBytes != 0L) return@withContext false
        }
        val remaining = begin.sizeBytes - begin.offsetBytes
        var received = 0L
        var overflow = false
        FileOutputStream(temp, true).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n == -1) break
                received += n
                if (received > remaining) { overflow = true; break }
                out.write(buffer, 0, n)
            }
        }
        if (overflow) { temp.delete(); return@withContext false }
        if (temp.length() != begin.sizeBytes) return@withContext false
        if (Sha256.ofFile(temp) != begin.sha256) { temp.delete(); return@withContext false }
        val target = storage.resolve(begin.relativePath) // anti zip-slip
        target.parentFile?.mkdirs()
        if (!temp.renameTo(target)) { temp.copyTo(target, overwrite = true); temp.delete() }
        true
    }

    /** Côté émetteur : flux à partir de l'offset demandé (reprise). */
    fun openForSend(relativePath: String, offset: Long): InputStream? {
        val file = runCatching { storage.resolve(relativePath) }.getOrNull() ?: return null
        if (!file.isFile || offset > file.length()) return null
        return FileInputStream(file).also { it.channel.position(offset) }
    }

    fun cleanPartial(id: String) { partial(id).delete() }
}