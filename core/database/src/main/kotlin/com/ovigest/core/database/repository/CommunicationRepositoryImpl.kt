package com.ovigest.core.database.repository

import androidx.room.withTransaction
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.dao.CommunicationDao
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.repository.CommunicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommunicationRepositoryImpl @Inject constructor(
    private val dao: CommunicationDao,
    private val clock: AppClock,
    private val database: OvigestDatabase,
) : CommunicationRepository {

    override fun observeContacts(): Flow<List<Contact>> =
        dao.observeContacts().map { list -> list.map { it.toDomain() } }

    override fun observeContact(id: String): Flow<Contact?> =
        dao.observeContact(id).map { it?.toDomain() }

    /**
     * CORRECTIF DB‑6 — upsert ATOMIQUE. L'ancien « update puis insert » hors transaction
     * laissait deux créations concurrentes du même id faire update=0 des deux côtés, puis
     * deux insert (le second ABORT → échec « unexpected »). La transaction Room sérialise
     * les écritures : le second upsert voit la ligne du premier et fait un update.
     * Aucune dépendance à un upsert Room récent ; sémantique métier inchangée.
     */
    override suspend fun saveContact(contact: Contact): AppResult<Contact> = appResultOf {
        if (contact.name.isBlank()) throw AppException(appError("comm_contact_name", "comm_error_contact_name"))
        val saved = contact.copy(
            name = contact.name.trim(),
            phone = contact.phone?.trim()?.ifBlank { null },
            email = contact.email?.trim()?.ifBlank { null },
            organization = contact.organization?.trim()?.ifBlank { null },
            notes = contact.notes?.trim()?.ifBlank { null },
            updatedAt = clock.now(),
        )
        database.withTransaction {
            if (dao.updateContact(saved.toEntity()) == 0) dao.insertContact(saved.toEntity())
        }
        saved
    }

    override suspend fun deleteContact(id: String): AppResult<Unit> = appResultOf {
        dao.softDeleteContact(id, clock.now().toEpochMilli())
    }

    override fun observeExchanges(): Flow<List<Exchange>> =
        dao.observeExchanges().map { list -> list.map { it.toDomain() } }

    override fun observeExchangesForContact(contactId: String): Flow<List<Exchange>> =
        dao.observeExchangesForContact(contactId).map { list -> list.map { it.toDomain() } }

    override suspend fun recordExchange(exchange: Exchange): AppResult<Exchange> = appResultOf {
        if (exchange.subject.isBlank()) throw AppException(appError("comm_subject", "comm_error_subject"))
        val saved = exchange.copy(subject = exchange.subject.trim(), notes = exchange.notes?.trim()?.ifBlank { null })
        dao.insertExchange(saved.toEntity())
        saved
    }

    override suspend fun deleteExchange(id: String): AppResult<Unit> = appResultOf {
        dao.softDeleteExchange(id, clock.now().toEpochMilli())
    }

    override fun observeMedia(): Flow<List<CommMedia>> =
        dao.observeMedia().map { list -> list.map { it.toDomain() } }

    override fun observeMediaForAnimal(animalId: String): Flow<List<CommMedia>> =
        dao.observeMediaForAnimal(animalId).map { list -> list.map { it.toDomain() } }

    override suspend fun addMedia(media: CommMedia): AppResult<CommMedia> = appResultOf {
        dao.insertMedia(media.toEntity())
        media
    }

    override suspend fun linkMediaToExchange(mediaIds: List<String>, exchangeId: String): AppResult<Unit> = appResultOf {
        if (mediaIds.isNotEmpty()) dao.linkMediaToExchange(mediaIds, exchangeId)
    }

    override suspend fun deleteMedia(id: String): AppResult<Unit> = appResultOf {
        dao.softDeleteMedia(id, clock.now().toEpochMilli())
    }
}