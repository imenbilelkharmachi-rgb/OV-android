package com.ovigest.core.backup

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.entity.BackupHistoryEntity
import com.ovigest.core.database.entity.SyncChangelogEntity
import com.ovigest.core.datastore.SettingsSnapshotStore
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.security.AuditOperations
import com.ovigest.core.security.AuditOutcome
import com.ovigest.core.security.SecurityAuditLog
import com.ovigest.core.security.Sha256
import com.ovigest.core.storage.PrivateStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Métadonnée d'une sauvegarde locale (mappée depuis backup_history). */
data class BackupRecord(
    val id: String,
    val fileName: String,
    val relativePath: String,
    val kind: BackupKind,
    val createdAt: Instant,
    val sizeBytes: Long,
    val sha256: String,
    val schemaVersion: Int,
)

data class BackupInspection(val header: BackupHeader, val manifest: BackupManifest)

sealed interface BackupSource {
    data class Local(val relativePath: String) : BackupSource
    data class External(val uri: Uri) : BackupSource
}

sealed interface RestoreSelection {
    /** Remplacement complet (procédure contrôlée + sauvegarde de sécurité automatique). */
    data object Full : RestoreSelection
    /** Fusion par identifiant des domaines choisis. */
    data class Selective(val domains: Set<BackupDomain>) : RestoreSelection
    /** Application d'une archive incrémentale (idempotent). */
    data object ApplyIncremental : RestoreSelection
}

data class RestoreReport(val rowsRestored: Int, val filesRestored: Int, val tables: Map<String, Int>)


@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: OvigestDatabase,
    private val storage: PrivateStorage,
    private val settings: SettingsSnapshotStore,
    private val keys: BackupKeyManager,
    private val audit: SecurityAuditLog,
    private val clock: AppClock,
    private val deviceIdProvider: DeviceIdProvider,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    // ==================== Historique ====================
    fun observeHistory(): Flow<List<BackupRecord>> =
        database.backupDao().observeHistory().map { list ->
            list.filter { it.success }.map { it.toRecord() }
        }

    private fun BackupHistoryEntity.toRecord() = BackupRecord(
        id = id, fileName = File(filePath).name, relativePath = filePath,
        kind = runCatching { BackupKind.valueOf(kind) }.getOrDefault(BackupKind.FULL),
        createdAt = createdAt, sizeBytes = sizeBytes, sha256 = sha256, schemaVersion = schemaVersion,
    )

    // ==================== Création ====================
    /** Sauvegarde manuelle portable (mot de passe). Le tableau est effacé après usage. */
    suspend fun createManualBackup(password: CharArray, incremental: Boolean): AppResult<BackupRecord> =
        createBackup(password, if (incremental) BackupKind.INCREMENTAL else BackupKind.FULL)

    /** Sauvegarde automatique : clé liée à l'appareil, rétention 7, sans mot de passe. */
    suspend fun createAutomaticBackup(): AppResult<BackupRecord> = appResultOf {
        val result = createBackup(null, BackupKind.AUTO)
        when (result) {
            is AppResult.Success -> {
                settings.setLastAutoBackupAt(clock.now().toEpochMilli())
                prune(BackupKind.AUTO, BackupFormat.AUTO_RETENTION)
                result.data
            }
            is AppResult.Failure -> throw AppException(result.error)
        }
    }

    private suspend fun createBackup(password: CharArray?, kind: BackupKind): AppResult<BackupRecord> = appResultOf {
        withContext(io) {
            val staging = File(storage.tempDir, "stage-${newUuid()}").apply { mkdirs() }
            val tempArchive = File(storage.backupsDir, ".tmp-${newUuid()}.${BackupFormat.EXTENSION}")
            var key: ByteArray? = null
            try {
                val deviceId = deviceIdProvider.deviceId()
                val incremental = kind == BackupKind.INCREMENTAL
                val baseVersion = settings.backupCursor()

                var maxVersion = 0L
                val manifest = database.withTransaction {
                    maxVersion = database.syncDao().maxLocalVersion(deviceId) ?: 0L
                    if (incremental && maxVersion <= baseVersion) {
                        throw AppException(appError("backup_no_changes", "error_backup_no_changes"))
                    }
                    if (incremental) {
                        stageIncremental(staging, deviceId, baseVersion, maxVersion)
                    } else {
                        stageFull(staging)
                    }
                }
                val setup = if (password != null) keys.createPasswordKey(password) else keys.createDeviceKey()
                key = setup.key
                val header = BackupHeader(
                    kind = kind,
                    keyMode = if (password != null) BackupKeyMode.PASSWORD else BackupKeyMode.DEVICE,
                    kdf = setup.kdf,
                    wrappedKeyBase64 = setup.wrappedKeyBase64,
                    createdAtEpochMillis = clock.now().toEpochMilli(),
                    deviceId = deviceId,
                    schemaVersion = OvigestDatabase.SCHEMA_VERSION,
                    appVersion = appVersion(),
                    fromVersion = if (incremental) baseVersion else null,
                    toVersion = if (incremental) maxVersion else null,
                )
                writeArchive(tempArchive, header, setup.key, staging, manifest)
                val finalName = "backup-${kind.name.lowercase()}-${System.currentTimeMillis()}-${newUuid().take(8)}.${BackupFormat.EXTENSION}"
                val finalFile = File(storage.backupsDir, finalName)
                if (!tempArchive.renameTo(finalFile)) {
                    tempArchive.copyTo(finalFile, overwrite = true)
                    tempArchive.delete()
                }
                val record = BackupHistoryEntity(
                    id = newUuid(), createdAt = clock.now(),
                    filePath = "backups/$finalName", sizeBytes = finalFile.length(),
                    sha256 = Sha256.ofFile(finalFile), schemaVersion = OvigestDatabase.SCHEMA_VERSION,
                    appVersion = appVersion(), kind = kind.name, success = true, error = null,
                )
                database.backupDao().insert(record)
                // A2 : le curseur incrémental PORTABLE n'avance que pour les sauvegardes
                // à mot de passe. Une AUTO (clé d'appareil) ne doit jamais créer de trou
                // dans une chaîne incrémentale transférable sur un autre appareil.
                if (password != null) settings.setBackupCursor(maxVersion)
                if (kind == BackupKind.PRE_RESTORE) prune(BackupKind.PRE_RESTORE, BackupFormat.PRE_RESTORE_RETENTION)
                audit.record(AuditOperations.BACKUP_EXPORT, AuditOutcome.SUCCESS, kind.name)
                record.toRecord()
            } catch (t: Throwable) {
                tempArchive.delete()
                runCatching {
                    database.backupDao().insert(
                        BackupHistoryEntity(
                            id = newUuid(), createdAt = clock.now(), filePath = "", sizeBytes = 0,
                            sha256 = "", schemaVersion = OvigestDatabase.SCHEMA_VERSION,
                            appVersion = appVersion(), kind = kind.name, success = false,
                            error = (t as? AppException)?.error?.code ?: "unexpected",
                        ),
                    )
                }
                audit.record(AuditOperations.BACKUP_EXPORT, AuditOutcome.FAILURE, kind.name)
                throw t
            } finally {
                staging.deleteRecursively()
                key?.fill(0)
                password?.fill('\u0000')
            }
        }
    }

    /** Staging complet : toutes les tables métier (snapshot transactionnel) + fichiers + réglages. */
    private suspend fun stageFull(staging: File): BackupManifest {
        val counts = LinkedHashMap<String, Int>()
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            BackupTables.ORDERED.forEach { table ->
                val dump = TableCodec.dumpTable(db, table)
                counts[table] = dump.rows.size
                writeJson(File(staging, "${BackupFormat.DB_PREFIX}$table.json"), TableDump.serializer(), dump)
            }
        }
        val fileCount = stageAttachmentFiles(staging) { true }
        File(staging, BackupFormat.SETTINGS_ENTRY).writeText(settings.export(), Charsets.UTF_8)
        return buildManifest(staging, counts, fileCount)
    }

    /** Staging incrémental : fenêtre du changelog + snapshots des lignes touchées + fichiers nouveaux. */
    private suspend fun stageIncremental(staging: File, deviceId: String, base: Long, max: Long): BackupManifest {
        val changes = ArrayList<com.ovigest.core.database.entity.SyncChangelogEntity>()
        var after = base
        while (true) {
            val page = database.syncDao().changesSince(deviceId, after, 500)
            if (page.isEmpty()) break
            changes += page
            after = page.last().version
        }
        val touchedIds = changes.map { it.entityId }.toSet()
        val counts = LinkedHashMap<String, Int>()
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            BackupTables.ORDERED.filter { it != "sync_changelog" }.forEach { table ->
                val dump = TableCodec.dumpRowsByIds(db, table, touchedIds)
                if (dump != null) {
                    counts[table] = dump.rows.size
                    writeJson(File(staging, "${BackupFormat.DB_PREFIX}$table.json"), TableDump.serializer(), dump)
                }
            }
            val changelog = TableCodec.dump(
                db,
                "SELECT * FROM sync_changelog WHERE deviceId = ? AND version > ? AND version <= ? ORDER BY version",
                listOf(deviceId, base, max),
            )
            counts["sync_changelog"] = changelog.rows.size
            writeJson(File(staging, BackupFormat.CHANGELOG_ENTRY), TableDump.serializer(), changelog)
        }
        val fileCount = stageAttachmentFiles(staging) { it in touchedIds }
        return buildManifest(staging, counts, fileCount)
    }

    private suspend fun stageAttachmentFiles(staging: File, include: (String) -> Boolean): Int {
        var count = 0
        database.attachmentDao().allActive().forEach { attachment ->
            if (!include(attachment.id)) return@forEach
            val source = runCatching { storage.resolve(attachment.relativePath) }.getOrNull() ?: return@forEach
            if (!source.isFile) return@forEach // binaire absent : toléré ici pour ne pas bloquer la sauvegarde ;
            // la restauration refuse explicitement si le fichier reste introuvable (validateAttachmentPayloads).
            val target = File(staging, BackupFormat.FILES_PREFIX + attachment.relativePath)
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            count++
        }
        return count
    }

    private fun buildManifest(staging: File, counts: Map<String, Int>, fileCount: Int): BackupManifest {
        val entries = staging.walkTopDown().filter { it.isFile }.map { file ->
            BackupEntryInfo(
                name = file.relativeTo(staging).path.replace('\\', '/'),
                sizeBytes = file.length(),
                sha256 = Sha256.ofFile(file),
            )
        }.sortedBy { it.name }.toList()
        val manifest = BackupManifest(entries, counts, fileCount)
        writeJson(File(staging, BackupFormat.MANIFEST_ENTRY), BackupManifest.serializer(), manifest)
        return manifest
    }

    private fun writeArchive(target: File, header: BackupHeader, key: ByteArray, staging: File, manifest: BackupManifest) {
        FileOutputStream(target).use { out ->
            val writer = BackupArchiveWriter(out, BackupJson.instance.encodeToString(BackupHeader.serializer(), header), key)
            val manifestFile = File(staging, BackupFormat.MANIFEST_ENTRY)
            manifestFile.inputStream().use { writer.writeEntry(BackupFormat.MANIFEST_ENTRY, manifestFile.length(), it) }
            manifest.entries.forEach { info ->
                val file = File(staging, info.name)
                file.inputStream().use { writer.writeEntry(info.name, info.sizeBytes, it) }
            }
            writer.finish()
        }
    }

    // ==================== Inspection / vérification ====================
    /** Lecture du header + manifest uniquement (aperçu rapide avant restauration). */
    suspend fun inspect(source: BackupSource, password: CharArray?): AppResult<BackupInspection> = appResultOf {
        withContext(io) {
            openSource(source).use { input ->
                val din = DataInputStream(input)
                val (header, hash) = BackupArchiveReader.readHeader(din)
                validateSchema(header)
                var key: ByteArray? = null
                try {
                    key = keys.unwrap(header, password)
                    val reader = BackupArchiveReader(din, key, hash)
                    val first = reader.nextEntry()
                        ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
                    if (first.name != BackupFormat.MANIFEST_ENTRY) {
                        throw AppException(appError("backup_invalid", "error_backup_invalid"))
                    }
                    val buffer = ByteArrayOutputStream()
                    BackupArchiveReader.copyExactly(reader.content, first.size, buffer)
                    val manifest = BackupJson.instance.decodeFromString(BackupManifest.serializer(), buffer.toString("UTF-8"))
                    BackupInspection(header, manifest)
                } finally {
                    key?.fill(0)
                    password?.fill('\u0000')
                }
            }
        }
    }

    /** Vérification INTÉGRALE : déchiffrement + checksums de toutes les entrées, sans rien appliquer. */
    suspend fun verify(source: BackupSource, password: CharArray?): AppResult<BackupInspection> = appResultOf {
        withContext(io) {
            val staging = File(storage.tempDir, "verify-${newUuid()}").apply { mkdirs() }
            try {
                stageVerified(source, password, staging)
            } finally {
                staging.deleteRecursively()
            }
        }
    }

    // ==================== Restauration ====================
    suspend fun restore(source: BackupSource, password: CharArray?, selection: RestoreSelection): AppResult<RestoreReport> =
        appResultOf {
            withContext(io) {
                val staging = File(storage.tempDir, "restore-${newUuid()}").apply { mkdirs() }
                try {
                    val inspection = stageVerified(source, password, staging)
                    val header = inspection.header
                    val incremental = header.kind == BackupKind.INCREMENTAL
                    if (incremental != (selection is RestoreSelection.ApplyIncremental)) {
                        throw AppException(appError("backup_kind_mismatch", "error_backup_kind_mismatch"))
                    }
                    // CORRECTIF RESTORE-FILES — validation sémantique AVANT toute mutation (y compris
                    // la sauvegarde de sécurité) : plus aucun succès partiel silencieux avec des
                    // pièces jointes actives dont le binaire est introuvable.
                    validateAttachmentPayloads(staging, selection)
                    // Sauvegarde de sécurité OBLIGATOIRE avant toute modification (procédure contrôlée).
                    val safety = createBackup(password, BackupKind.PRE_RESTORE)
                    if (safety is AppResult.Failure) {
                        throw AppException(appError("backup_safety_failed", "error_backup_safety_failed"))
                    }
                    // B3 : capture du plancher de versions LOCAL avant remplacement du changelog.
                    // Une restauration complète ne doit jamais faire régresser le compteur sync
                    // de CET appareil (réutilisation de versions → skip définitif par les pairs).
                    val deviceId = deviceIdProvider.deviceId()
                    val preservedLocalVersion = if (selection is RestoreSelection.Full) {
                        database.syncDao().maxLocalVersion(deviceId) ?: 0L
                    } else {
                        0L
                    }
                    // CORRECTIF RESTORE-ATOMIC — les fichiers sont copiés de façon ADDITIVE
                    // (chemins UUID, aucune collision) AVANT le commit de la base. La base est
                    // committée en dernier ; les orphelins ne sont purgés qu'APRES le commit.
                    // Ainsi : échec de copie -> base intacte + anciens fichiers intacts ;
                    // échec du commit -> nouveaux fichiers = orphelins inoffensifs, ancienne
                    // base + anciens fichiers intacts. Plus aucune fenêtre de perte de données.
                    val files = applyFiles(staging, selection)
                    val tables = applyDatabase(staging, selection, deviceId, preservedLocalVersion)
                    if (selection is RestoreSelection.Full) pruneOrphanAttachments()
                    applySettings(staging, selection)
                    // Curseur recalculé pour CET appareil (l'archive peut venir d'un autre).
                    settings.setBackupCursor(database.syncDao().maxLocalVersion(deviceId) ?: 0L)
                    audit.record(AuditOperations.BACKUP_IMPORT, AuditOutcome.SUCCESS, header.kind.name)
                    RestoreReport(tables.values.sum(), files, tables)
                } catch (t: Throwable) {
                    audit.record(AuditOperations.BACKUP_IMPORT, AuditOutcome.FAILURE, null)
                    throw t
                } finally {
                    staging.deleteRecursively()
                    password?.fill('\u0000')
                }
            }
        }

    /** Déchiffre et vérifie TOUTES les entrées vers le staging ; refuse checksums/entrées incohérents. */
    private suspend fun stageVerified(source: BackupSource, password: CharArray?, staging: File): BackupInspection {
        openSource(source).use { input ->
            val din = DataInputStream(input)
            val (header, hash) = BackupArchiveReader.readHeader(din)
            validateSchema(header)
            var key: ByteArray? = null
            try {
                key = keys.unwrap(header, password)
                val reader = BackupArchiveReader(din, key, hash)
                val first = reader.nextEntry()
                    ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
                if (first.name != BackupFormat.MANIFEST_ENTRY) {
                    throw AppException(appError("backup_invalid", "error_backup_invalid"))
                }
                val buffer = ByteArrayOutputStream()
                BackupArchiveReader.copyExactly(reader.content, first.size, buffer)
                val manifest = BackupJson.instance.decodeFromString(BackupManifest.serializer(), buffer.toString("UTF-8"))
                val expected = manifest.entries.associateBy { it.name }
                val seen = mutableSetOf<String>()
                while (true) {
                    val entry = reader.nextEntry() ?: break
                    validateEntryName(entry.name)
                    val info = expected[entry.name]
                        ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
                    val target = File(staging, entry.name)
                    target.parentFile?.mkdirs()
                    val sha = FileOutputStream(target).use { out ->
                        BackupArchiveReader.copyExactly(reader.content, entry.size, out)
                    }
                    if (entry.size != info.sizeBytes || sha != info.sha256) {
                        throw AppException(appError("backup_checksum", "error_backup_checksum"))
                    }
                    seen += entry.name
                }
                if (seen.size != expected.size) {
                    throw AppException(appError("backup_checksum", "error_backup_checksum"))
                }
                return BackupInspection(header, manifest)
            } finally {
                key?.fill(0)
            }
        }
    }


    private suspend fun applyDatabase(
        staging: File,
        selection: RestoreSelection,
        deviceId: String,
        preservedLocalVersion: Long,
    ): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        val support = database.openHelper.writableDatabase
        database.withTransaction {
            support.execSQL("PRAGMA defer_foreign_keys = ON")
            when (selection) {
                is RestoreSelection.Full -> {
                    BackupTables.ORDERED.forEach { table ->
                        support.execSQL("DELETE FROM `$table`")
                        loadDump(staging, "${BackupFormat.DB_PREFIX}$table.json")?.let { dump ->
                            counts[table] = TableCodec.insert(support, table, dump, SQLiteDatabase.CONFLICT_ABORT)
                        }
                    }
                    val archiveMax = database.syncDao().maxLocalVersion(deviceId) ?: 0L
                    if (preservedLocalVersion > archiveMax) {
                        database.syncDao().insertChange(
                            SyncChangelogEntity(
                                id = newUuid(),
                                entityType = FLOOR_ENTITY_TYPE,
                                entityId = FLOOR_ENTITY_ID,
                                operation = SyncOperation.UPDATE,
                                payload = null,
                                deviceId = deviceId,
                                version = preservedLocalVersion + 1,
                                createdAt = clock.now(),
                            ),
                        )
                    }
                }
                is RestoreSelection.Selective -> {
                    BackupTables.tablesFor(selection.domains).forEach { table ->
                        loadDump(staging, "${BackupFormat.DB_PREFIX}$table.json")?.let { dump ->
                            counts[table] = TableCodec.upsert(support, table, dump)
                        }
                    }
                }
                is RestoreSelection.ApplyIncremental -> {
                    BackupTables.ORDERED.filter { it != "sync_changelog" }.forEach { table ->
                        loadDump(staging, "${BackupFormat.DB_PREFIX}$table.json")?.let { dump ->
                            counts[table] = TableCodec.upsert(support, table, dump)
                        }
                    }
                    loadDump(staging, BackupFormat.CHANGELOG_ENTRY)?.let { dump ->
                        counts["sync_changelog"] = TableCodec.insert(support, "sync_changelog", dump, SQLiteDatabase.CONFLICT_IGNORE)
                    }
                }
            }
            support.query("PRAGMA foreign_key_check").use { cursor ->
                if (cursor.moveToFirst()) {
                    throw AppException(appError("restore_dependencies", "error_restore_dependencies"))
                }
            }
        }
        return counts
    }

    /**
     * CORRECTIF RESTORE-ATOMIC — copie ADDITIVE des fichiers de l'archive (overwrite, chemins
     * UUID donc aucune collision avec l'existant). AUCUNE suppression ici : la destruction des
     * anciens fichiers est différée à [pruneOrphanAttachments], APRÈS le commit de la base.
     * Une interruption pendant la copie laisse donc les anciens fichiers intacts.
     */
    private fun applyFiles(staging: File, selection: RestoreSelection): Int {
        val wanted = selection is RestoreSelection.Full ||
            selection is RestoreSelection.ApplyIncremental ||
            (selection is RestoreSelection.Selective && BackupDomain.SUPPORT in selection.domains)
        if (!wanted) return 0
        val staged = File(staging, BackupFormat.ATTACHMENTS_PREFIX)
        if (!staged.isDirectory) return 0
        var count = 0
        staged.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = "attachments/" + file.relativeTo(staged).path.replace('\\', '/')
            val target = storage.resolve(relative) // anti zip-slip
            target.parentFile?.mkdirs()
            file.copyTo(target, overwrite = true)
            count++
        }
        return count
    }

    /**
     * CORRECTIF RESTORE-FILES — chaque ligne `attachments` ACTIVE dumpée dans l'archive doit
     * référencer un binaire présent soit dans l'archive (files/attachments/…), soit DÉJÀ dans le
     * stockage privé (chaîne incrémentale sur l'appareil source, fusion). Le SHA-256 porté par la
     * ligne doit correspondre au binaire de l'archive. Les tombstones (deletedAt non nul) ne
     * requièrent aucun fichier. Sans ce contrôle, une archive produite alors qu'un binaire avait
     * disparu du disque (stageAttachmentFiles tolère l'absence) se restaurait « avec succès » en
     * laissant des références pendantes : perte de données silencieuse. Échec AVANT toute mutation.
     */
    private fun validateAttachmentPayloads(staging: File, selection: RestoreSelection) {
        val dumpsAttachments = selection is RestoreSelection.Full ||
            selection is RestoreSelection.ApplyIncremental ||
            (selection is RestoreSelection.Selective && BackupDomain.SUPPORT in selection.domains)
        if (!dumpsAttachments) return
        val dump = loadDump(staging, "${BackupFormat.DB_PREFIX}attachments.json") ?: return
        val pathIndex = dump.columns.indexOf("relativePath")
        val deletedIndex = dump.columns.indexOf("deletedAt")
        val shaIndex = dump.columns.indexOf("sha256")
        if (pathIndex < 0 || deletedIndex < 0 || shaIndex < 0) {
            throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
        dump.rows.forEach { row ->
            if (row[deletedIndex].t != "n") return@forEach // tombstone : aucun binaire requis
            val relativePath = row[pathIndex].v
                ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
            // Anti zip-slip : resolve applique les MÊMES règles de validation que applyFiles.
            val local = runCatching { storage.resolve(relativePath) }.getOrNull()
                ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
            val staged = File(staging, BackupFormat.FILES_PREFIX + relativePath.replace('\\', '/'))
            if (staged.isFile) {
                if (Sha256.ofFile(staged) != row[shaIndex].v) {
                    throw AppException(appError("backup_invalid", "error_backup_invalid"))
                }
                return@forEach
            }
            if (!local.isFile) {
                throw AppException(appError("backup_file_missing", "error_backup_file_missing"))
            }
        }
    }

    /**
     * CORRECTIF RESTORE-ATOMIC — purge des seuls fichiers NON référencés par les lignes actives
     * restaurées (appelée APRÈS le commit, uniquement pour une restauration complète). Un échec
     * de purge laisse des orphelins inoffensifs : jamais de perte de donnée référencée.
     */
    private suspend fun pruneOrphanAttachments() {
        val referenced = database.attachmentDao().allActive().map { it.relativePath }.toHashSet()
        storage.attachmentsDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = "attachments/" + file.relativeTo(storage.attachmentsDir).path.replace('\\', '/')
            if (relative !in referenced) runCatching { file.delete() }
        }
    }

    private suspend fun applySettings(staging: File, selection: RestoreSelection) {
        val wanted = selection is RestoreSelection.Full ||
            (selection is RestoreSelection.Selective && BackupDomain.SETTINGS in selection.domains)
        val file = File(staging, BackupFormat.SETTINGS_ENTRY)
        if (wanted && file.isFile) settings.import(file.readText(Charsets.UTF_8))
    }

    // ==================== Gestion des archives locales ====================
    suspend fun deleteBackup(id: String): AppResult<Unit> = appResultOf {
        withContext(io) {
            val entity = database.backupDao().getById(id)
                ?: throw AppException(appError("not_found", "error_not_found"))
            if (entity.filePath.isNotBlank()) {
                runCatching { storage.delete(entity.filePath) }
            }
            database.backupDao().deleteById(entity.id)
        }
    }

    /** Partage contrôlé via FileProvider (lecture seule, temporaire) — exportation. */
    fun shareIntent(record: BackupRecord): Intent {
        val file = storage.resolve(record.relativePath)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, record.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, record.fileName)
    }

    private suspend fun prune(kind: BackupKind, keep: Int) {
        val old = database.backupDao().successfulByKind(kind.name).drop(keep)
        old.forEach { entity ->
            runCatching { storage.delete(entity.filePath) }
            database.backupDao().deleteById(entity.id)
        }
    }

    // ==================== Utilitaires ====================
    private fun openSource(source: BackupSource): InputStream = when (source) {
        is BackupSource.Local -> {
            val file = runCatching { storage.resolve(source.relativePath) }.getOrNull()
            if (file == null || !file.isFile) throw AppException(appError("backup_file_missing", "error_backup_file_missing"))
            file.inputStream()
        }
        is BackupSource.External -> context.contentResolver.openInputStream(source.uri)
            ?: throw AppException(appError("backup_file_missing", "error_backup_file_missing"))
    }

    private fun validateSchema(header: BackupHeader) {
        if (header.schemaVersion > OvigestDatabase.SCHEMA_VERSION) {
            throw AppException(appError("backup_schema_newer", "error_backup_schema_newer"))
        }
        if (header.schemaVersion < 1) throw AppException(appError("backup_invalid", "error_backup_invalid"))
    }

    /** Anti zip-slip : seuls les noms du contrat de format sont acceptés. */
    private fun validateEntryName(name: String) {
        val allowed = name == BackupFormat.SETTINGS_ENTRY || name == BackupFormat.CHANGELOG_ENTRY ||
            (name.startsWith(BackupFormat.DB_PREFIX) && name.endsWith(".json")) ||
            name.startsWith(BackupFormat.ATTACHMENTS_PREFIX)
        val segments = name.split('/')
        if (!allowed || name.contains('\\') || segments.any { it.isEmpty() || it == ".." || it == "." }) {
            throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
    }

    private fun loadDump(staging: File, entryName: String): TableDump? {
        val file = File(staging, entryName)
        if (!file.isFile) return null
        return BackupJson.instance.decodeFromString(TableDump.serializer(), file.readText(Charsets.UTF_8))
    }

    private fun <T> writeJson(file: File, serializer: kotlinx.serialization.KSerializer<T>, value: T) {
        file.parentFile?.mkdirs()
        file.writeText(BackupJson.instance.encodeToString(serializer, value), Charsets.UTF_8)
    }

    private fun appVersion(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    private companion object {
        /** Marqueur interne de plancher de versions (B3) — inconnu du registre sync, ignoré par les pairs. */
        const val FLOOR_ENTITY_TYPE = "_sync_floor"
        const val FLOOR_ENTITY_ID = "local_version_floor"
    }
}