package com.ovigest.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Contrat du format d'archive .ovgbak v1 (identifiants stables : ne jamais renommer). */
object BackupFormat {
    val MAGIC: ByteArray = "OVGBKUP1".toByteArray(Charsets.US_ASCII)
    const val FORMAT_VERSION = 1
    const val CHUNK_SIZE = 1 shl 20 // 1 Mio de clair par chunk GCM
    const val EXTENSION = "ovgbak"
    const val MANIFEST_ENTRY = "manifest.json"
    const val SETTINGS_ENTRY = "settings.json"
    const val CHANGELOG_ENTRY = "changelog.json"
    const val DB_PREFIX = "db/"
    const val FILES_PREFIX = "files/"
    const val ATTACHMENTS_PREFIX = FILES_PREFIX + "attachments/"
    const val MIN_PASSWORD_LENGTH = 8
    const val AUTO_RETENTION = 7
    const val PRE_RESTORE_RETENTION = 3
}

object BackupJson {
    val instance: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = true
    }
}

enum class BackupKind { FULL, INCREMENTAL, AUTO, PRE_RESTORE }

/** PASSWORD : portable (Argon2id/PBKDF2). DEVICE : clé enveloppée par le Keystore local. */
enum class BackupKeyMode { PASSWORD, DEVICE }

@Serializable
data class BackupKdf(
    val algorithm: String,
    val saltBase64: String,
    val iterations: Int,
    val memoryKb: Int,
    val parallelism: Int,
)

/** En-tête en clair, AUTHENTIFIÉ via l'AAD de chaque chunk (SHA-256 du header). */
@Serializable
data class BackupHeader(
    val formatVersion: Int = BackupFormat.FORMAT_VERSION,
    val kind: BackupKind,
    val keyMode: BackupKeyMode,
    val kdf: BackupKdf? = null,
    val wrappedKeyBase64: String? = null,
    val createdAtEpochMillis: Long,
    val deviceId: String,
    val schemaVersion: Int,
    val appVersion: String,
    /** Incrémental : version locale exclue (base). */
    val fromVersion: Long? = null,
    /** Incrémental : version locale incluse (sommet de la fenêtre). */
    val toVersion: Long? = null,
)

@Serializable
data class BackupEntryInfo(val name: String, val sizeBytes: Long, val sha256: String)

/** Première entrée du flux chiffré : checksums de toutes les autres entrées. */
@Serializable
data class BackupManifest(
    val entries: List<BackupEntryInfo>,
    val tableRowCounts: Map<String, Int> = emptyMap(),
    val fileCount: Int = 0,
)