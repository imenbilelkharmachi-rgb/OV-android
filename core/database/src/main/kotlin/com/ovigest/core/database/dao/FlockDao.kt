package com.ovigest.core.database.dao

import androidx.room.*
import com.ovigest.core.database.entity.*
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Projection généalogie : tous les animaux, y compris supprimés logiquement (lignées intactes). */
data class AnimalPedigreeLink(
    val id: String,
    val internalCode: String,
    val motherId: String?,
    val fatherId: String?,
)

@Dao
interface FlockDao {
    // ---- Animaux ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAnimal(entity: AnimalEntity)

    @Update suspend fun updateAnimal(entity: AnimalEntity)

    @Query("UPDATE animals SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteAnimal(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM animals WHERE id = :id")
    suspend fun getAnimal(id: String): AnimalEntity?

    @Query("SELECT * FROM animals WHERE id = :id")
    fun observeAnimal(id: String): Flow<AnimalEntity?>

    /** Recherche code/boucle/RFID/QR/nom + filtres combinables (paramètres nullables = ignorés). */
    @Query(
        """
        SELECT * FROM animals WHERE deletedAt IS NULL
        AND (:search IS NULL OR internalCode LIKE '%' || :search || '%' OR earTag LIKE '%' || :search || '%'
             OR rfidCode LIKE '%' || :search || '%' OR qrCode LIKE '%' || :search || '%'
             OR id IN (SELECT animalId FROM animal_names WHERE name LIKE '%' || :search || '%' AND deletedAt IS NULL))
        AND (:breedId IS NULL OR breedId = :breedId)
        AND (:sex IS NULL OR sex = :sex)
        AND (:lifeStatus IS NULL OR lifeStatus = :lifeStatus)
        AND (:lotId IS NULL OR lotId = :lotId)
        AND (:category IS NULL OR category = :category)
        ORDER BY internalCode
        """
    )
    fun observeAnimals(
        search: String?, breedId: String?, sex: Sex?, lifeStatus: LifeStatus?,
        lotId: String?, category: AnimalCategory?,
    ): Flow<List<AnimalEntity>>

    @Query("SELECT * FROM animals WHERE lotId = :lotId AND deletedAt IS NULL AND lifeStatus = 'ALIVE' ORDER BY internalCode")
    fun observeAnimalsInLot(lotId: String): Flow<List<AnimalEntity>>

    @Query("SELECT COUNT(*) FROM animals WHERE earTag = :earTag AND deletedAt IS NULL AND id != :excludeId")
    suspend fun countActiveByEarTag(earTag: String, excludeId: String): Int

    @Query("SELECT COUNT(*) FROM animals WHERE internalCode = :code AND deletedAt IS NULL AND id != :excludeId")
    suspend fun countActiveByInternalCode(code: String, excludeId: String): Int

    /** LOT 1 — garde-fou suppression de race : animaux actifs référencant la race. */
    @Query("SELECT COUNT(*) FROM animals WHERE breedId = :breedId AND deletedAt IS NULL")
    suspend fun countActiveByBreed(breedId: String): Int

    /** LOT 1 — garde-fou suppression d'emplacement : animaux actifs qui l'utilisent. */
    @Query("SELECT COUNT(*) FROM animals WHERE locationId = :locationId AND deletedAt IS NULL")
    suspend fun countActiveByLocation(locationId: String): Int

    /** LOT 1 — détachement tracé des animaux d'un lot supprimé (tous statuts de vie actifs). */
    @Query("SELECT * FROM animals WHERE lotId = :lotId AND deletedAt IS NULL")
    suspend fun animalsInLot(lotId: String): List<AnimalEntity>

    @Query("SELECT id, internalCode, motherId, fatherId FROM animals")
    fun observePedigreeLinks(): Flow<List<AnimalPedigreeLink>>

    // ---- Noms ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertName(entity: AnimalNameEntity)

    @Update suspend fun updateName(entity: AnimalNameEntity)

    @Query("SELECT * FROM animal_names WHERE animalId = :animalId AND deletedAt IS NULL")
    fun observeNames(animalId: String): Flow<List<AnimalNameEntity>>

    // ---- Lots ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLot(entity: LotEntity)

    @Update suspend fun updateLot(entity: LotEntity)

    @Query("UPDATE lots SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteLot(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM lots WHERE deletedAt IS NULL ORDER BY name")
    fun observeLots(): Flow<List<LotEntity>>

    @Query("SELECT * FROM lots WHERE id = :id")
    suspend fun getLot(id: String): LotEntity?

    /** LOT 1 — garde-fou suppression d'emplacement : lots actifs qui l'utilisent. */
    @Query("SELECT COUNT(*) FROM lots WHERE locationId = :locationId AND deletedAt IS NULL")
    suspend fun countLotsByLocation(locationId: String): Int

    // ---- Emplacements ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLocation(entity: LocationEntity)

    @Update suspend fun updateLocation(entity: LocationEntity)

    @Query("UPDATE locations SET deletedAt = :deletedAt, deletedByDeviceId = :deviceId, updatedAt = :deletedAt, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :id")
    suspend fun softDeleteLocation(id: String, deletedAt: Instant, deviceId: String, version: Long)

    @Query("SELECT * FROM locations WHERE deletedAt IS NULL ORDER BY name")
    fun observeLocations(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations WHERE id = :id")
    suspend fun getLocation(id: String): LocationEntity?

    /**
     * CORRECTIF DB‑2 — garde-fou suppression d'emplacement : emplacements ENFANTS actifs.
     * Sans ce compte, un parent pouvait être supprimé logiquement en laissant des enfants
     * actifs pointant vers un tombstone (hiérarchie orpheline propagée par sync/backup).
     * Requête ADDITIVE (aucune entité touchée, aucune migration) ; locations.parentId est indexé.
     */
    @Query("SELECT COUNT(*) FROM locations WHERE parentId = :parentId AND deletedAt IS NULL")
    suspend fun countActiveChildLocations(parentId: String): Int

    // ---- Transferts ----
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLotHistory(entity: AnimalLotHistoryEntity)

    @Query("SELECT * FROM animal_lot_history WHERE animalId = :animalId AND deletedAt IS NULL ORDER BY movedAt DESC")
    fun observeLotHistory(animalId: String): Flow<List<AnimalLotHistoryEntity>>

    @Query("UPDATE animals SET lotId = :lotId, updatedAt = :now, syncVersion = :version, updatedByDeviceId = :deviceId WHERE id = :animalId")
    suspend fun setAnimalLot(animalId: String, lotId: String?, now: Instant, version: Long, deviceId: String)
}