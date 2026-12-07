package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.PartnerEntity
import com.ovigest.core.database.entity.TransactionEntity
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/** Projection d'agrégat : total par catégorie sur une période. */
data class CategoryTotalRow(val category: TransactionCategory, val total: Double)

@Dao
interface EconomicsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(entity: TransactionEntity)

    @Update suspend fun updateTransaction(entity: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getTransaction(id: String): TransactionEntity?

    @Query("UPDATE transactions SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteTransaction(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY transactionDate DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND transactionDate BETWEEN :from AND :to ORDER BY transactionDate DESC")
    fun observeTransactionsBetween(from: LocalDate, to: LocalDate): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY transactionDate DESC")
    fun observeTransactionsForAnimal(animalId: String): Flow<List<TransactionEntity>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE deletedAt IS NULL AND type = :type AND transactionDate BETWEEN :from AND :to")
    fun observeTotal(type: TransactionType, from: LocalDate, to: LocalDate): Flow<Double>

    @Query("SELECT category, SUM(amount) AS total FROM transactions WHERE deletedAt IS NULL AND type = :type AND transactionDate BETWEEN :from AND :to GROUP BY category ORDER BY total DESC")
    fun observeCategoryTotals(type: TransactionType, from: LocalDate, to: LocalDate): Flow<List<CategoryTotalRow>>

    @Query("SELECT COUNT(*) FROM transactions WHERE partnerId = :partnerId AND deletedAt IS NULL")
    suspend fun countActiveTransactionsForPartner(partnerId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPartner(entity: PartnerEntity)

    @Update suspend fun updatePartner(entity: PartnerEntity)

    @Query("SELECT * FROM partners WHERE id = :id")
    suspend fun getPartner(id: String): PartnerEntity?

    @Query("UPDATE partners SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeletePartner(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM partners WHERE deletedAt IS NULL ORDER BY name")
    fun observePartners(): Flow<List<PartnerEntity>>
}