package com.ovigest.core.common.id

/**
 * Identité stable de l'appareil (UUID). Sert au versionnage sync, tombstones et changelog.
 * Implémentation dans core/database (2A) ; ne doit JAMAIS être écrasée par une restauration.
 */
interface DeviceIdProvider {
    suspend fun deviceId(): String
}