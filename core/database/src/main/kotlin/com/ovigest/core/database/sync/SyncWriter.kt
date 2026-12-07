package com.ovigest.core.database.sync

import androidx.room.withTransaction
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.entity.SyncChangelogEntity
import com.ovigest.core.database.mapper.SyncStamp
import com.ovigest.core.domain.model.SyncOperation
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** JSON des payloads sync/backup : tous les champs encodés (merge champ à champ possible). */
object SyncJson {
    val instance: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = true
    }

    inline fun <reified T> encode(value: T): String = instance.encodeToString(value)
}

/**
 * Cœur des écritures synchronisables.
 * Une transaction = un horodatage + un deviceId + des versions locales monotones,
 * et une ligne de changelog par entité créée/modifiée/supprimée logiquement.
 * Toute exception (dont AppException) annule TOUT (métier + changelog).
 */
@Singleton
class SyncWriter @Inject constructor(
    private val database: OvigestDatabase,
    private val clock: AppClock,
    private val deviceIdProvider: DeviceIdProvider,
    private val versionTracker: SyncVersionTracker,
) {
    suspend fun <R> transaction(block: suspend Tx.() -> R): R {
        val deviceId = deviceIdProvider.deviceId()
        val now = clock.now()
        return database.withTransaction { Tx(now, deviceId).block() }
    }

    inner class Tx(val now: Instant, val deviceId: String) {
        /** Nouvelle version locale + identité d'écrivain pour tamponner une entité. */
        suspend fun stamp(): SyncStamp = SyncStamp(version = versionTracker.next(), deviceId = deviceId)

        suspend fun log(entityType: String, entityId: String, operation: SyncOperation, payload: String?, version: Long) {
            database.syncDao().insertChange(
                SyncChangelogEntity(
                    id = newUuid(),
                    entityType = entityType,
                    entityId = entityId,
                    operation = operation,
                    payload = payload,
                    deviceId = deviceId,
                    version = version,
                    createdAt = now,
                )
            )
        }

        suspend inline fun <reified T> logEntity(
            entityType: String, entityId: String, operation: SyncOperation, entity: T, version: Long,
        ) = log(entityType, entityId, operation, SyncJson.encode(entity), version)
    }
}