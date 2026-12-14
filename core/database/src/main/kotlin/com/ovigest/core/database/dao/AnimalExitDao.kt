package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ovigest.core.database.entity.AnimalExitEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** LOT SORTIES Cheptel — accès au registre des sorties (pattern FlockDao). */
@Dao
interface AnimalExitDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AnimalExitEntity)

    @Update
    suspend fun update(entity: AnimalExitEntity)

    @Query("SELECT * FROM animal_exits WHERE id = :id")
    suspend fun getById(id: String): AnimalExitEntity?

    /** Sortie ACTIVE (non supprimée logiquement) d'un animal : au plus une (garde repository). */
    @Query("SELECT * FROM animal_exits WHERE animalId = :animalId AND deletedAt IS NULL LIMIT 1")
    suspend fun getActiveForAnimal(animalId: String): AnimalExitEntity?

    @Query("SELECT * FROM animal_exits WHERE deletedAt IS NULL ORDER BY exitDate DESC, id")
    fun observeAll(): Flow<List<AnimalExitEntity>>

    @Query("SELECT * FROM animal_exits WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY exitDate DESC, id")
    fun observeForAnimal(animalId: String): Flow<List<AnimalExitEntity>>

    @Query("UPDATE animal_exits SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: Instant, deviceId: String, version: Long)
}