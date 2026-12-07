package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.CommMediaEntity
import com.ovigest.core.database.entity.ContactEntity
import com.ovigest.core.database.entity.ExchangeEntity
import kotlinx.coroutines.flow.Flow

/** LOT COMMUNICATION — interlocuteurs, journal, médiathèque. Suppression logique (pattern deletedAt). */
@Dao
interface CommunicationDao {

    // - Interlocuteurs -
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertContact(entity: ContactEntity)

    @Update
    suspend fun updateContact(entity: ContactEntity): Int

    @Query("SELECT * FROM comm_contacts WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM comm_contacts WHERE id = :id AND deletedAt IS NULL")
    fun observeContact(id: String): Flow<ContactEntity?>

    @Query("UPDATE comm_contacts SET deletedAt = :at, updatedAt = :at WHERE id = :id")
    suspend fun softDeleteContact(id: String, at: Long)

    // - Journal des échanges -
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExchange(entity: ExchangeEntity)

    @Query("SELECT * FROM comm_exchanges WHERE deletedAt IS NULL ORDER BY date DESC")
    fun observeExchanges(): Flow<List<ExchangeEntity>>

    @Query("SELECT * FROM comm_exchanges WHERE contactId = :contactId AND deletedAt IS NULL ORDER BY date DESC")
    fun observeExchangesForContact(contactId: String): Flow<List<ExchangeEntity>>

    @Query("UPDATE comm_exchanges SET deletedAt = :at WHERE id = :id")
    suspend fun softDeleteExchange(id: String, at: Long)

    // - Médiathèque privée -
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMedia(entity: CommMediaEntity)

    @Query("SELECT * FROM comm_media WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeMedia(): Flow<List<CommMediaEntity>>

    @Query("SELECT * FROM comm_media WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeMediaForAnimal(animalId: String): Flow<List<CommMediaEntity>>

    @Query("UPDATE comm_media SET exchangeId = :exchangeId WHERE id IN (:ids)")
    suspend fun linkMediaToExchange(ids: List<String>, exchangeId: String)

    @Query("UPDATE comm_media SET deletedAt = :at WHERE id = :id")
    suspend fun softDeleteMedia(id: String, at: Long)
}