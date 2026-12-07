package com.ovigest.core.database.entity

import java.time.Instant

/**
 * Contrat commun à toutes les entités synchronisables.
 * - soft delete : [deletedAt] + [deletedByDeviceId] (tombstone), jamais de DELETE physique
 *   avant purge contrôlée par la synchronisation ;
 * - [syncVersion] : version monotone PAR appareil (compteur local) ;
 * - [updatedByDeviceId] : dernier appareil écrivain (résolution de conflits).
 */
interface SyncStamped {
    val createdAt: Instant
    val updatedAt: Instant
    val deletedAt: Instant?
    val deletedByDeviceId: String?
    val syncVersion: Long
    val updatedByDeviceId: String
}