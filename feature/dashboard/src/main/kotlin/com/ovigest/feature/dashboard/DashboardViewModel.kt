package com.ovigest.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.DashboardRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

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
    // ---- LOT 3 : intelligence ----
    val intelligence: IntelligenceReport? = null,
)

/**
 * LOT 3 — le tableau de bord analyse CHAQUE émission : anomalies, risques, agenda et prévisions
 * sont recalculés en même temps que les indicateurs (une donnée corrigée fait disparaître
 * son alerte automatiquement). Le réglage adviceEnabled masque les textes de recommandation,
 * jamais les faits mesurés.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    flockRepository: FlockRepository,
    breedRepository: BreedRepository,
    dashboardRepository: DashboardRepository,
    domainRepository: DashboardDomainRepository,
    reproductionRepository: ReproductionRepository,
    healthRepository: HealthRepository,
    nutritionRepository: NutritionRepository,
    economicsRepository: EconomicsRepository,
    productionRepository: ProductionRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val initToday = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val filter = MutableStateFlow(DashboardFilter())
    private val period = MutableStateFlow(
        DashboardPeriod(initToday.withDayOfMonth(1), initToday, DashboardPeriod.Preset.MONTH),
    )

    private data class Refs(
        val breeds: List<Breed>, val lots: List<Lot>, val farmName: String?,
        val currency: String, val milkEnabled: Boolean, val adviceEnabled: Boolean,
        val period: DashboardPeriod, val codes: Map<String, String>,
    )
    private data class Counters(val alerts: Int, val lots: Int)
    private data class Annotated(val animal: Animal, val age: AgeClass?)
    private data class ReproData(
        val matings: List<com.ovigest.core.domain.model.Mating>,
        val kindlings: List<com.ovigest.core.domain.model.Kindling>,
        val lambs: List<com.ovigest.core.domain.model.LambBirth>,
        val upcoming: List<com.ovigest.core.domain.model.PregnancyCheck>,
    )
    private data class HealthData(
        val treatments: List<com.ovigest.core.domain.model.Treatment>,
        val records: List<com.ovigest.core.domain.model.HealthRecord>,
        val coprology: List<com.ovigest.core.domain.model.CoprologyTest>,
        val vaccinations: List<com.ovigest.core.domain.model.Vaccination>,
        val withdrawals: List<com.ovigest.core.domain.model.Treatment>,
        val vaccinesDue: List<com.ovigest.core.domain.model.Vaccination>,
        val quarantines: List<com.ovigest.core.domain.model.Quarantine>,
    )
    private data class NutritionData(
        val feedstuffs: List<com.ovigest.core.domain.model.Feedstuff>,
        val stocks: List<FeedStock>,
        val lowStocks: List<FeedStock>,
        val distributions: List<com.ovigest.core.domain.model.FeedDistribution>,
    )
    private data class EconData(
        val transactions: List<com.ovigest.core.domain.model.FinancialTransaction>,
        val shearings: List<com.ovigest.core.domain.model.ShearingRecord>,
        val milk: List<com.ovigest.core.domain.model.MilkRecord>,
    )
    private data class DomainData(
        val repro: ReproData, val health: HealthData,
        val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val nutrition: NutritionData, val econ: EconData,
    )

    val state: StateFlow<DashboardUiState> = combine(
        flockRepository.observeAnimals(),
        combine(
            breedRepository.observeBreeds(),
            flockRepository.observeLots(),
            settingsRepository.observePreferences(),
            period,
            flockRepository.observePedigreeLinks(),
        ) { breeds, lots, prefs, p, links ->
            Refs(breeds, lots, prefs.farm?.name, prefs.currencyCode, prefs.milkRecordingEnabled, prefs.adviceEnabled, p, links.associate { it.id to it.code })
        },
        combine(
            dashboardRepository.observeActiveAlertCount(),
            dashboardRepository.observeLotCount(),
        ) { alerts, lots -> Counters(alerts, lots) },
        filter,
        combine(
            combine(
                reproductionRepository.observeMatings(),
                reproductionRepository.observeKindlings(),
                domainRepository.observeAllLambs(),
                reproductionRepository.observeUpcomingKindlings(initToday, initToday.plusDays(120)),
            ) { matings, kindlings, lambs, upcoming -> ReproData(matings, kindlings, lambs, upcoming) },
            combine(
                combine(
                    domainRepository.observeAllTreatments(),
                    domainRepository.observeAllRecords(),
                    domainRepository.observeAllCoprology(),
                    domainRepository.observeAllVaccinations(),
                ) { treatments, records, coprology, vaccinations -> listOf(treatments, records, coprology, vaccinations) },
                combine(
                    healthRepository.observeActiveWithdrawals(initToday),
                    healthRepository.observeVaccinationsDue(initToday.plusDays(60)),
                    healthRepository.observeActiveQuarantines(),
                ) { withdrawals, due, quarantines -> Triple(withdrawals, due, quarantines) },
            ) { lists, (withdrawals, due, quarantines) ->
                @Suppress("UNCHECKED_CAST")
                HealthData(
                    lists[0] as List<com.ovigest.core.domain.model.Treatment>,
                    lists[1] as List<com.ovigest.core.domain.model.HealthRecord>,
                    lists[2] as List<com.ovigest.core.domain.model.CoprologyTest>,
                    lists[3] as List<com.ovigest.core.domain.model.Vaccination>,
                    withdrawals, due, quarantines,
                )
            },
            domainRepository.observeAllWeighings(),
            combine(
                nutritionRepository.observeFeedstuffs(),
                nutritionRepository.observeStocks(),
                nutritionRepository.observeLowStocks(),
                nutritionRepository.observeDistributions(),
            ) { feeds, stocks, low, distributions -> NutritionData(feeds, stocks, low, distributions) },
            combine(
                economicsRepository.observeTransactions(),
                productionRepository.observeAllShearings(),
                productionRepository.observeAllMilk(),
            ) { transactions, shearings, milk -> EconData(transactions, shearings, milk) },
        ) { repro, health, weighings, nutrition, econ -> DomainData(repro, health, weighings, nutrition, econ) },
    ) { animals, refs, counters, f, domain ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val annotated = animals.map { Annotated(it, FlockMetrics.ageClass(it.birthDate, today)) }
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

        val range = refs.period.range()
        val prev = range.previous()
        val months = DashboardDomainMetrics.lastMonths(12, today)

        val matings = domain.repro.matings.filter { animalPass(it.eweId) }
        val kindlings = domain.repro.kindlings.filter { animalPass(it.motherId) }
        val kindlingIds = kindlings.map { it.id }.toSet()
        val lambs = domain.repro.lambs.filter { it.kindlingId in kindlingIds || !f.isActive }
        val upcoming = domain.repro.upcoming.filter { animalPass(it.animalId) }
        val treatments = domain.health.treatments.filter { animalPass(it.animalId) }
        val records = domain.health.records.filter { animalPass(it.animalId) }
        val coprology = domain.health.coprology.filter { animalPass(it.animalId) }
        val vaccinations = domain.health.vaccinations.filter { animalPass(it.animalId) }
        val withdrawals = domain.health.withdrawals.filter { animalPass(it.animalId) }
        val quarantines = domain.health.quarantines.filter { animalPass(it.animalId) }
        val weighings = domain.weighings.filter { recordPass(it.animalId, it.lotId) }
        val distributions = domain.nutrition.distributions.filter { recordPass(it.animalId, it.lotId) }
        val transactions = domain.econ.transactions.filter { recordPass(it.animalId, it.lotId) }
        val shearings = domain.econ.shearings.filter { animalPass(it.animalId) }
        val milk = domain.econ.milk.filter { animalPass(it.animalId) }

        val latestWeights = weighings.filter { it.animalId != null }
            .groupBy { it.animalId!! }
            .mapValues { (_, list) -> list.maxByOrNull { it.weighingDate }!!.weightKg }

        val repro = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
        val health = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, range)
        val growth = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
        val lowIds = domain.nutrition.lowStocks.map { it.id }.toSet()
        val nutrition = DashboardDomainMetrics.summarizeNutrition(domain.nutrition.stocks, lowIds, distributions, range)
        val economics = DashboardDomainMetrics.summarizeEconomics(transactions, range, structure.alive)

        // LOT 3 — analyse intelligente sur la MÊME sélection (réactive, honnête, gardée).
        val intelligence = DashboardIntelligence.analyze(
            IntelligenceInput(
                today = today, animals = fullAnimals, repro = repro, economics = economics, growth = growth,
                stocks = domain.nutrition.stocks, lowStockIds = lowIds, distributions = distributions,
                vaccinations = vaccinations, withdrawals = withdrawals, quarantines = quarantines,
                upcoming = upcoming, weighings = weighings, lambs = lambs, kindlings = kindlings,
            ),
        )

        val sexScope = scope(DashboardDimension.SEX)
        val catScope = scope(DashboardDimension.CATEGORY)
        val ageScope = scope(DashboardDimension.AGE)
        val statusScope = scope(DashboardDimension.STATUS)

        DashboardUiState(
            loading = false, farmName = refs.farmName, today = today, filter = f,
            breeds = refs.breeds, lots = refs.lots, codes = refs.codes,
            totalRegistered = annotated.size, lotCount = counters.lots, alertCount = counters.alerts,
            structure = structure,
            sexCounts = sexScope.groupingBy { it.animal.sex }.eachCount(), sexScopeTotal = sexScope.size,
            categoryCounts = catScope.groupingBy { it.animal.category }.eachCount(), categoryScopeTotal = catScope.size,
            ageCounts = ageScope.mapNotNull { it.age }.groupingBy { it }.eachCount(),
            ageUnknownCount = ageScope.count { it.age == null }, ageScopeTotal = ageScope.size,
            statusCounts = statusScope.groupingBy { it.animal.lifeStatus }.eachCount(), statusScopeTotal = statusScope.size,
            period = refs.period, previousPeriod = prev,
            currencyCode = refs.currency, milkEnabled = refs.milkEnabled, adviceEnabled = refs.adviceEnabled,
            pregnantCount = full.count { it.animal.physiologicalStatus == PhysiologicalStatus.PREGNANT },
            upcomingCount = upcoming.size,
            upcomingNext = upcoming.mapNotNull { it.expectedKindlingDate }.minOrNull(),
            withdrawalsCount = withdrawals.size,
            quarantinesCount = quarantines.size,
            vaccinesDueCount = domain.health.vaccinesDue.count { animalPass(it.animalId) },
            repro = repro,
            reproPrev = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, prev),
            health = health,
            healthPrev = DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, prev),
            growth = growth,
            growthPrev = DashboardDomainMetrics.summarizeHerdGrowth(weighings, prev),
            nutrition = nutrition,
            nutritionPrev = DashboardDomainMetrics.summarizeNutrition(domain.nutrition.stocks, lowIds, distributions, prev),
            herdRequirements = DashboardDomainMetrics.herdDailyRequirements(fullAnimals, latestWeights),
            economics = economics,
            economicsPrev = DashboardDomainMetrics.summarizeEconomics(transactions, prev, structure.alive),
            production = DashboardDomainMetrics.summarizeProduction(shearings, milk, range),
            stocks = domain.nutrition.stocks,
            feedNames = domain.nutrition.feedstuffs.associate { it.id to it.name },
            stockFeedIds = domain.nutrition.stocks.associate { it.id to it.feedstuffId },
            lowStockIds = lowIds,
            birthsSeries = DashboardDomainMetrics.monthlySeries(kindlings, months, { it.kindlingDate }, { it.bornAliveCount.toDouble() }),
            treatmentsSeries = DashboardDomainMetrics.monthlySeries(treatments, months, { it.startDate }, { 1.0 }),
            weighingsSeries = DashboardDomainMetrics.monthlySeries(weighings, months, { it.weighingDate }, { 1.0 }),
            distributedSeries = DashboardDomainMetrics.monthlySeries(distributions, months, { it.distributionDate }, { it.quantityKg }),
            incomeSeries = DashboardDomainMetrics.monthlySeries(
                transactions.filter { it.type == com.ovigest.core.domain.model.TransactionType.INCOME },
                months, { it.transactionDate }, { it.amount },
            ),
            expenseSeries = DashboardDomainMetrics.monthlySeries(
                transactions.filter { it.type == com.ovigest.core.domain.model.TransactionType.EXPENSE },
                months, { it.transactionDate }, { it.amount },
            ),
            intelligence = intelligence,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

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

    fun setBreed(id: String?) = filter.update { it.copy(breedId = id) }
    fun toggleBreed(id: String) = filter.update { it.copy(breedId = if (it.breedId == id) null else id) }
    fun setSex(sex: Sex?) = filter.update { it.copy(sex = sex) }
    fun toggleSex(sex: Sex) = filter.update { it.copy(sex = if (it.sex == sex) null else sex) }
    fun setCategory(category: AnimalCategory?) = filter.update { it.copy(category = category) }
    fun toggleCategory(category: AnimalCategory) =
        filter.update { it.copy(category = if (it.category == category) null else category) }
    fun setStatus(status: LifeStatus?) = filter.update { it.copy(lifeStatus = status) }
    fun toggleStatus(status: LifeStatus) =
        filter.update { it.copy(lifeStatus = if (it.lifeStatus == status) null else status) }
    fun setLot(id: String?) = filter.update { it.copy(lotId = id) }
    fun setAgeClass(ageClass: AgeClass?) = filter.update { it.copy(ageClass = ageClass) }
    fun toggleAgeClass(ageClass: AgeClass) =
        filter.update { it.copy(ageClass = if (it.ageClass == ageClass) null else ageClass) }
    fun clearFilters() { filter.value = DashboardFilter() }

    fun setPreset(preset: DashboardPeriod.Preset) {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val (from, to) = when (preset) {
            DashboardPeriod.Preset.MONTH -> today.withDayOfMonth(1) to today
            DashboardPeriod.Preset.DAYS30 -> today.minusDays(29) to today
            DashboardPeriod.Preset.YEAR -> today.withDayOfYear(1) to today
            DashboardPeriod.Preset.CUSTOM -> return
        }
        period.value = DashboardPeriod(from, to, preset)
    }

    fun setCustomPeriod(from: LocalDate, to: LocalDate) {
        if (to.isBefore(from)) return
        period.value = DashboardPeriod(from, to, DashboardPeriod.Preset.CUSTOM)
    }
}