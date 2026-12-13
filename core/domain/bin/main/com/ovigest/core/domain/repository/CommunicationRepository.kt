package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.Exchange
import kotlinx.coroutines.flow.Flow

/** carnet d'interlocuteurs + journal des échanges + médiathèque privée du module Communication. */
interface CommunicationRepository {
    fun observeContacts(): Flow<List<Contact>>
    fun observeContact(id: String): Flow<Contact?>
    suspend fun saveContact(contact: Contact): AppResult<Contact>
    suspend fun deleteContact(id: String): AppResult<Unit>

    fun observeExchanges(): Flow<List<Exchange>>
    fun observeExchangesForContact(contactId: String): Flow<List<Exchange>>
    suspend fun recordExchange(exchange: Exchange): AppResult<Exchange>
    suspend fun deleteExchange(id: String): AppResult<Unit>

    fun observeMedia(): Flow<List<CommMedia>>
    fun observeMediaForAnimal(animalId: String): Flow<List<CommMedia>>
    suspend fun addMedia(media: CommMedia): AppResult<CommMedia>
    suspend fun linkMediaToExchange(mediaIds: List<String>, exchangeId: String): AppResult<Unit>
    suspend fun deleteMedia(id: String): AppResult<Unit>
}