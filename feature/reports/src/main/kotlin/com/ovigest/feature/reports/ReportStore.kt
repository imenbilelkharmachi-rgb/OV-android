package com.ovigest.feature.reports

import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.storage.PrivateStorage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Historique des rapports exportés — lu depuis filesDir/reports (PrivateStorage).
 * AUCUNE table Room : pas de migration de schéma. Rétention 30 fichiers (exporteur).
 * Noms validés (aucun séparateur, aucune traversée) avant toute suppression.
 */
@Singleton
class ReportStore @Inject constructor(
    private val storage: PrivateStorage,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    data class Info(val fileName: String, val sizeBytes: Long, val lastModifiedEpochMillis: Long)

    suspend fun list(): List<Info> = withContext(io) {
        storage.reportsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { Info(it.name, it.length(), it.lastModified()) }
            ?: emptyList()
    }

    suspend fun delete(fileName: String): Boolean = withContext(io) {
        if (!isSafeName(fileName)) return@withContext false
        File(storage.reportsDir, fileName).delete()
    }

    companion object {
        const val RETENTION = 30
        fun isSafeName(name: String): Boolean =
            name.isNotBlank() && !name.contains('/') && !name.contains('\\') && !name.contains("..")
    }
}