package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ovigest.core.database.entity.BackupHistoryEntity
import kotlinx.coroutines.flow.Flow

/** Historique opérationnel des sauvegardes (métadonnées locales, hors données métier). */
@Dao
interface BackupDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BackupHistoryEntity)

    @Query("SELECT * FROM backup_history ORDER BY createdAt DESC")
    fun observeHistory(): Flow<List<BackupHistoryEntity>>

    @Query("SELECT * FROM backup_history WHERE id = :id")
    suspend fun getById(id: String): BackupHistoryEntity?

    @Query("SELECT * FROM backup_history WHERE kind = :kind AND success = 1 ORDER BY createdAt DESC")
    suspend fun successfulByKind(kind: String): List<BackupHistoryEntity>

    /** Suppression d'une MÉTADONNÉE de sauvegarde (jamais d'une donnée métier). */
    @Query("DELETE FROM backup_history WHERE id = :id")
    suspend fun deleteById(id: String)
}