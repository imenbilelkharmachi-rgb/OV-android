package com.ovigest.core.sync.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Contrat du protocole de synchronisation OVIGEST v1.
 * Identifiants STABLES (discriminant "t", noms de messages) : ne jamais renommer
 * sans bump de [SyncProtocol.VERSION] et négociation dans le Hello.
 */
object SyncProtocol {
    const val VERSION = 1
    const val SERVICE_ID = "com.ovigest.pro.sync"

    /** Nearby BYTES = 32 Kio max ; marge pour l'enveloppe JSON. */
    const val CONTROL_MAX_BYTES = 28 * 1024
    const val PAGE_TARGET_BYTES = 20 * 1024
    const val PAGE_WINDOW = 400
    const val FILE_BATCH = 50
    const val CONTROL_TIMEOUT_MS = 60_000L
    const val STREAM_TIMEOUT_MS = 180_000L


    const val MAX_PAGE_STREAM_BYTES = 32L * 1024 * 1024
}

/** Changement unitaire du changelog (payload = JSON @Serializable de l'entité, null pour DELETE). */
@Serializable
data class SyncChange(
    val id: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payload: String?,
    val deviceId: String,
    val version: Long,
    val createdAtEpochMillis: Long,
)

@Serializable
data class FilePull(val attachmentId: String, val relativePath: String, val offsetBytes: Long)

@Serializable
sealed interface SyncMessage {
    @Serializable @SerialName("hello")
    data class Hello(
        val deviceId: String,
        val deviceName: String,
        val appVersion: String,
        val schemaVersion: Int,
        val maxLocalVersion: Long,
        val protocolVersion: Int = SyncProtocol.VERSION,
    ) : SyncMessage

    @Serializable @SerialName("hello_ack")
    data class HelloAck(val accepted: Boolean, val reason: String? = null) : SyncMessage

    @Serializable @SerialName("pull")
    data class PullRequest(val sinceVersion: Long) : SyncMessage

    /** L'émetteur a été restauré : le curseur du demandeur est invalide → re-tirage complet. */
    @Serializable @SerialName("pull_reset")
    data object PullReset : SyncMessage

    @Serializable @SerialName("page")
    data class ChangePage(val changes: List<SyncChange>, val lastCursor: Long, val hasMore: Boolean) : SyncMessage

    /** Page trop volumineuse pour un message de contrôle : le flux suivant porte le JSON de la page. */
    @Serializable @SerialName("page_stream")
    data class PageStream(val sizeBytes: Long) : SyncMessage

    @Serializable @SerialName("page_ack")
    data class PageAck(val appliedCursor: Long) : SyncMessage

    @Serializable @SerialName("files_req")
    data class FilesRequest(val files: List<FilePull>) : SyncMessage

    @Serializable @SerialName("file_begin")
    data class FileBegin(
        val attachmentId: String,
        val relativePath: String,
        val sizeBytes: Long,
        val sha256: String,
        val offsetBytes: Long,
    ) : SyncMessage

    @Serializable @SerialName("file_ack")
    data class FileAck(val attachmentId: String, val ok: Boolean) : SyncMessage

    @Serializable @SerialName("file_missing")
    data class FileMissing(val attachmentId: String) : SyncMessage

    @Serializable @SerialName("dir_done")
    data class DirectionDone(val changesApplied: Int, val filesReceived: Int) : SyncMessage

    @Serializable @SerialName("done_ack")
    data object DoneAck : SyncMessage

    @Serializable @SerialName("error")
    data class ProtocolError(val code: String) : SyncMessage
}

object SyncCodec {
    val json: Json = Json {
        classDiscriminator = "t"
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(message: SyncMessage): ByteArray =
        json.encodeToString(SyncMessage.serializer(), message).toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): SyncMessage =
        json.decodeFromString(SyncMessage.serializer(), bytes.decodeToString())

    fun encodePage(page: SyncMessage.ChangePage): ByteArray = encode(page)

    fun decodePage(bytes: ByteArray): SyncMessage.ChangePage =
        json.decodeFromString(SyncMessage.ChangePage.serializer(), bytes.decodeToString())
}

/**
 * Découpage PUR (testable JVM) d'une fenêtre de changelog en pages sous la limite
 * de contrôle. Un changement seul trop gros devient une page isolée (envoyée en flux).
 * L'ordre des versions est strictement préservé ; lastCursor = version du dernier élément.
 */
object ChangePager {
    fun pages(window: List<SyncChange>, windowHasMore: Boolean): List<SyncMessage.ChangePage> {
        if (window.isEmpty()) return emptyList()
        val result = mutableListOf<SyncMessage.ChangePage>()
        var current = mutableListOf<SyncChange>()
        var currentBytes = 64 // enveloppe
        window.forEach { change ->
            val size = SyncCodec.json.encodeToString(SyncChange.serializer(), change)
                .toByteArray(Charsets.UTF_8).size + 8
            if (current.isNotEmpty() && currentBytes + size > SyncProtocol.PAGE_TARGET_BYTES) {
                result += SyncMessage.ChangePage(current.toList(), current.last().version, hasMore = true)
                current = mutableListOf()
                currentBytes = 64
            }
            current += change
            currentBytes += size
        }
        if (current.isNotEmpty()) {
            result += SyncMessage.ChangePage(current.toList(), current.last().version, windowHasMore)
        }
        return result
    }
}