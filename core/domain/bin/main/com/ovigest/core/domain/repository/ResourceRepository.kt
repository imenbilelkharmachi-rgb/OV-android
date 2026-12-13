package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.Resource
import kotlinx.coroutines.flow.Flow

/**
 * LOT RESSOURCES — contrat de la bibliothèque de ressources externes.
 * Implémentation Room dans core/database ; écritures transactionnelles journalisées
 * dans le changelog de synchronisation (même politique que AttachmentRepository).
 */
interface ResourceRepository {
    fun observeAll(): Flow<List<Resource>>
    fun observeForOwner(ownerType: String, ownerId: String): Flow<List<Resource>>
    suspend fun getById(id: String): Resource?
    /** Upsert validé (titre, URL http/https, coordonnées bornées, association cohérente). */
    suspend fun saveResource(resource: Resource): AppResult<Resource>
    /** Suppression LOGIQUE (tombstone + changelog). */
    suspend fun deleteResource(id: String): AppResult<Unit>
}