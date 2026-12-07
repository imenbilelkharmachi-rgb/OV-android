package com.ovigest.core.sync.apply

/** Tampon local d'une ligne (colonnes SyncStamped). */
data class LocalStamp(
    val updatedAtMillis: Long,
    val updatedByDeviceId: String,
    val syncVersion: Long,
    val deleted: Boolean,
)

/** Tampon d'un changement distant. */
data class RemoteStamp(
    val updatedAtMillis: Long,
    val deviceId: String,
    val version: Long,
    val deleted: Boolean,
)

/**
 * Connaissance mutuelle au DÉBUT de la direction de tirage :
 * - lastSentLocalVersion : ce que le pair a accusé avoir reçu de NOUS ;
 * - lastReceivedRemoteVersion : ce que nous avons de LUI.
 * Deux écritures au-delà de ces bases = édition concurrente → conflit conservé.
 */
data class Baselines(
    val lastSentLocalVersion: Long,
    val lastReceivedRemoteVersion: Long,
    val myDeviceId: String,
)

sealed interface Decision {
    data object Apply : Decision
    data object Skip : Decision
    data object ConflictKeepLocal : Decision
    data object ConflictApplyRemote : Decision
}

/**
 * Politique LWW déterministe + détection de concurrence. PURE : testée sur JVM.
 * Ordre total identique sur les deux appareils (horodatage puis deviceId),
 * donc convergence garantie même sans coordination.
 */
object ConflictPolicy {

    fun decide(local: LocalStamp?, remote: RemoteStamp, base: Baselines): Decision {
        if (local == null) return Decision.Apply
        // Écho / stale du même auteur : la version par appareil est monotone.
        if (local.updatedByDeviceId == remote.deviceId) {
            return if (local.syncVersion >= remote.version) Decision.Skip else Decision.Apply
        }
        val remoteWins = remote.updatedAtMillis > local.updatedAtMillis ||
            (remote.updatedAtMillis == local.updatedAtMillis && remote.deviceId > local.updatedByDeviceId)
        val concurrent = local.updatedByDeviceId == base.myDeviceId &&
            local.syncVersion > base.lastSentLocalVersion &&
            remote.version > base.lastReceivedRemoteVersion
        return when {
            concurrent && remoteWins -> Decision.ConflictApplyRemote
            concurrent -> Decision.ConflictKeepLocal
            remoteWins -> Decision.Apply
            else -> Decision.Skip
        }
    }
}