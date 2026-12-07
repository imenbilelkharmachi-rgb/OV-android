package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncDao {
    // ---- Pairs ----
    @Upsert suspend fun upsertPeer(entity: SyncPeerEntity)

    @Query("SELECT * FROM sync_peers WHERE id = :id")
    suspend fun getPeer(id: String): SyncPeerEntity?

    @Query("SELECT * FROM sync_peers ORDER BY displayName")
    fun observePeers(): Flow<List<SyncPeerEntity>>

    // ---- Changelog ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChange(entity: SyncChangelogEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChanges(entities: List<SyncChangelogEntity>)

    @Query("SELECT * FROM sync_changelog WHERE deviceId = :deviceId AND version > :afterVersion ORDER BY version LIMIT :limit")
    suspend fun changesSince(deviceId: String, afterVersion: Long, limit: Int): List<SyncChangelogEntity>

    @Query("SELECT MAX(version) FROM sync_changelog WHERE deviceId = :deviceId")
    suspend fun maxLocalVersion(deviceId: String): Long?

    @Query("SELECT * FROM sync_changelog ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentChanges(limit: Int): Flow<List<SyncChangelogEntity>>

    // ---- Sessions ----
    @Upsert suspend fun upsertSession(entity: SyncSessionEntity)

    @Query("SELECT * FROM sync_sessions WHERE peerId = :peerId ORDER BY startedAt DESC LIMIT 1")
    suspend fun latestSession(peerId: String): SyncSessionEntity?

    @Query("SELECT * FROM sync_sessions ORDER BY startedAt DESC")
    fun observeSessions(): Flow<List<SyncSessionEntity>>

    // ---- Conflits ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConflict(entity: SyncConflictEntity)

    @Update suspend fun updateConflict(entity: SyncConflictEntity)

    @Query("SELECT * FROM sync_conflicts WHERE status = 'OPEN' ORDER BY detectedAt DESC")
    fun observeOpenConflicts(): Flow<List<SyncConflictEntity>>

    /** Miroir du changelog distant : idempotent (PK id) — jamais de doublon à la réapplication. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChangeIgnore(entity: SyncChangelogEntity)

    @Query("SELECT * FROM sync_conflicts WHERE id = :id")
    suspend fun getConflict(id: String): SyncConflictEntity?
}