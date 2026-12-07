package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ovigest.core.database.entity.MilkDeliveryEntity
import com.ovigest.core.database.entity.MilkRecordEntity
import com.ovigest.core.database.entity.ShearingRecordEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * Production — tontes, traites et (LOT FINAL) livraisons de lait.
 * Toutes les écritures de version passent par SyncWriter : une version PAR entité
 * (paging incrémental `version > after LIMIT n` sûr).
 */
@Dao
interface ProductionDao {
    // ---- Tonte ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShearing(entity: ShearingRecordEntity)

    @Update
    suspend fun updateShearing(entity: ShearingRecordEntity)

    @Query("SELECT * FROM shearing_records WHERE id = :id")
    suspend fun getShearing(id: String): ShearingRecordEntity?

    @Query("UPDATE shearing_records SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteShearing(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM shearing_records WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY shearingDate DESC")
    fun observeShearings(animalId: String): Flow<List<ShearingRecordEntity>>

    @Query("SELECT * FROM shearing_records WHERE deletedAt IS NULL ORDER BY shearingDate DESC")
    fun observeAllShearings(): Flow<List<ShearingRecordEntity>>

    @Query("SELECT * FROM shearing_records WHERE deletedAt IS NULL AND shearingDate BETWEEN :from AND :to ORDER BY shearingDate DESC")
    fun observeShearingsBetween(from: LocalDate, to: LocalDate): Flow<List<ShearingRecordEntity>>

    /** LOT FINAL — pose/dépose du lien de vente (appelé dans la transaction du repository). */
    @Query("UPDATE shearing_records SET saleTransactionId = :saleTransactionId, updatedAt = :now, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun setShearingSale(id: String, saleTransactionId: String?, now: Instant, version: Long, deviceId: String)

    /** LOT FINAL — tontes rattachées à une recette (déliaison à l'annulation de la vente). */
    @Query("SELECT * FROM shearing_records WHERE saleTransactionId = :transactionId AND deletedAt IS NULL")
    suspend fun shearingsForSale(transactionId: String): List<ShearingRecordEntity>

    // ---- Lait ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMilk(entity: MilkRecordEntity)

    @Update
    suspend fun updateMilk(entity: MilkRecordEntity)

    @Query("SELECT * FROM milk_records WHERE id = :id")
    suspend fun getMilk(id: String): MilkRecordEntity?

    @Query("UPDATE milk_records SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteMilk(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM milk_records WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY recordDate DESC")
    fun observeMilk(animalId: String): Flow<List<MilkRecordEntity>>

    @Query("SELECT * FROM milk_records WHERE deletedAt IS NULL ORDER BY recordDate DESC")
    fun observeAllMilk(): Flow<List<MilkRecordEntity>>

    @Query("SELECT * FROM milk_records WHERE deletedAt IS NULL AND recordDate BETWEEN :from AND :to ORDER BY recordDate DESC")
    fun observeMilkBetween(from: LocalDate, to: LocalDate): Flow<List<MilkRecordEntity>>

    // ---- Livraisons (LOT FINAL) ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDelivery(entity: MilkDeliveryEntity)

    @Query("SELECT * FROM milk_deliveries WHERE id = :id")
    suspend fun getDelivery(id: String): MilkDeliveryEntity?

    @Query("UPDATE milk_deliveries SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteDelivery(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM milk_deliveries WHERE deletedAt IS NULL AND deliveryDate BETWEEN :from AND :to ORDER BY deliveryDate DESC")
    fun observeDeliveriesBetween(from: LocalDate, to: LocalDate): Flow<List<MilkDeliveryEntity>>

    @Query("UPDATE milk_deliveries SET transactionId = :transactionId, updatedAt = :now, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun setDeliveryTransaction(id: String, transactionId: String?, now: Instant, version: Long, deviceId: String)

    @Query("SELECT * FROM milk_deliveries WHERE transactionId = :transactionId AND deletedAt IS NULL")
    suspend fun deliveriesForTransaction(transactionId: String): List<MilkDeliveryEntity>
}