package com.ovigest.feature.dashboard

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.EconomicsSummary
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.FlockStructure
import com.ovigest.core.zootech.HealthSummary
import com.ovigest.core.zootech.HerdGrowthSummary
import com.ovigest.core.zootech.HerdRequirements
import com.ovigest.core.zootech.IntelligenceInput
import com.ovigest.core.zootech.IntelligenceReport
import com.ovigest.core.zootech.MonthlyPoint
import com.ovigest.core.zootech.NutritionSummary
import com.ovigest.core.zootech.ProductionSummary
import com.ovigest.core.zootech.ReproductionSummary
import java.time.LocalDate

/**
 * LOT DASHBOARD — moteur PUR du centre de pilotage (testable JVM, sans Android).
 *
 * Pourquoi ce fichier : l'assemblage complet de l'état (filtrage de ~15 tables, 10 synthèses
 * sur la période courante ET la précédente, intelligence, 6 séries mensuelles, besoins du
 * troupeau) était auparavant inliné dans le `combine` terminal du ViewModel, donc exécuté sur
 * le thread principal. Il est désormais une fonction pure [DashboardEngine.buildState],
 * appelée via `mapLatest` + `flowOn(DefaultDispatcher)` : annulable, « dernier gagne »,
 * jamais sur l'UI (alignement strict sur GeneticsViewModel / NutritionViewModel / ReproductionViewModel).
 *
 * Les types publics (DashboardDomain, DashboardFilter, DashboardPeriod, DashboardUiState)
 * restent dans le MÊME package : leurs noms qualifiés sont inchangés pour les consommateurs
 * (app/OvigestNavHost, écrans du module) — aucune régression de navigation ni d'affichage.
 *
 * Sémantique STRICTEMENT préservée par rapport au calcul historique :
 *  - supprimés logiques exclus (les DAO filtrent déjà deletedAt ; FlockMetrics/les moteurs gardent par défense) ;
 *  - filtres cheptel combinables ; chaque dimension de répartition ignore son propre filtre
 *    (le graphe « sexe » reste complet quand on filtre sur un sexe) ;
 *  - animalPass / recordPass : un filtre au niveau animal domine les enregistrements liés au lot ;
 *  - dénominateur nul → null (« — »), jamais de valeur inventée.
 */

/** Domaines du centre de pilotage. LOT 3 : PILOT (onglet intelligent, ouvert par défaut). */
enum class DashboardDomain { PILOT, FLOCK, REPRODUCTION, HEALTH, GROWTH, NUTRITION, ECONOMICS }

enum class DashboardDimension { BREED, SEX, CATEGORY, STATUS, LOT, AGE }

data class DashboardFilter(
    val breedId: String? = null,
    val sex: Sex? = null,
    val category: AnimalCategory? = null,
    val lifeStatus: LifeStatus? = null,
    val lotId: String? = null,
    val ageClass: AgeClass? = null,
) {
    val isActive: Boolean
        get() = breedId != null || sex != null || category != null ||
            lifeStatus != null || lotId != null || ageClass != null
    val isAnimalLevel: Boolean
        get() = breedId != null || sex != null || category != null || lifeStatus != null || ageClass != null
}

data class DashboardPeriod(val from: LocalDate, val to: LocalDate, val preset: Preset) {
    enum class Preset { MONTH, DAYS30, YEAR, CUSTOM }
    fun range() = DateRange(from, to)
}

data class DashboardUiState(
    val loading: Boolean = true,
    val farmName: String? = null,
    val today: LocalDate? = null,
    val filter: DashboardFilter = DashboardFilter(),
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val totalRegistered: Int = 0,
    val lotCount: Int = 0,
    val alertCount: Int = 0,
    val structure: FlockStructure? = null,
    val sexCounts: Map<Sex, Int> = emptyMap(),
    val sexScopeTotal: Int = 0,
    val categoryCounts: Map<AnimalCategory, Int> = emptyMap(),
    val categoryScopeTotal: Int = 0,
    val ageCounts: Map<AgeClass, Int> = emptyMap(),
    val ageUnknownCount: Int = 0,
    val ageScopeTotal: Int = 0,
    val statusCounts: Map<LifeStatus, Int> = emptyMap(),
    val statusScopeTotal: Int = 0,
    val period: DashboardPeriod? = null,
    val previousPeriod: DateRange? = null,
    val currencyCode: String = "TND",
    val milkEnabled: Boolean = false,
    val adviceEnabled: Boolean = true,
    val pregnantCount: Int = 0,
    val upcomingCount: Int = 0,
    val upcomingNext: LocalDate? = null,
    val withdrawalsCount: Int = 0,
    val quarantinesCount: Int = 0,
    val vaccinesDueCount: Int = 0,
    val repro: ReproductionSummary? = null,
    val reproPrev: ReproductionSummary? = null,
    val health: HealthSummary? = null,
    val healthPrev: HealthSummary? = null,
    val growth: HerdGrowthSummary? = null,
    val growthPrev: HerdGrowthSummary? = null,
    val nutrition: NutritionSummary? = null,
    val nutritionPrev: NutritionSummary? = null,
    val herdRequirements: HerdRequirements? = null,
    val economics: EconomicsSummary? = null,
    val economicsPrev: EconomicsSummary? = null,
    val production: ProductionSummary? = null,
    val stocks: List<FeedStock> = emptyList(),
    val feedNames: Map<String, String> = emptyMap(),
    val stockFeedIds: Map<String, String> = emptyMap(),
    val lowStockIds: Set<String> = emptySet(),
    val birthsSeries: List<MonthlyPoint> = emptyList(),
    val treatmentsSeries: List<MonthlyPoint> = emptyList(),
    val weighingsSeries: List<MonthlyPoint> = emptyList(),
    val distributedSeries: List<MonthlyPoint> = emptyList(),
    val incomeSeries: List<MonthlyPoint> = emptyList(),
    val expenseSeries: List<MonthlyPoint> = emptyList(),
    val intelligence: IntelligenceReport? = null,
)

/**
 * Entrées brutes du moteur (déjà journalisées par les repositories ; les tombstones sont
 * exclus en amont par les requêtes Room). [today] provient du flux jour du ViewModel
 * (ré-ancré à minuit) : les fenêtres et les indicateurs partagent LA MÊME date du jour.
 * Tous les champs sauf [today] ont des défauts neutres : les tests construisent des
 * entrées minimales sans bruit.
 */
internal data class DashboardInput(
    val today: LocalDate,
    val animals: List<Animal> = emptyList(),
    val breeds: List<Breed> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val farmName: String? = null,
    val currency: String = "TND",
    val milkEnabled: Boolean = false,
    val adviceEnabled: Boolean = true,
    val alertCount: Int = 0,
    val lotCount: Int = 0,
    val filter: DashboardFilter = DashboardFilter(),
    val period: DashboardPeriod = DashboardPeriod(today.withDayOfMonth(1), today, DashboardPeriod.Preset.MONTH),
    val matings: List<Mating> = emptyList(),
    val kindlings: List<Kindling> = emptyList(),
    val lambs: List<LambBirth> = emptyList(),
    val upcoming: List<PregnancyCheck> = emptyList(),
    val treatments: List<Treatment> = emptyList(),
    val records: List<HealthRecord> = emptyList(),
    val coprology: List<CoprologyTest> = emptyList(),
    val vaccinations: List<Vaccination> = emptyList(),
    val withdrawals: List<Treatment> = emptyList(),
    val vaccinesDue: List<Vaccination> = emptyList(),
    val quarantines: List<Quarantine> = emptyList(),
    val weighings: List<Weighing> = emptyList(),
    val feedstuffs: List<Feedstuff> = emptyList(),
    val stocks: List<FeedStock> = emptyList(),
    val lowStocks: List<FeedStock> = emptyList(),
    val distributions: List<FeedDistribution> = emptyList(),
    val transactions: List<FinancialTransaction> = emptyList(),
    val shearings: List<ShearingRecord> = emptyList(),
    val milk: List<MilkRecord> = emptyList(),
)

internal object DashboardEngine {

    private data class Annotated(val animal: Animal, val age: AgeClass?)

    /** Analyse complète — fonction pure, annulable, exécutée sur Dispatchers.Default par le ViewModel. */
    fun buildState(input: DashboardInput): DashboardUiState {
        val today = input.today
        val f = input.filter
        val annotated = input.animals.map { Annotated(it, FlockMetrics.ageClass(it.birthDate, today)) }
        fun scope(ignore: DashboardDimension?): List<Annotated> = annotated.filter { matches(it, f, ignore) }
        val full = scope(null)
        val fullAnimals = full.map { it.animal }
        val structure = FlockMetrics.summarize(fullAnimals, today)
        val ids = full.map { it.animal.id }.toSet()

        fun animalPass(id: String?): Boolean = !f.isActive || (id != null && id in ids)
        fun recordPass(animalId: String?, lotId: String?): Boolean = when {
            !f.isActive -> true
            animalId != null -> animalId in ids
            lotId != null -> (f.lotId == null || f.lotId == lotId) && !f.isAnimalLevel
            else -> !f.isAnimalLevel && f.lotId == null
        }

        val range = input.period.range()
        val prev = range.previous()
        val months = DashboardDomainMetrics.lastMonths(12, today)

        val matings = input.matings.filter { animalPass(it.eweId) }
        val kindlings = input.kindlings.filter { animalPass(it.motherId) }
        val kindlingIds = kindlings.map { it.id }.toSet()
        val lambs = input.lambs.filter { it.kindlingId in kindlingIds || !f.isActive }
        val upcoming = input.upcoming.filter { animalPass(it.animalId) }
        val treatments = input.treatments.filter { animalPass(it.animalId) }
        val records = input.records.filter { animalPass(it.animalId) }
        val coprology = input.coprology.filter { animalPass(it.animalId) }
        val vaccinations = input.vaccinations.filter { animalPass(it.animalId) }
        val withdrawals = input.withdrawals.filter { animalPass(it.animalId) }
        val quarantines = input.quarantines.filter { animalPass(it.animalId) }
        val weighings = input.weighings.filter { recordPass(it.animalId, it.lotId) }
        val distributions = input.distributions.filter { recordPass(it.animalId, it.lotId) }
        val transactions = input.transactions.filter { recordPass(it.animalId, it.lotId) }
        val shearings = input.shearings.filter { animalPass(it.animalId) }
        val milk = input.milk.filter { animalPass(it.animalId) }

        val latestWeights = weighings.filter { it.animalId != null }
            .groupBy { it.animalId!! }
            .mapValues { (_, list) -> list.maxByOrNull { it.weighingDate }!!.weightKg }

        val repro = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
        val health = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, range)
        val growth = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
        val lowIds = input.lowStocks.map { it.id }.toSet()
        val nutrition = DashboardDomainMetrics.summarizeNutrition(input.stocks, lowIds, distributions, range)
        val economics = DashboardDomainMetrics.summarizeEconomics(transactions, range, structure.alive)

        // LOT 3 — analyse intelligente sur la MÊME sélection (réactive, honnête, gardée).
        val intelligence = DashboardIntelligence.analyze(
            IntelligenceInput(
                today = today, animals = fullAnimals, repro = repro, economics = economics, growth = growth,
                stocks = input.stocks, lowStockIds = lowIds, distributions = distributions,
                vaccinations = vaccinations, withdrawals = withdrawals, quarantines = quarantines,
                upcoming = upcoming, weighings = weighings, lambs = lambs, kindlings = kindlings,
            ),
        )

        val sexScope = scope(DashboardDimension.SEX)
        val catScope = scope(DashboardDimension.CATEGORY)
        val ageScope = scope(DashboardDimension.AGE)
        val statusScope = scope(DashboardDimension.STATUS)

        return DashboardUiState(
            loading = false, farmName = input.farmName, today = today, filter = f,
            breeds = input.breeds, lots = input.lots, codes = input.codes,
            totalRegistered = annotated.size, lotCount = input.lotCount, alertCount = input.alertCount,
            structure = structure,
            sexCounts = sexScope.groupingBy { it.animal.sex }.eachCount(), sexScopeTotal = sexScope.size,
            categoryCounts = catScope.groupingBy { it.animal.category }.eachCount(), categoryScopeTotal = catScope.size,
            ageCounts = ageScope.mapNotNull { it.age }.groupingBy { it }.eachCount(),
            ageUnknownCount = ageScope.count { it.age == null }, ageScopeTotal = ageScope.size,
            statusCounts = statusScope.groupingBy { it.animal.lifeStatus }.eachCount(), statusScopeTotal = statusScope.size,
            period = input.period, previousPeriod = prev,
            currencyCode = input.currency, milkEnabled = input.milkEnabled, adviceEnabled = input.adviceEnabled,
            pregnantCount = full.count { it.animal.physiologicalStatus == PhysiologicalStatus.PREGNANT },
            upcomingCount = upcoming.size,
            upcomingNext = upcoming.mapNotNull { it.expectedKindlingDate }.minOrNull(),
            withdrawalsCount = withdrawals.size,
            quarantinesCount = quarantines.size,
            vaccinesDueCount = input.vaccinesDue.count { animalPass(it.animalId) },
            repro = repro,
            reproPrev = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, prev),
            health = health,
            healthPrev = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, prev),
            growth = growth,
            growthPrev = DashboardDomainMetrics.summarizeHerdGrowth(weighings, prev),
            nutrition = nutrition,
            nutritionPrev = DashboardDomainMetrics.summarizeNutrition(input.stocks, lowIds, distributions, prev),
            herdRequirements = DashboardDomainMetrics.herdDailyRequirements(fullAnimals, latestWeights),
            economics = economics,
            economicsPrev = DashboardDomainMetrics.summarizeEconomics(transactions, prev, structure.alive),
            production = DashboardDomainMetrics.summarizeProduction(shearings, milk, range),
            stocks = input.stocks,
            feedNames = input.feedstuffs.associate { it.id to it.name },
            stockFeedIds = input.stocks.associate { it.id to it.feedstuffId },
            lowStockIds = lowIds,
            birthsSeries = DashboardDomainMetrics.monthlySeries(kindlings, months, { it.kindlingDate }, { it.bornAliveCount.toDouble() }),
            treatmentsSeries = DashboardDomainMetrics.monthlySeries(treatments, months, { it.startDate }, { 1.0 }),
            weighingsSeries = DashboardDomainMetrics.monthlySeries(weighings, months, { it.weighingDate }, { 1.0 }),
            distributedSeries = DashboardDomainMetrics.monthlySeries(distributions, months, { it.distributionDate }, { it.quantityKg }),
            incomeSeries = DashboardDomainMetrics.monthlySeries(
                transactions.filter { it.type == TransactionType.INCOME },
                months, { it.transactionDate }, { it.amount },
            ),
            expenseSeries = DashboardDomainMetrics.monthlySeries(
                transactions.filter { it.type == TransactionType.EXPENSE },
                months, { it.transactionDate }, { it.amount },
            ),
            intelligence = intelligence,
        )
    }

    private fun matches(row: Annotated, f: DashboardFilter, ignore: DashboardDimension?): Boolean {
        val a = row.animal
        if (ignore != DashboardDimension.BREED && f.breedId != null && a.breedId != f.breedId) return false
        if (ignore != DashboardDimension.SEX && f.sex != null && a.sex != f.sex) return false
        if (ignore != DashboardDimension.CATEGORY && f.category != null && a.category != f.category) return false
        if (ignore != DashboardDimension.STATUS && f.lifeStatus != null && a.lifeStatus != f.lifeStatus) return false
        if (ignore != DashboardDimension.LOT && f.lotId != null && a.lotId != f.lotId) return false
        if (ignore != DashboardDimension.AGE && f.ageClass != null && row.age != f.ageClass) return false
        return true
    }
}