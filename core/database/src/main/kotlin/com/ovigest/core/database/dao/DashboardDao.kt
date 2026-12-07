package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import kotlinx.coroutines.flow.Flow

/** Projections d'agrégats pour le tableau de bord (lecture seule). */
data class LifeStatusCount(val lifeStatus: LifeStatus, val count: Int)
data class CategoryCount(val category: AnimalCategory, val count: Int)

@Dao
interface DashboardDao {
    @Query("SELECT lifeStatus, COUNT(*) AS count FROM animals WHERE deletedAt IS NULL GROUP BY lifeStatus")
    fun observeLifeStatusCounts(): Flow<List<LifeStatusCount>>

    @Query("SELECT category, COUNT(*) AS count FROM animals WHERE deletedAt IS NULL AND lifeStatus = 'ALIVE' GROUP BY category")
    fun observeCategoryCounts(): Flow<List<CategoryCount>>

    @Query("SELECT COUNT(*) FROM animals WHERE deletedAt IS NULL AND lifeStatus = 'ALIVE'")
    fun observeAliveCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM lots WHERE deletedAt IS NULL")
    fun observeLotCount(): Flow<Int>
}