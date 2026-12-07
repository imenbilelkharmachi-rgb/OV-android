package com.ovigest.core.security

import android.content.Context
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.time.AppClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Codes d'opérations critiques (identifiants stables, jamais de données métier). */
object AuditOperations {
    const val FILE_IMPORT = "file_import"
    const val BACKUP_EXPORT = "backup_export"
    const val BACKUP_IMPORT = "backup_import"
    const val SYNC_PAIR = "sync_pair"
    const val SYNC_APPLY = "sync_apply"
    const val KEY_DERIVE = "key_derive"
}

object AuditOutcome { const val SUCCESS = "success"; const val FAILURE = "failure" }

data class AuditEntry(val timestamp: Instant, val operation: String, val outcome: String, val detailCode: String?)

/**
 * Journal append-only des opérations critiques, dans noBackupFilesDir (exclu des sauvegardes OS).
 * Format ligne : epochMillis|opération|résultat|codeDétail — AUCUNE donnée sensible (pas d'identifiants
 * métier, pas de noms, pas de montants). Rotation à 1 MiB. Aucun android.util.Log sensible.
 */
@Singleton
class SecurityAuditLog @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun record(operation: String, outcome: String, detailCode: String? = null) = withContext(io) {
        val file = logFile()
        if (file.length() > MAX_BYTES) {
            val previous = File(file.parentFile, "operations.1.log")
            previous.delete()
            file.renameTo(previous)
        }
        logFile().appendText("${clock.now().toEpochMilli()}|$operation|$outcome|${detailCode ?: "-"}\n")
    }

    suspend fun readRecent(limit: Int = 100): List<AuditEntry> = withContext(io) {
        val file = logFile()
        if (!file.exists()) return@withContext emptyList()
        file.readLines().takeLast(limit).mapNotNull { line ->
            val parts = line.split("|", limit = 4)
            if (parts.size < 3) null
            else AuditEntry(
                timestamp = Instant.ofEpochMilli(parts[0].toLongOrNull() ?: return@mapNotNull null),
                operation = parts[1],
                outcome = parts[2],
                detailCode = parts.getOrNull(3)?.takeIf { it != "-" },
            )
        }.reversed()
    }

    private fun logFile(): File {
        val dir = File(context.noBackupFilesDir, "audit").apply { mkdirs() }
        return File(dir, "operations.log")
    }

    private companion object { const val MAX_BYTES = 1_048_576L }
}