package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.*
import com.ovigest.core.database.entity.*
import com.ovigest.core.database.mapper.*
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.KindlingDraft
import com.ovigest.core.domain.repository.KindlingResult
import com.ovigest.core.domain.repository.ReproductionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReproductionRepositoryImpl @Inject constructor(
    private val dao: ReproductionDao,
    private val flockDao: FlockDao,
    private val breedDao: BreedDao,
    private val growthDao: GrowthDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : ReproductionRepository {

    override fun observeCampaigns(): Flow<List<MatingCampaign>> = dao.observeCampaigns().map { it.map(MatingCampaignEntity::toDomain) }

    /** Campagne : upsert (création ou édition), nom obligatoire, plage de dates cohérente. */
    override suspend fun saveCampaign(campaign: MatingCampaign): AppResult<MatingCampaign> = appResultOf {
        writer.transaction {
            if (campaign.name.isBlank()) throw AppException(appError("campaign_name_required", "error_campaign_name_required"))
            val endDate = campaign.endDate
            if (endDate != null && endDate.isBefore(campaign.startDate)) {
                throw AppException(appError("date_range", "error_date_range"))
            }
            val existing = dao.getCampaign(campaign.id)
            val model = campaign.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertCampaign(entity) else dao.updateCampaign(entity)
            logEntity(EntityTypes.MATING_CAMPAIGN, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override fun observeMatings(): Flow<List<Mating>> = dao.observeMatings().map { it.map(MatingEntity::toDomain) }

    override fun observeMatingsForEwe(eweId: String): Flow<List<Mating>> = dao.observeMatingsForEwe(eweId).map { it.map(MatingEntity::toDomain) }

    /**
     * Saillie : brebis vivante et FEMELLE, bélier (si renseigné) vivant et MALE, jamais d'auto-accouplement.
     * Date prévisionnelle de mise bas CALCULÉE = date + gestation moyenne de la race (défaut 150 j).
     */
    override suspend fun saveMating(mating: Mating): AppResult<Mating> = appResultOf {
        writer.transaction {
            val ewe = flockDao.getAnimal(mating.eweId) ?: throw AppException(appError("ewe_not_found", "error_animal_not_found"))
            if (ewe.deletedAt != null || ewe.lifeStatus != LifeStatus.ALIVE) {
                throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
            }
            if (ewe.sex != Sex.FEMALE) throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
            val ramId = mating.ramId
            if (ramId != null) {
                if (ramId == mating.eweId) throw AppException(appError("self_mating", "error_self_mating"))
                val ram = flockDao.getAnimal(ramId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
                if (ram.deletedAt != null || ram.lifeStatus != LifeStatus.ALIVE) {
                    throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
                }
                if (ram.sex != Sex.MALE) throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
            }
            val gestation = ewe.breedId?.let { breedDao.getById(it)?.gestationLengthDays } ?: DEFAULT_GESTATION_DAYS
            val expected = mating.expectedKindlingDate ?: mating.matingDate.plusDays(gestation.toLong())
            val existing = dao.getMating(mating.id)
            val model = mating.copy(expectedKindlingDate = expected, createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertMating(entity) else dao.updateMating(entity)
            logEntity(EntityTypes.MATING, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override suspend fun deleteMating(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getMating(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteMating(id, now, deviceId, stamp.version)
            log(EntityTypes.MATING, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /**
     * Diagnostic : met à jour le statut physiologique de la brebis (transactionnel).
     * CORRECTIF D2 : la mise à jour passe par le modèle DOMAINE (toDomain) avant
     * re-tamponnage (toEntity) — même pattern que completeTask côté infrastructure.
     */
    override suspend fun addPregnancyCheck(check: PregnancyCheck): AppResult<PregnancyCheck> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(check.animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.sex != Sex.FEMALE) throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
            val expected = check.expectedKindlingDate ?: check.matingId?.let { dao.getMating(it)?.expectedKindlingDate }
            val model = check.copy(expectedKindlingDate = expected, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertPregnancyCheck(entity)
            logEntity(EntityTypes.PREGNANCY_CHECK, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val positive = check.result == PregnancyResult.SINGLE || check.result == PregnancyResult.DOUBLE || check.result == PregnancyResult.MULTIPLE
            val newStatus = if (positive) PhysiologicalStatus.PREGNANT else if (check.result == PregnancyResult.NEGATIVE) PhysiologicalStatus.OPEN else animal.physiologicalStatus
            if (newStatus != animal.physiologicalStatus) {
                val animalStamp = stamp()
                val updated = animal.toDomain().copy(physiologicalStatus = newStatus, updatedAt = now).toEntity(animalStamp)
                flockDao.updateAnimal(updated)
                logEntity(EntityTypes.ANIMAL, updated.id, SyncOperation.UPDATE, updated, animalStamp.version)
            }
            model
        }
    }

    override fun observePregnancyChecks(animalId: String): Flow<List<PregnancyCheck>> =
        dao.observePregnancyChecks(animalId).map { it.map(PregnancyCheckEntity::toDomain) }

    /** LOT R4 — lecture bornée exacte (audit de fertilité des béliers, bilan de campagne). */
    override fun observePregnancyChecksBetween(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>> =
        dao.observePregnancyChecksBetween(from, to).map { it.map(PregnancyCheckEntity::toDomain) }

    override fun observeUpcomingKindlings(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>> =
        dao.observeUpcomingKindlings(from, to).map { it.map(PregnancyCheckEntity::toDomain) }

    /**
     * AGNELAGE TRANSACTIONNEL :
     * mise bas + agneaux + animaux créés (LIVE) + pesées de naissance + statut mère LACTATING
     * (uniquement si au moins un agneau est né vivant) + événement + changelog par entité. Tout ou rien.
     *
     * LOT 1 (A2) : mère vivante NON supprimée, date non future, père (si déduit/saisi) existant et MALE,
     * et une version de changelog PAR agneau (paging incrémental sûr : jamais de version partagée).
     * CORRECTIF D2 : statut mère via toDomain() avant toEntity().
     * CORRECTIF NF-1 : poids de naissance FINIS et positifs, vérifiés AVANT toute écriture
     * (les agneaux créés comme animaux et leurs pesées BIRTH héritent de cette valeur).
     */
    override suspend fun recordKindling(draft: KindlingDraft): AppResult<KindlingResult> = appResultOf {
        writer.transaction {
            if (draft.lambs.isEmpty()) throw AppException(appError("lambs_required", "error_lambs_required"))
            // NF-1 : aucune valeur réelle non finie ne doit atteindre animals / lambs / weighings.
            draft.lambs.forEach { lamb ->
                val weight = lamb.birthWeightKg
                if (weight != null && (!weight.isFinite() || weight <= 0.0)) {
                    throw AppException(appError("weight_positive", "error_weight_positive"))
                }
            }
            val mother = flockDao.getAnimal(draft.motherId) ?: throw AppException(appError("mother_not_found", "error_animal_not_found"))
            if (mother.deletedAt != null || mother.lifeStatus != LifeStatus.ALIVE) {
                throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
            }
            if (mother.sex != Sex.FEMALE) throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
            if (draft.kindlingDate.isAfter(now.atZone(ZoneId.systemDefault()).toLocalDate())) {
                throw AppException(appError("date_future", "error_date_future"))
            }
            val fatherId = draft.fatherId ?: draft.matingId?.let { dao.getMating(it)?.ramId }
            if (fatherId != null) {
                val father = flockDao.getAnimal(fatherId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
                if (father.sex != Sex.MALE && father.sex != Sex.UNKNOWN) {
                    throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
                }
            }
            val alive = draft.lambs.count { it.outcome == LambOutcome.LIVE }
            val stillborn = draft.lambs.count { it.outcome == LambOutcome.STILLBORN }
            val mummified = draft.lambs.count { it.outcome == LambOutcome.MUMMIFIED }
            val total = draft.lambs.size
            val birthType = when (total) { 1 -> BirthType.SINGLE; 2 -> BirthType.DOUBLE; 3 -> BirthType.TRIPLE; else -> BirthType.QUADRUPLE_PLUS }
            val kindling = Kindling(newUuid(), draft.motherId, fatherId, draft.matingId, draft.kindlingDate, draft.ease, birthType, alive, stillborn, mummified, draft.notes, now, now, null)
            val kindlingStamp = stamp()
            val kindlingEntity = kindling.toEntity(kindlingStamp)
            dao.insertKindling(kindlingEntity)
            logEntity(EntityTypes.KINDLING, kindling.id, SyncOperation.CREATE, kindlingEntity, kindlingStamp.version)
            val createdAnimals = mutableListOf<Animal>()
            val lambs = mutableListOf<LambBirth>()
            draft.lambs.forEachIndexed { index, lambDraft ->
                var animalId: String? = null
                if (lambDraft.outcome == LambOutcome.LIVE) {
                    val category = when (lambDraft.sex) { Sex.FEMALE -> AnimalCategory.EWE_LAMB; Sex.MALE -> AnimalCategory.RAM_LAMB; else -> AnimalCategory.LAMB }
                    val animal = Animal(
                        id = newUuid(),
                        internalCode = "${mother.internalCode}-L${index + 1}-${newUuid().take(4)}",
                        earTag = null, rfidCode = null, qrCode = null,
                        species = mother.species, breedId = mother.breedId, sex = lambDraft.sex,
                        birthDate = draft.kindlingDate, birthWeightKg = lambDraft.birthWeightKg,
                        category = category, physiologicalStatus = PhysiologicalStatus.GROWING,
                        lifeStatus = LifeStatus.ALIVE, motherId = mother.id, fatherId = fatherId,
                        lotId = mother.lotId, locationId = mother.locationId, notes = lambDraft.notes,
                        createdAt = now, updatedAt = now, deletedAt = null,
                    )
                    val animalStamp = stamp()
                    val animalEntity = animal.toEntity(animalStamp)
                    flockDao.insertAnimal(animalEntity)
                    logEntity(EntityTypes.ANIMAL, animal.id, SyncOperation.CREATE, animalEntity, animalStamp.version)
                    createdAnimals += animal
                    animalId = animal.id
                    val birthWeightKg = lambDraft.birthWeightKg
                    if (birthWeightKg != null) {
                        val weighing = Weighing(newUuid(), animal.id, null, draft.kindlingDate, birthWeightKg, lambDraft.weightKind, WeightStage.BIRTH, null, now, now, null)
                        val weighingStamp = stamp()
                        val weighingEntity = weighing.toEntity(weighingStamp)
                        growthDao.insertWeighing(weighingEntity)
                        logEntity(EntityTypes.WEIGHING, weighing.id, SyncOperation.CREATE, weighingEntity, weighingStamp.version)
                    }
                }
                lambs += LambBirth(
                    id = newUuid(), kindlingId = kindling.id, animalId = animalId,
                    sex = lambDraft.sex, outcome = lambDraft.outcome, birthWeightKg = lambDraft.birthWeightKg,
                    weightKind = lambDraft.weightKind, vitality = lambDraft.vitality,
                    colostrumReceived = lambDraft.colostrumReceived, adoption = lambDraft.adoption,
                    fosterMotherId = lambDraft.fosterMotherId, artificialRearing = lambDraft.artificialRearing,
                    weaningDate = null, weaningWeightKg = null, deathDate = null, deathCause = null,
                    notes = lambDraft.notes, createdAt = now, updatedAt = now, deletedAt = null,
                )
            }
            // Une version de changelog PAR agneau (jamais de version partagée : paging incrémental sûr).
            lambs.forEach { lamb ->
                val lambStamp = stamp()
                val entity = lamb.toEntity(lambStamp)
                dao.insertLambs(listOf(entity))
                logEntity(EntityTypes.LAMB, entity.id, SyncOperation.CREATE, entity, lambStamp.version)
            }
            // La mère passe en lactation uniquement si au moins un agneau est né vivant.
            if (alive > 0) {
                val motherStamp = stamp()
                val updatedMother = mother.toDomain().copy(physiologicalStatus = PhysiologicalStatus.LACTATING, updatedAt = now).toEntity(motherStamp)
                flockDao.updateAnimal(updatedMother)
                logEntity(EntityTypes.ANIMAL, updatedMother.id, SyncOperation.UPDATE, updatedMother, motherStamp.version)
            }
            val event = FarmEvent(newUuid(), EventKind.KINDLING, now, "Agnelage", "${alive} vivant(s)", mother.id, mother.lotId, EntityTypes.KINDLING, kindling.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            KindlingResult(kindling, lambs, createdAnimals)
        }
    }

    override fun observeKindlings(): Flow<List<Kindling>> = dao.observeKindlings().map { it.map(KindlingEntity::toDomain) }

    override fun observeKindlingsForMother(motherId: String): Flow<List<Kindling>> = dao.observeKindlingsForMother(motherId).map { it.map(KindlingEntity::toDomain) }

    override fun observeKindling(id: String): Flow<Kindling?> = dao.observeKindling(id).map { it?.toDomain() }

    override fun observeLambs(kindlingId: String): Flow<List<LambBirth>> = dao.observeLambs(kindlingId).map { it.map(LambEntity::toDomain) }

    /**
     * Sevrage / mortalité néonatale. Idempotent : la pesée de sevrage n'est créée
     * qu'à la TRANSITION non-sevré → sevré (jamais de doublon lors d'éditions ultérieures).
     * createdAt d'origine préservé.
     * CORRECTIF D2 : passage de l'animal lié à DEAD via toDomain() avant toEntity().
     * CORRECTIF NF-1 : poids de sevrage FINI (sinon pesée WEANING empoisonnée).
     */
    override suspend fun updateLamb(lamb: LambBirth): AppResult<LambBirth> = appResultOf {
        writer.transaction {
            val previous = dao.getLamb(lamb.id) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            val weaningWeightKg = lamb.weaningWeightKg
            if (weaningWeightKg != null && (!weaningWeightKg.isFinite() || weaningWeightKg <= 0.0)) {
                throw AppException(appError("weight_positive", "error_weight_positive"))
            }
            val model = lamb.copy(createdAt = previous.createdAt, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.updateLamb(entity)
            logEntity(EntityTypes.LAMB, entity.id, SyncOperation.UPDATE, entity, stamp.version)
            val animalId = model.animalId
            if (animalId != null) {
                val animal = flockDao.getAnimal(animalId)
                if (animal != null && model.deathDate != null && animal.lifeStatus != LifeStatus.DEAD) {
                    val animalStamp = stamp()
                    val updated = animal.toDomain().copy(lifeStatus = LifeStatus.DEAD, updatedAt = now).toEntity(animalStamp)
                    flockDao.updateAnimal(updated)
                    logEntity(EntityTypes.ANIMAL, updated.id, SyncOperation.UPDATE, updated, animalStamp.version)
                }
                val newWeaning = previous.weaningDate == null && model.weaningDate != null && model.weaningWeightKg != null
                if (newWeaning) {
                    val weighing = Weighing(newUuid(), animalId, null, model.weaningDate!!, model.weaningWeightKg!!, WeightKind.MEASURED, WeightStage.WEANING, null, now, now, null)
                    val weighingStamp = stamp()
                    val weighingEntity = weighing.toEntity(weighingStamp)
                    growthDao.insertWeighing(weighingEntity)
                    logEntity(EntityTypes.WEIGHING, weighing.id, SyncOperation.CREATE, weighingEntity, weighingStamp.version)
                }
            }
            model
        }
    }

    // ---- Chaleurs ----

    override fun observeHeats(): Flow<List<HeatObservation>> =
        dao.observeHeats().map { it.map(HeatObservationEntity::toDomain) }

    override suspend fun addHeat(heat: HeatObservation): AppResult<HeatObservation> = appResultOf {
        writer.transaction {
            val ewe = flockDao.getAnimal(heat.eweId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (ewe.sex != Sex.FEMALE) throw AppException(appError("sex_mismatch", "error_sex_mismatch"))
            val model = heat.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertHeat(entity)
            logEntity(EntityTypes.HEAT, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    override suspend fun deleteHeat(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getHeat(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteHeat(id, now, deviceId, stamp.version)
            log(EntityTypes.HEAT, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    private companion object { const val DEFAULT_GESTATION_DAYS = 150 }
}

@Singleton
class GrowthRepositoryImpl @Inject constructor(
    private val dao: GrowthDao,
    private val eventDao: EventDao,
    private val writer: SyncWriter,
) : GrowthRepository {

    override fun observeWeighings(animalId: String): Flow<List<Weighing>> = dao.observeWeighings(animalId).map { it.map(WeighingEntity::toDomain) }

    override fun observeLotWeighings(lotId: String): Flow<List<Weighing>> = dao.observeLotWeighings(lotId).map { it.map(WeighingEntity::toDomain) }

    /** CORRECTIF NF-1 : poids FINI obligatoire (weightKg est REAL NOT NULL : +∞ y est stocké). */
    override suspend fun addWeighing(weighing: Weighing): AppResult<Weighing> = appResultOf {
        writer.transaction {
            if (!weighing.weightKg.isFinite() || weighing.weightKg <= 0.0) throw AppException(appError("weight_positive", "error_weight_positive"))
            if (weighing.animalId == null && weighing.lotId == null) throw AppException(appError("weighing_target", "error_weighing_target"))
            val model = weighing.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertWeighing(entity)
            logEntity(EntityTypes.WEIGHING, entity.id, SyncOperation.CREATE, entity, stamp.version)
            if (weighing.animalId != null) {
                val event = FarmEvent(newUuid(), EventKind.WEIGHT, now, "Pesée", "${weighing.weightKg} kg (${weighing.kind.name})", weighing.animalId, null, EntityTypes.WEIGHING, weighing.id, now, now, null)
                val eventStamp = stamp()
                val eventEntity = event.toEntity(eventStamp)
                eventDao.insertEvent(eventEntity)
                logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            }
            model
        }
    }

    /**
     * LOT G3 — upsert d'une pesée (édition). createdAt d'origine préservé ; changelog
     * CREATE ou UPDATE selon existence ; une ligne supprimée logiquement n'est pas
     * ressuscitable (not_found). Pas d'événement dupliqué : le journal WEIGHT reste
     * attaché à la création (pattern saveTransaction / saveCampaign).
     * CORRECTIF NF-1 : poids FINI obligatoire.
     */
    override suspend fun saveWeighing(weighing: Weighing): AppResult<Weighing> = appResultOf {
        writer.transaction {
            if (!weighing.weightKg.isFinite() || weighing.weightKg <= 0.0) throw AppException(appError("weight_positive", "error_weight_positive"))
            if (weighing.animalId == null && weighing.lotId == null) throw AppException(appError("weighing_target", "error_weighing_target"))
            val existing = dao.getWeighing(weighing.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = weighing.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertWeighing(entity) else dao.updateWeighing(entity)
            logEntity(EntityTypes.WEIGHING, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override suspend fun deleteWeighing(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getWeighing(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteWeighing(id, now, deviceId, stamp.version)
            log(EntityTypes.WEIGHING, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    override suspend fun latestWeighing(animalId: String): Weighing? = dao.latestWeighing(animalId)?.toDomain()

    override fun observeTargets(breedId: String?, sex: Sex?): Flow<List<GrowthTarget>> = dao.observeTargets(breedId, sex).map { it.map(GrowthTargetEntity::toDomain) }

    /** LOT G3 — lecture de gestion : tous les objectifs actifs, triés par âge. */
    override fun observeAllTargets(): Flow<List<GrowthTarget>> =
        dao.observeAllTargets().map { it.map(GrowthTargetEntity::toDomain) }

    override suspend fun addTarget(target: GrowthTarget): AppResult<GrowthTarget> = appResultOf {
        writer.transaction {
            validateTarget(target)
            if (dao.countDuplicateTarget(target.ageDays, target.breedId, target.sex, target.id) > 0) {
                throw AppException(appError("target_duplicate", "growth_error_target_duplicate"))
            }
            val model = target.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertTarget(entity)
            logEntity(EntityTypes.GROWTH_TARGET, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    /** LOT G3 — upsert d'un objectif : createdAt préservé, garde doublon, changelog. */
    override suspend fun saveTarget(target: GrowthTarget): AppResult<GrowthTarget> = appResultOf {
        writer.transaction {
            validateTarget(target)
            val existing = dao.getTarget(target.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (dao.countDuplicateTarget(target.ageDays, target.breedId, target.sex, target.id) > 0) {
                throw AppException(appError("target_duplicate", "growth_error_target_duplicate"))
            }
            val model = target.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertTarget(entity) else dao.updateTarget(entity)
            logEntity(EntityTypes.GROWTH_TARGET, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** LOT G3 — suppression LOGIQUE (tombstone + changelog), gardée. */
    override suspend fun deleteTarget(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getTarget(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteTarget(id, now, deviceId, stamp.version)
            log(EntityTypes.GROWTH_TARGET, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /** CORRECTIF NF-1 : poids cible FINI (REAL NOT NULL, consommé par les courbes et écarts). */
    private fun validateTarget(target: GrowthTarget) {
        if (target.ageDays < 0 || !target.targetWeightKg.isFinite() || target.targetWeightKg <= 0.0) {
            throw AppException(appError("target_invalid", "error_target_invalid"))
        }
    }
}