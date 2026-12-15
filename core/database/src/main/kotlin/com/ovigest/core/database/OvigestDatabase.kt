package com.ovigest.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.ovigest.core.database.converter.Converters
import com.ovigest.core.database.dao.*
import com.ovigest.core.database.entity.*

/**
 * Base Room locale unique — source de vérité de l'application (local-first).
 * version 3 (LOT 1 — Infrastructures) : + equipment, maintenance_tasks.
 * LOT 2 Dashboard : DAO de LECTURE SEULE (aucune entité) → schéma inchangé.
 * version 4 (LOT FINAL — Production) : + milk_deliveries, milk_records.session,
 * shearing_records.saleTransactionId. Migration additive testée (Migration3To4Test).
 * version 5 (LOT COMMUNICATION) : + comm_contacts, comm_exchanges, comm_media.
 * Migration additive testée (Migration4To5Test).
 * version 6 (LOT ASSISTANT) : + ta_workers, ta_templates, ta_plans, ta_occurrences.
 * Migration additive testée (Migration5To6Test).
 * version 7 (CORRECTIF R1) : + index animal_lot_history.fromLotId / toLotId (FK RESTRICT vers lots).
 * Migration additive testée (Migration6To7Test).
 * version 8 (LOT RESSOURCES) : + resources (liens, vidéos, lieux GPS, notes partagés).
 * Migration additive testée (Migration7To8Test).
 * version 9 (LOT SORTIES Cheptel) : + animal_exits (mortalité, réforme, perte datées/causées).
 * Migration additive (Migration8To9.kt), aucune table existante modifiée.
 * version 10 (LOT G4 — Croissance & État corporel) : + body_condition_scores (NEC 0–5 par animal).
 * Migration additive (Migration9To10.kt), aucune table existante modifiée.
 * Toute évolution de schéma = Migration explicite + test (jamais de fallback destructif).
 *
 * CORRECTIF DB‑1 : la version du schéma est une SOURCE UNIQUE ([SCHEMA_VERSION]).
 * L'annotation @Database référence cette constante (constante de compilation) : impossible
 * de faire diverger la version Room et la version publiée dans le contrat de synchronisation
 * (SyncEngine.handshake / BackupManager comparent OvigestDatabase.SCHEMA_VERSION).
 */
@Database(
    entities = [
        AnimalEntity::class, AnimalNameEntity::class, BreedEntity::class, LotEntity::class,
        AnimalLotHistoryEntity::class, LocationEntity::class,
        EquipmentEntity::class, MaintenanceTaskEntity::class,
        MatingCampaignEntity::class, MatingEntity::class, PregnancyCheckEntity::class,
        KindlingEntity::class, LambEntity::class, HeatObservationEntity::class,
        WeighingEntity::class, GrowthTargetEntity::class, BodyConditionScoreEntity::class,
        HealthRecordEntity::class, TreatmentEntity::class, MedicationEntity::class,
        VaccinationEntity::class, VaccineEntity::class, CoprologyTestEntity::class, QuarantineEntity::class,
        FeedstuffEntity::class, FeedStockEntity::class, FeedStockMovementEntity::class,
        RationEntity::class, RationIngredientEntity::class, FeedDistributionEntity::class,
        ShearingRecordEntity::class, MilkRecordEntity::class, MilkDeliveryEntity::class,
        TransactionEntity::class, PartnerEntity::class,
        AttachmentEntity::class, EventEntity::class, AlertEntity::class, ResourceEntity::class,
        SyncPeerEntity::class, SyncChangelogEntity::class, SyncSessionEntity::class,
        SyncConflictEntity::class, BackupHistoryEntity::class,
        ContactEntity::class, ExchangeEntity::class, CommMediaEntity::class,
        TaskWorkerEntity::class, TaskTemplateEntity::class, TaskPlanEntity::class, TaskOccurrenceEntity::class,
        AnimalExitEntity::class,
    ],
    version = OvigestDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class OvigestDatabase : RoomDatabase() {
    abstract fun breedDao(): BreedDao
    abstract fun flockDao(): FlockDao
    abstract fun reproductionDao(): ReproductionDao
    abstract fun growthDao(): GrowthDao
    abstract fun bodyConditionScoreDao(): BodyConditionScoreDao
    abstract fun healthDao(): HealthDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun productionDao(): ProductionDao
    abstract fun economicsDao(): EconomicsDao
    abstract fun infrastructureDao(): InfrastructureDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun resourceDao(): ResourceDao
    abstract fun eventDao(): EventDao
    abstract fun dashboardDao(): DashboardDao
    abstract fun dashboardDomainDao(): DashboardDomainDao
    abstract fun syncDao(): SyncDao
    abstract fun backupDao(): BackupDao
    abstract fun communicationDao(): CommunicationDao
    abstract fun taskDao(): TaskDao
    abstract fun animalExitDao(): AnimalExitDao

    companion object {
        const val NAME = "ovigest.db"
        const val SCHEMA_VERSION = 10
    }
}