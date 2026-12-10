package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.AnimalPedigreeLink
import com.ovigest.core.database.dao.BreedDao
import com.ovigest.core.database.dao.EventDao
import com.ovigest.core.database.dao.FlockDao
import com.ovigest.core.database.entity.*
import com.ovigest.core.database.mapper.*
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.FlockRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BreedRepositoryImpl @Inject constructor(
    private val dao: BreedDao,
    private val flockDao: FlockDao,
    private val writer: SyncWriter,
) : BreedRepository {

    override fun observeBreeds(): Flow<List<Breed>> = dao.observeActive().map { it.map(BreedEntity::toDomain) }

    override fun searchBreeds(query: String): Flow<List<Breed>> = dao.search(query).map { it.map(BreedEntity::toDomain) }

    override suspend fun getBreed(id: String): Breed? = dao.getById(id)?.toDomain()

    override suspend fun saveBreed(breed: Breed): AppResult<Breed> = appResultOf {
        writer.transaction {
            if (breed.name.isBlank()) throw AppException(appError("breed_name_required", "error_breed_name_required"))
            if (breed.gestationLengthDays !in 120..180) throw AppException(appError("gestation_range", "error_gestation_range"))
            val existing = dao.getById(breed.id)
            val model = breed.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insert(entity) else dao.update(entity)
            logEntity(EntityTypes.BREED, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** LOT 1 (A5) : suppression LOGIQUE refusée si des animaux actifs référencent encore la race. */
    override suspend fun deleteBreed(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getById(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (flockDao.countActiveByBreed(id) > 0) {
                throw AppException(appError("breed_in_use", "error_breed_in_use"))
            }
            val stamp = stamp()
            dao.softDelete(id, now, deviceId, stamp.version)
            log(EntityTypes.BREED, id, SyncOperation.DELETE, null, stamp.version)
        }
    }
}

@Singleton
class FlockRepositoryImpl @Inject constructor(
    private val dao: FlockDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : FlockRepository {

    override fun observeAnimals(filter: AnimalFilter): Flow<List<Animal>> =
        dao.observeAnimals(filter.search, filter.breedId, filter.sex, filter.lifeStatus, filter.lotId, filter.category)
            .map { it.map(AnimalEntity::toDomain) }

    override fun observeAnimal(id: String): Flow<Animal?> = dao.observeAnimal(id).map { it?.toDomain() }

    override suspend fun getAnimal(id: String): Animal? = dao.getAnimal(id)?.toDomain()

    override fun observePedigreeLinks(): Flow<List<PedigreeLink>> =
        dao.observePedigreeLinks().map { it.map(AnimalPedigreeLink::toDomain) }

    /**
     * Intégrité de l'identification et de la généalogie :
     * code interne obligatoire et unique, boucle unique, parents existants,
     * sexe cohérent, aucun cycle (un animal ne peut être son propre ancêtre).
     *
     * CORRECTIF CRITIQUE NF-1 — poids de naissance FINI et strictement positif.
     * `String.toDoubleOrNull()` accepte « Infinity » et fait déborder « 1e999 » vers +∞ ;
     * le garde-fou `<= 0.0` des appelants ne les rejette pas. SQLite stocke +∞ dans
     * une colonne REAL : les agrégats (GMQ, moyennes, séries) deviennent infinis et
     * les graphiques produisent des fractions NaN → crash de composition
     * (fillMaxHeight / height attendent une valeur finie). La base étant empoisonnée,
     * le crash survit au redémarrage et se propage par synchronisation.
     * Le repository est la passerelle unique d'écriture : la garde est posée ici,
     * quel que soit l'appelant (UI, session par lot, futur module).
     */
    override suspend fun saveAnimal(animal: Animal): AppResult<Animal> = appResultOf {
        writer.transaction {
            if (animal.internalCode.isBlank()) throw AppException(appError("code_required", "error_code_required"))
            if (dao.countActiveByInternalCode(animal.internalCode, animal.id) > 0) {
                throw AppException(appError("code_duplicate", "error_code_duplicate"))
            }
            val tag = animal.earTag
            if (!tag.isNullOrBlank() && dao.countActiveByEarTag(tag, animal.id) > 0) {
                throw AppException(appError("ear_tag_duplicate", "error_ear_tag_duplicate"))
            }
            // NF-1 : valeur réelle finie obligatoire (clé d'erreur existante, déjà traduite).
            val birthWeight = animal.birthWeightKg
            if (birthWeight != null && (!birthWeight.isFinite() || birthWeight <= 0.0)) {
                throw AppException(appError("weight_positive", "error_weight_positive"))
            }
            validateParent(child = animal, parentId = animal.motherId, expectedSex = Sex.FEMALE)
            validateParent(child = animal, parentId = animal.fatherId, expectedSex = Sex.MALE)
            val existing = dao.getAnimal(animal.id)
            val model = animal.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertAnimal(entity) else dao.updateAnimal(entity)
            logEntity(EntityTypes.ANIMAL, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Anti-cycle : parcours itératif des ancêtres du parent proposé (mémoïsé, tolère les cycles préexistants). */
    private suspend fun validateParent(child: Animal, parentId: String?, expectedSex: Sex) {
        if (parentId == null) return
        if (parentId == child.id) throw AppException(appError("pedigree_cycle", "error_pedigree_cycle"))
        val parent = dao.getAnimal(parentId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
        if (parent.sex != expectedSex && parent.sex != Sex.UNKNOWN) {
            throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
        }
        val visited = mutableSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.addLast(parentId)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current == child.id) throw AppException(appError("pedigree_cycle", "error_pedigree_cycle"))
            if (!visited.add(current)) continue
            val node = dao.getAnimal(current) ?: continue
            node.motherId?.let { stack.addLast(it) }
            node.fatherId?.let { stack.addLast(it) }
        }
    }

    /**
     * LOT 1 (A7) : suppression LOGIQUE gardée (existence + non déjà supprimé)
     * et résolution des alertes actives de l'animal (pas d'alerte orpheline).
     */
    override suspend fun deleteAnimal(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val animal = dao.getAnimal(id) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null) throw AppException(appError("animal_not_found", "error_animal_not_found"))
            val stamp = stamp()
            dao.softDeleteAnimal(id, now, deviceId, stamp.version)
            log(EntityTypes.ANIMAL, id, SyncOperation.DELETE, null, stamp.version)
            eventDao.activeAlertsForAnimal(id).forEach { alert ->
                val s = stamp()
                eventDao.setAlertStatus(alert.id, AlertStatus.RESOLVED, now, now, s.version, deviceId)
                eventDao.getAlert(alert.id)?.let { logEntity(EntityTypes.ALERT, it.id, SyncOperation.UPDATE, it, s.version) }
            }
        }
    }

    override fun observeNames(animalId: String): Flow<List<AnimalName>> =
        dao.observeNames(animalId).map { it.map(AnimalNameEntity::toDomain) }

    override suspend fun addName(name: AnimalName): AppResult<AnimalName> = appResultOf {
        writer.transaction {
            val model = name.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertName(entity)
            logEntity(EntityTypes.ANIMAL_NAME, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    override fun observeLots(): Flow<List<Lot>> = dao.observeLots().map { it.map(LotEntity::toDomain) }

    override suspend fun saveLot(lot: Lot): AppResult<Lot> = appResultOf {
        writer.transaction {
            val existing = dao.getLot(lot.id)
            val model = lot.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertLot(entity) else dao.updateLot(entity)
            logEntity(EntityTypes.LOT, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /**
     * LOT 1 (A6) : suppression LOGIQUE du lot + détachement TRACÉ des animaux
     * (historique de transfert + changelog par animal, une version par entité).
     */
    override suspend fun deleteLot(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val lot = dao.getLot(id) ?: throw AppException(appError("lot_not_found", "error_lot_not_found"))
            if (lot.deletedAt != null) throw AppException(appError("lot_not_found", "error_lot_not_found"))
            val stamp = stamp()
            dao.softDeleteLot(id, now, deviceId, stamp.version)
            log(EntityTypes.LOT, id, SyncOperation.DELETE, null, stamp.version)
            dao.animalsInLot(id).forEach { animal ->
                val animalStamp = stamp()
                dao.setAnimalLot(animal.id, null, now, animalStamp.version, deviceId)
                logEntity(EntityTypes.ANIMAL, animal.id, SyncOperation.UPDATE, dao.getAnimal(animal.id)!!, animalStamp.version)
                val history = AnimalLotHistory(newUuid(), animal.id, id, null, now, "lot_deleted", now, now, null)
                val historyStamp = stamp()
                val historyEntity = history.toEntity(historyStamp)
                dao.insertLotHistory(historyEntity)
                logEntity(EntityTypes.ANIMAL_LOT_HISTORY, history.id, SyncOperation.CREATE, historyEntity, historyStamp.version)
            }
        }
    }

    override fun observeLocations(): Flow<List<FarmLocation>> =
        dao.observeLocations().map { it.map(LocationEntity::toDomain) }

    /**
     * CORRECTIF DB‑1 — intégrité de la hiérarchie des emplacements.
     * Le picker UI n'exclut que l'emplacement lui‑même : un cycle A↔B (ou un parent
     * supprimé/inexistant) restait possible et se propageait par sync/backup. Garde‑fous
     * posés à la passerelle unique d'écriture : nom obligatoire, parent existant non
     * supprimé, ni soi‑même ni descendant (anti‑cycle), tombstone non ressuscitable.
     */
    override suspend fun saveLocation(location: FarmLocation): AppResult<FarmLocation> = appResultOf {
        writer.transaction {
            if (location.name.isBlank()) throw AppException(appError("location_name_required", "error_location_name_required"))
            validateLocationParent(location)
            val existing = dao.getLocation(location.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = location.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertLocation(entity) else dao.updateLocation(entity)
            logEntity(EntityTypes.LOCATION, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Anti‑cycle de la hiérarchie d'emplacements : parcours itératif des ancêtres du parent proposé. */
    private suspend fun validateLocationParent(location: FarmLocation) {
        val parentId = location.parentId ?: return
        if (parentId == location.id) throw AppException(appError("location_cycle", "error_location_cycle"))
        val parent = dao.getLocation(parentId)
        if (parent == null || parent.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
        val visited = mutableSetOf<String>()
        var current: String? = parentId
        while (current != null) {
            if (current == location.id) throw AppException(appError("location_cycle", "error_location_cycle"))
            if (!visited.add(current)) break // tolère un cycle préexistant sans boucler
            current = dao.getLocation(current)?.parentId
        }
    }

    override suspend fun transferAnimal(animalId: String, toLotId: String?, reason: String?): AppResult<Unit> = appResultOf {
        writer.transaction {
            val animal = dao.getAnimal(animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            // CORRECTIF DB‑3 : un animal supprimé logiquement ne peut plus être transféré.
            if (animal.deletedAt != null) throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (toLotId != null) {
                val targetLot = dao.getLot(toLotId)
                    ?: throw AppException(appError("lot_not_found", "error_lot_not_found"))
                if (targetLot.deletedAt != null) {
                    throw AppException(appError("lot_not_found", "error_lot_not_found"))
                }
            }
            val animalStamp = stamp()
            dao.setAnimalLot(animalId, toLotId, now, animalStamp.version, deviceId)
            val updated = dao.getAnimal(animalId)!!
            logEntity(EntityTypes.ANIMAL, animalId, SyncOperation.UPDATE, updated, animalStamp.version)
            val history = AnimalLotHistory(newUuid(), animalId, animal.lotId, toLotId, now, reason, now, now, null)
            val historyStamp = stamp()
            val historyEntity = history.toEntity(historyStamp)
            dao.insertLotHistory(historyEntity)
            logEntity(EntityTypes.ANIMAL_LOT_HISTORY, history.id, SyncOperation.CREATE, historyEntity, historyStamp.version)
            val event = FarmEvent(newUuid(), EventKind.MOVEMENT, now, "Transfert de lot", reason, animalId, toLotId, EntityTypes.ANIMAL, animalId, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
        }
    }

    override fun observeLotHistory(animalId: String): Flow<List<AnimalLotHistory>> =
        dao.observeLotHistory(animalId).map { it.map(AnimalLotHistoryEntity::toDomain) }
}