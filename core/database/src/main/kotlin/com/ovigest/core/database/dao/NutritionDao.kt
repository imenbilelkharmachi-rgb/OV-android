package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface NutritionDao {
    // ---- Aliments ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFeedstuff(entity: FeedstuffEntity)

    @Update suspend fun updateFeedstuff(entity: FeedstuffEntity)

    @Query("UPDATE feedstuffs SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteFeedstuff(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM feedstuffs WHERE deletedAt IS NULL ORDER BY name")
    fun observeFeedstuffs(): Flow<List<FeedstuffEntity>>

    @Query("SELECT * FROM feedstuffs WHERE id = :id")
    suspend fun getFeedstuff(id: String): FeedstuffEntity?

    @Query("SELECT COUNT(*) FROM feed_stocks WHERE feedstuffId = :feedstuffId AND deletedAt IS NULL")
    suspend fun countActiveStocksForFeedstuff(feedstuffId: String): Int

    @Query("SELECT COUNT(*) FROM ration_ingredients WHERE feedstuffId = :feedstuffId AND deletedAt IS NULL")
    suspend fun countActiveIngredientsForFeedstuff(feedstuffId: String): Int

    // ---- Stocks ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStock(entity: FeedStockEntity)

    @Update suspend fun updateStock(entity: FeedStockEntity)

    @Query("UPDATE feed_stocks SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteStock(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM feed_stocks WHERE deletedAt IS NULL")
    fun observeStocks(): Flow<List<FeedStockEntity>>

    @Query("SELECT * FROM feed_stocks WHERE id = :id")
    suspend fun getStock(id: String): FeedStockEntity?

    @Query("SELECT * FROM feed_stocks WHERE deletedAt IS NULL AND minThresholdKg IS NOT NULL AND quantityKg <= minThresholdKg")
    fun observeLowStocks(): Flow<List<FeedStockEntity>>

    /** LOT N2 — stocks actifs d'un aliment, le plus rempli d'abord (départage déterministe par id). */
    @Query("SELECT * FROM feed_stocks WHERE feedstuffId = :feedstuffId AND deletedAt IS NULL ORDER BY quantityKg DESC, id ASC")
    suspend fun activeStocksForFeedstuff(feedstuffId: String): List<FeedStockEntity>

    @Query("UPDATE feed_stocks SET quantityKg = :quantity, updatedAt = :now, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun setStockQuantity(id: String, quantity: Double, now: Instant, version: Long, deviceId: String)

    /** LOT 1 — garde-fou suppression d'emplacement : stocks actifs qui l'utilisent. */
    @Query("SELECT COUNT(*) FROM feed_stocks WHERE locationId = :locationId AND deletedAt IS NULL")
    suspend fun countActiveStocksForLocation(locationId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(entity: FeedStockMovementEntity)

    @Query("SELECT * FROM feed_stock_movements WHERE feedStockId = :stockId AND deletedAt IS NULL ORDER BY movementDate DESC")
    fun observeMovements(stockId: String): Flow<List<FeedStockMovementEntity>>

    /** LOT N2 — mouvements OUT tracés depuis une date (consommation observée → autonomie/valorisation). */
    @Query("SELECT * FROM feed_stock_movements WHERE type = 'OUT' AND deletedAt IS NULL AND movementDate >= :from ORDER BY movementDate DESC")
    fun observeOutMovementsSince(from: LocalDate): Flow<List<FeedStockMovementEntity>>

    // ---- Rations ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRation(entity: RationEntity)

    @Update suspend fun updateRation(entity: RationEntity)

    @Query("UPDATE rations SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteRation(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM rations WHERE deletedAt IS NULL ORDER BY name")
    fun observeRations(): Flow<List<RationEntity>>

    @Query("SELECT * FROM rations WHERE id = :id")
    suspend fun getRation(id: String): RationEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertIngredients(entities: List<RationIngredientEntity>)

    @Query("SELECT * FROM ration_ingredients WHERE rationId = :rationId AND deletedAt IS NULL")
    suspend fun ingredientsFor(rationId: String): List<RationIngredientEntity>

    /**
     * LOT 1 — suppression UNITAIRE d'un ingrédient : une version de changelog PAR ligne
     * (le paging incrémental `version > after LIMIT n` ne doit jamais partager de version).
     */
    @Query("UPDATE ration_ingredients SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteIngredient(id: String, deletedAt: Instant, deviceId: String, version: Long)

    // ---- Distributions ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDistribution(entity: FeedDistributionEntity)

    @Query("SELECT * FROM feed_distributions WHERE deletedAt IS NULL ORDER BY distributionDate DESC")
    fun observeDistributions(): Flow<List<FeedDistributionEntity>>
}