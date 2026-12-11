package com.ovigest.feature.reports

import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.storage.PrivateStorage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bibliothèque des rapports — index JSON dans filesDir/reports (library.json).
 * AUCUNE table Room : pas de migration de schéma (convention du module).
 * Chaque entrée porte le titre, le type, le destinataire, la période, la demande de
 * génération complète (duplication à l'identique), l'état archivé/épinglé et le journal
 * des partages. Les fichiers historiques sans entrée d'index restent visibles
 * (« exports historiques ») : aucune régression sur les exports antérieurs.
 * Rétention : 30 fichiers non protégés ; archivés et épinglés ne sont JAMAIS purgés.
 * Noms validés (aucun séparateur, aucune traversée) avant toute suppression.
 */
@Singleton
class ReportStore @Inject constructor(
    private val storage: PrivateStorage,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    @Serializable
    data class Entry(
        val id: String,
        val fileName: String,
        val title: String,
        val type: ReportType? = null,
        val audience: ReportAudience? = null,
        val format: ReportFormat? = null,
        val periodFrom: String? = null,
        val periodTo: String? = null,
        val createdAtEpochMillis: Long,
        val sizeBytes: Long = 0L,
        val archived: Boolean = false,
        val pinned: Boolean = false,
        val shareCount: Int = 0,
        val lastSharedAtEpochMillis: Long? = null,
        val request: ReportRequest? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    private fun indexFile(): File = File(storage.reportsDir, INDEX_NAME)

    private fun load(): MutableList<Entry> =
        runCatching {
            json.decodeFromString(ListSerializer(Entry.serializer()), indexFile().readText(Charsets.UTF_8))
        }.getOrDefault(emptyList()).toMutableList()

    private fun save(entries: List<Entry>) {
        indexFile().writeText(json.encodeToString(ListSerializer(Entry.serializer()), entries), Charsets.UTF_8)
    }

    /** Entrées + fichiers orphelins (exports historiques), épinglés d'abord puis date décroissante. */
    suspend fun list(): List<Entry> = mutex.withLock {
        withContext(io) {
            val files = storage.reportsDir.listFiles()
                ?.filter { it.isFile && it.name != INDEX_NAME }
                ?.associateBy { it.name }
                ?: emptyMap()
            val indexed = load().filter { it.fileName in files }.toMutableList()
            val known = indexed.map { it.fileName }.toSet()
            files.values.filter { it.name !in known }.forEach { f ->
                indexed += Entry(
                    id = f.name,
                    fileName = f.name,
                    title = f.name,
                    format = formatOf(f.name),
                    createdAtEpochMillis = f.lastModified(),
                    sizeBytes = f.length(),
                )
            }
            indexed.map { e ->
                val f = files[e.fileName]
                if (f != null && f.length() != e.sizeBytes) e.copy(sizeBytes = f.length()) else e
            }.sortedWith(compareByDescending<Entry> { it.pinned }.thenByDescending { it.createdAtEpochMillis })
        }
    }

    suspend fun find(fileName: String): Entry? = list().firstOrNull { it.fileName == fileName }

    suspend fun add(entry: Entry) = mutex.withLock {
        withContext(io) {
            val entries = load()
            entries.removeAll { it.fileName == entry.fileName }
            entries += entry
            save(entries)
        }
    }

    suspend fun update(fileName: String, transform: (Entry) -> Entry) = mutex.withLock {
        withContext(io) {
            val entries = load()
            val i = entries.indexOfFirst { it.fileName == fileName }
            if (i >= 0) {
                entries[i] = transform(entries[i])
                save(entries)
            }
        }
    }

    /** Journal des partages (préparation effective d'un intent de partage). */
    suspend fun recordShare(fileName: String, nowEpochMillis: Long) =
        update(fileName) { it.copy(shareCount = it.shareCount + 1, lastSharedAtEpochMillis = nowEpochMillis) }

    suspend fun delete(fileName: String): Boolean = mutex.withLock {
        withContext(io) {
            if (!isSafeName(fileName)) return@withContext false
            val deleted = File(storage.reportsDir, fileName).delete()
            val entries = load()
            entries.removeAll { it.fileName == fileName }
            save(entries)
            deleted
        }
    }

    /** Rétention : les [RETENTION] fichiers non protégés les plus récents sont conservés. */
    suspend fun prune() = mutex.withLock {
        withContext(io) {
            val entries = load()
            val protectedNames = entries.filter { it.archived || it.pinned }.map { it.fileName }.toSet()
            val candidates = storage.reportsDir.listFiles()
                ?.filter { it.isFile && it.name != INDEX_NAME && it.name !in protectedNames }
                ?.sortedByDescending { it.lastModified() }
                ?: return@withContext
            candidates.drop(RETENTION).forEach { f ->
                f.delete()
                entries.removeAll { it.fileName == f.name }
            }
            save(entries)
        }
    }

    companion object {
        const val RETENTION = 30
        const val INDEX_NAME = "library.json"

        fun isSafeName(name: String): Boolean =
            name.isNotBlank() && name != INDEX_NAME && !name.contains('/') && !name.contains('\\') && !name.contains("..")

        fun formatOf(fileName: String): ReportFormat? =
            ReportFormat.entries.firstOrNull { fileName.lowercase(Locale.ROOT).endsWith("." + it.extension) }
    }
}