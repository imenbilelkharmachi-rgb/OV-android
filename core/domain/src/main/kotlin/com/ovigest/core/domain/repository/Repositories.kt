package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Contrats de la couche données (Clean Architecture).
 * Les implémentations vivent dans core/database ; toutes les écritures sont
 * transactionnelles et journalisées dans le changelog de synchronisation.
 * Nommage : save* = insert ou update ; add* = append-only (journaux métier).
 */
interface BreedRepository {
    fun observeBreeds(): Flow<List<Breed>>
    fun searchBreeds(query: String): Flow<List<Breed>>
    suspend fun getBreed(id: String): Breed?
    suspend fun saveBreed(breed: Breed): AppResult<Breed>
    /** LOT 1 : refusé si des animaux actifs référencent encore la race. */
    suspend fun deleteBreed(id: String): AppResult<Unit>
}

interface FlockRepository {
    fun observeAnimals(filter: AnimalFilter = AnimalFilter()): Flow<List<Animal>>
    fun observeAnimal(id: String): Flow<Animal?>
    suspend fun getAnimal(id: String): Animal?
    suspend fun saveAnimal(animal: Animal): AppResult<Animal>
    suspend fun deleteAnimal(id: String): AppResult<Unit>
    /** Généalogie complète (y compris animaux supprimés logiquement) pour pedigree/consanguinité. */
    fun observePedigreeLinks(): Flow<List<PedigreeLink>>
    fun observeNames(animalId: String): Flow<List<AnimalName>>
    suspend fun addName(name: AnimalName): AppResult<AnimalName>
    fun observeLots(): Flow<List<Lot>>
    suspend fun saveLot(lot: Lot): AppResult<Lot>
    /** LOT 1 : suppression logique + détachement tracé des animaux du lot. */
    suspend fun deleteLot(id: String): AppResult<Unit>
    fun observeLocations(): Flow<List<FarmLocation>>
    suspend fun saveLocation(location: FarmLocation): AppResult<FarmLocation>
    suspend fun transferAnimal(animalId: String, toLotId: String?, reason: String?): AppResult<Unit>
    fun observeLotHistory(animalId: String): Flow<List<AnimalLotHistory>>
}

interface ReproductionRepository {
    fun observeCampaigns(): Flow<List<MatingCampaign>>
    suspend fun saveCampaign(campaign: MatingCampaign): AppResult<MatingCampaign>
    fun observeMatings(): Flow<List<Mating>>
    fun observeMatingsForEwe(eweId: String): Flow<List<Mating>>
    suspend fun saveMating(mating: Mating): AppResult<Mating>
    suspend fun deleteMating(id: String): AppResult<Unit>
    suspend fun addPregnancyCheck(check: PregnancyCheck): AppResult<PregnancyCheck>
    fun observePregnancyChecks(animalId: String): Flow<List<PregnancyCheck>>
    /**
     * LOT R4 (additif, aucune signature existante modifiée) : diagnostics actifs sur une
     * période bornée — audit de fertilité des béliers EXACT (pattern
     * HealthRepository.observeTreatmentsBetween). Inclut les diagnostics sans date
     * prévisionnelle (contrairement à observeUpcomingKindlings).
     */
    fun observePregnancyChecksBetween(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>>
    fun observeUpcomingKindlings(from: LocalDate, to: LocalDate): Flow<List<PregnancyCheck>>
    suspend fun recordKindling(draft: KindlingDraft): AppResult<KindlingResult>
    fun observeKindlings(): Flow<List<Kindling>>
    fun observeKindlingsForMother(motherId: String): Flow<List<Kindling>>
    /** Observation réactive d'un agnelage précis (écran de détail). */
    fun observeKindling(id: String): Flow<Kindling?>
    fun observeLambs(kindlingId: String): Flow<List<LambBirth>>
    suspend fun updateLamb(lamb: LambBirth): AppResult<LambBirth>
    fun observeHeats(): Flow<List<HeatObservation>>
    suspend fun addHeat(heat: HeatObservation): AppResult<HeatObservation>
    suspend fun deleteHeat(id: String): AppResult<Unit>
}

interface GrowthRepository {
    fun observeWeighings(animalId: String): Flow<List<Weighing>>
    fun observeLotWeighings(lotId: String): Flow<List<Weighing>>
    suspend fun addWeighing(weighing: Weighing): AppResult<Weighing>
    suspend fun deleteWeighing(id: String): AppResult<Unit>
    suspend fun latestWeighing(animalId: String): Weighing?
    fun observeTargets(breedId: String?, sex: Sex?): Flow<List<GrowthTarget>>
    suspend fun addTarget(target: GrowthTarget): AppResult<GrowthTarget>

    // ---- LOT G3 (additif, aucune signature existante modifiée) ----

    /** Upsert d'une pesée (édition) : createdAt préservé, changelog CREATE ou UPDATE. */
    suspend fun saveWeighing(weighing: Weighing): AppResult<Weighing>

    /** Tous les objectifs actifs (gestion + appariement par lot), triés par âge. */
    fun observeAllTargets(): Flow<List<GrowthTarget>>

    /** Upsert d'un objectif. Garde doublon : race/sexe/âge actifs uniques. */
    suspend fun saveTarget(target: GrowthTarget): AppResult<GrowthTarget>

    /** Suppression LOGIQUE d'un objectif (tombstone + changelog). */
    suspend fun deleteTarget(id: String): AppResult<Unit>
}

interface HealthRepository {
    fun observeRecords(animalId: String): Flow<List<HealthRecord>>
    /** LOT 1 — vue module : observations récentes tous animaux. */
    fun observeRecentRecords(limit: Int = 50): Flow<List<HealthRecord>>
    suspend fun addRecord(record: HealthRecord): AppResult<HealthRecord>
    /** Stocke un traitement SAISI (jamais de prescription imposée) + alerte délais d'attente. */
    suspend fun recordTreatment(treatment: Treatment): AppResult<Treatment>
    /** Suppression LOGIQUE + résolution des alertes associées (tombstone conservé). */
    suspend fun deleteTreatment(id: String): AppResult<Unit>
    fun observeTreatments(animalId: String): Flow<List<Treatment>>
    fun observeRecentTreatments(limit: Int = 50): Flow<List<Treatment>>
    fun observeActiveWithdrawals(today: LocalDate): Flow<List<Treatment>>
    fun observeMedications(): Flow<List<Medication>>
    suspend fun saveMedication(medication: Medication): AppResult<Medication>
    fun observeVaccines(): Flow<List<Vaccine>>
    suspend fun addVaccine(vaccine: Vaccine): AppResult<Vaccine>
    /** nextDueDate calculé depuis revaccinationDays du vaccin si non renseigné. */
    suspend fun addVaccination(vaccination: Vaccination): AppResult<Vaccination>
    suspend fun deleteVaccination(id: String): AppResult<Unit>
    fun observeVaccinations(animalId: String): Flow<List<Vaccination>>
    fun observeVaccinationsDue(until: LocalDate): Flow<List<Vaccination>>
    fun observeCoprology(animalId: String): Flow<List<CoprologyTest>>
    suspend fun addCoprology(test: CoprologyTest): AppResult<CoprologyTest>
    fun observeRecentCoprology(limit: Int = 50): Flow<List<CoprologyTest>>
    fun observeQuarantines(): Flow<List<Quarantine>>
    fun observeActiveQuarantines(): Flow<List<Quarantine>>
    suspend fun addQuarantine(quarantine: Quarantine): AppResult<Quarantine>
    /** Libération : actualEndDate renseigné par défaut, alerte résolue, événement journalisé. */
    suspend fun updateQuarantine(quarantine: Quarantine): AppResult<Quarantine>

    // ---- LOT H5 (additif, aucune signature existante modifiée) ----

    /**
     * Édition d'un traitement : createdAt préservé, délais d'attente RECALCULÉS,
     * alertes d'attente précédentes résolues puis recréées si un délai subsiste.
     * Mêmes garde-fous que [recordTreatment] (dose finie > 0, durée ≥ 1, délais ≥ 0, date non future).
     */
    suspend fun updateTreatment(treatment: Treatment): AppResult<Treatment>

    /** Upsert d'un vaccin (édition du catalogue) : createdAt préservé, changelog CREATE ou UPDATE. */
    suspend fun saveVaccine(vaccine: Vaccine): AppResult<Vaccine>

    /**
     * Édition d'une vaccination : createdAt préservé, rappel RECALCULÉ depuis le vaccin si non saisi,
     * alerte de rappel précédente résolue puis recréée si un rappel subsiste.
     */
    suspend fun updateVaccination(vaccination: Vaccination): AppResult<Vaccination>

    /** Suppression LOGIQUE d'un vaccin : refusée si des vaccinations actives le référencent encore. */
    suspend fun deleteVaccine(id: String): AppResult<Unit>

    /** Suppression LOGIQUE d'un médicament : refusée si des traitements actifs le référencent encore. */
    suspend fun deleteMedication(id: String): AppResult<Unit>

    /** Soins actifs sur une période bornée (analyses exactes, sans troncature). */
    fun observeTreatmentsBetween(from: LocalDate, to: LocalDate): Flow<List<Treatment>>

    /** Observations actives sur une période bornée. */
    fun observeRecordsBetween(from: LocalDate, to: LocalDate): Flow<List<HealthRecord>>

    /** Coprologies actives sur une période bornée (triage + FECRT). */
    fun observeCoprologyBetween(from: LocalDate, to: LocalDate): Flow<List<CoprologyTest>>

    /** Dernière dose par (animal, vaccin) : rappels exacts (une revaccination annule l'ancien rappel). */
    fun observeLatestVaccinations(): Flow<List<Vaccination>>
}

interface NutritionRepository {
    fun observeFeedstuffs(): Flow<List<Feedstuff>>
    suspend fun saveFeedstuff(feedstuff: Feedstuff): AppResult<Feedstuff>
    /** Refusé si l'aliment est référencé par un stock ou une ration active. */
    suspend fun deleteFeedstuff(id: String): AppResult<Unit>
    fun observeStocks(): Flow<List<FeedStock>>
    fun observeLowStocks(): Flow<List<FeedStock>>
    suspend fun saveStock(stock: FeedStock): AppResult<FeedStock>
    suspend fun deleteStock(id: String): AppResult<Unit>
    /** Mouvement de stock transactionnel : quantité + mouvement + alerte seuil bas DÉDUPLIQUÉE. */
    suspend fun recordStockMovement(movement: FeedStockMovement): AppResult<FeedStockMovement>
    fun observeMovements(stockId: String): Flow<List<FeedStockMovement>>
    fun observeRations(): Flow<List<Ration>>
    suspend fun saveRation(ration: Ration, ingredients: List<RationIngredient>): AppResult<Ration>
    suspend fun deleteRation(id: String): AppResult<Unit>
    suspend fun rationIngredients(rationId: String): List<RationIngredient>
    /** Distribution transactionnelle : sortie de stock + MOUVEMENT tracé + alerte éventuelle. */
    suspend fun recordDistribution(distribution: FeedDistribution): AppResult<FeedDistribution>
    fun observeDistributions(): Flow<List<FeedDistribution>>

    // ---- LOT N2 (additif, aucune signature existante modifiée) ----

    /** Mouvements OUT tracés depuis [from] (consommation observée, tous stocks actifs). */
    fun observeOutMovementsSince(from: LocalDate): Flow<List<FeedStockMovement>>

    /**
     * ACHAT D'ALIMENT TRANSACTIONNEL : mouvement IN valorisé (unitCost) + dépense FEED
     * optionnelle dans la devise active (montant RECALCULÉ = quantité × coût unitaire) +
     * lien movement.transactionId + événement PURCHASE. Même pattern que
     * InfrastructureRepository.completeTask : tout ou rien, changelog par entité.
     * Refus : stock introuvable/supprimé, quantité non finie ou ≤ 0, coût non fini ou < 0,
     * date future, partenaire inexistant. Sans dépense, le mouvement reste tracé seul.
     */
    suspend fun recordFeedPurchase(
        stockId: String,
        quantityKg: Double,
        unitCost: Double?,
        date: LocalDate,
        partnerId: String?,
        recordExpense: Boolean,
        currency: String,
        label: String?,
    ): AppResult<FeedStockMovement>

    /**
     * DISTRIBUTION DE RATION PAR LOT/ANIMAL en UNE transaction : pour chaque ingrédient,
     * quantité = kg/j/tête × [headCount], distribution tracée + mouvement OUT valorisé au
     * prix de l'aliment + stock décrémenté + alerte seuil dédupliquée.
     * [stockByFeedstuff] (aliment → stock) prime ; sinon sélection automatique du stock
     * actif le plus rempli de l'aliment. Refus ATOMIQUE (aucune écriture partielle) :
     * ration vide/inexistante, cible absente, effectif < 1, date future, stock manquant,
     * stock ne correspondant pas à l'aliment, ou stock insuffisant pour le total cumulé.
     */
    suspend fun distributeRation(
        rationId: String,
        lotId: String?,
        animalId: String?,
        headCount: Int,
        date: LocalDate,
        stockByFeedstuff: Map<String, String> = emptyMap(),
    ): AppResult<List<FeedDistribution>>
}

/**
 * Production : tonte (laine) + lait, validations, suppressions logiques, vues période.
 *
 * LOT FINAL — quatre opérations professionnelles ajoutées :
 * - vente de lot LIÉE par tonte (transactionnelle, double vente refusée) ;
 * - registre de livraisons de lait (montant recalculé, recette optionnelle) ;
 * - suppression logique d'une livraison ;
 * - lecture bornée des livraisons sur une période.
 */
interface ProductionRepository {
    fun observeShearings(animalId: String): Flow<List<ShearingRecord>>
    fun observeAllShearings(): Flow<List<ShearingRecord>>
    fun observeShearingsBetween(from: LocalDate, to: LocalDate): Flow<List<ShearingRecord>>
    suspend fun addShearing(record: ShearingRecord): AppResult<ShearingRecord>
    /** Suppression LOGIQUE (tombstone + changelog). */
    suspend fun deleteShearing(id: String): AppResult<Unit>

    fun observeMilk(animalId: String): Flow<List<MilkRecord>>
    fun observeAllMilk(): Flow<List<MilkRecord>>
    fun observeMilkBetween(from: LocalDate, to: LocalDate): Flow<List<MilkRecord>>
    suspend fun addMilk(record: MilkRecord): AppResult<MilkRecord>
    suspend fun deleteMilk(id: String): AppResult<Unit>

    /**
     * LOT FINAL — vente de lot TRANSACTIONNELLE : recette WOOL_SALE + saleTransactionId
     * sur CHAQUE tonte sélectionnée (une version de changelog par tonte).
     * Refus : liste vide, tonte inexistante/supprimée, tonte DÉJÀ vendue.
     */
    suspend fun recordWoolSale(
        shearingIds: List<String>,
        transaction: FinancialTransaction,
    ): AppResult<FinancialTransaction>

    /**
     * LOT FINAL — livraison de lait : montant RECALCULÉ (litres × prix final),
     * recette MILK_SALE créée uniquement si [recordIncome].
     */
    suspend fun recordMilkDelivery(delivery: MilkDelivery, recordIncome: Boolean): AppResult<MilkDelivery>
    suspend fun deleteMilkDelivery(id: String): AppResult<Unit>
    fun observeDeliveriesBetween(from: LocalDate, to: LocalDate): Flow<List<MilkDelivery>>
}

/** LOT 1 — Économie : transactions CRUD, partenaires, agrégats, vente transactionnelle. */
interface EconomicsRepository {
    fun observeTransactions(): Flow<List<FinancialTransaction>>
    fun observeTransactionsBetween(from: LocalDate, to: LocalDate): Flow<List<FinancialTransaction>>
    fun observeTransactionsForAnimal(animalId: String): Flow<List<FinancialTransaction>>
    /** Append-only (saisie simple). */
    suspend fun addTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction>
    /** Upsert (édition) : createdAt préservé, changelog CREATE ou UPDATE. */
    suspend fun saveTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction>
    /**
     * Suppression LOGIQUE. LOT FINAL — délie aussi les tontes et livraisons rattachées
     * à cette recette (même transaction Room) : aucun état « vendu fantôme ».
     */
    suspend fun deleteTransaction(id: String): AppResult<Unit>
    fun observeTotal(type: TransactionType, from: LocalDate, to: LocalDate): Flow<Double>
    fun observeCategoryTotals(type: TransactionType, from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>>
    fun observePartners(): Flow<List<Partner>>
    suspend fun addPartner(partner: Partner): AppResult<Partner>
    suspend fun savePartner(partner: Partner): AppResult<Partner>
    /** Refusé si des transactions actives référencent le partenaire. */
    suspend fun deletePartner(id: String): AppResult<Unit>
    /** Vente transactionnelle : animal SOLD + transaction INCOME + événement. */
    suspend fun recordAnimalSale(animalId: String, transaction: FinancialTransaction): AppResult<FinancialTransaction>
}

/** LOT 1 — Infrastructures : équipements, maintenance planifiée, emplacements. */
interface InfrastructureRepository {
    fun observeEquipment(): Flow<List<Equipment>>
    suspend fun saveEquipment(equipment: Equipment): AppResult<Equipment>
    /** Refusé si des tâches actives référencent l'équipement. */
    suspend fun deleteEquipment(id: String): AppResult<Unit>
    fun observeTasks(status: MaintenanceStatus? = null): Flow<List<MaintenanceTask>>
    /** Création/édition d'une tâche PLANIFIÉE (statut piloté par completeTask). */
    suspend fun saveTask(task: MaintenanceTask): AppResult<MaintenanceTask>
    /** Complétion transactionnelle : DONE + dépense MAINTENANCE optionnelle (devise active) + événement. */
    suspend fun completeTask(taskId: String, date: LocalDate, cost: Double?, recordExpense: Boolean, currency: String): AppResult<MaintenanceTask>
    /**
     * Annulation métier : PLANNED → CANCELLED. L'historique est conservé (aucun tombstone),
     * aucune dépense ni événement généré. Refusée si la tâche n'est pas planifiée.
     */
    suspend fun cancelTask(id: String): AppResult<MaintenanceTask>
    suspend fun deleteTask(id: String): AppResult<Unit>
    /** Refusé si animaux, lots, stocks ou équipements actifs utilisent l'emplacement. */
    suspend fun deleteLocation(id: String): AppResult<Unit>
}

interface AttachmentRepository {
    fun observeForOwner(ownerType: String, ownerId: String): Flow<List<Attachment>>
    /**
     * LOT RESSOURCES+ (additif) : TOUTES les pièces jointes actives, tous propriétaires
     * confondus (exploitation, animaux, lots, emplacements, plans). La bibliothèque
     * globale les affiche enfin toutes — auparavant seuls les fichiers FARM/FARM
     * étaient visibles hors vue filtrée. Tombstones exclus (jamais les statistiques).
     */
    fun observeAll(): Flow<List<Attachment>>
    suspend fun getById(id: String): Attachment?
    suspend fun saveAttachment(attachment: Attachment): AppResult<Attachment>
    suspend fun deleteAttachment(id: String): AppResult<Unit>
    suspend fun allActive(): List<Attachment>
}

interface EventRepository {
    fun observeRecentEvents(limit: Int = 50): Flow<List<FarmEvent>>
    fun observeEventsForAnimal(animalId: String): Flow<List<FarmEvent>>
    suspend fun recordEvent(event: FarmEvent): AppResult<FarmEvent>
    fun observeActiveAlerts(): Flow<List<Alert>>
    fun observeActiveAlertCount(): Flow<Int>
    suspend fun recordAlert(alert: Alert): AppResult<Alert>
    suspend fun setAlertStatus(id: String, status: AlertStatus): AppResult<Unit>
}

interface DashboardRepository {
    fun observeLifeStatusCounts(): Flow<Map<LifeStatus, Int>>
    fun observeCategoryCounts(): Flow<Map<AnimalCategory, Int>>
    fun observeAliveCount(): Flow<Int>
    fun observeLotCount(): Flow<Int>
    fun observeActiveAlertCount(): Flow<Int>
    fun observeIncome(from: LocalDate, to: LocalDate): Flow<Double>
    fun observeExpenses(from: LocalDate, to: LocalDate): Flow<Double>
}