package com.ovigest.feature.decision

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.decision.AnimalClass
import com.ovigest.core.decision.DecisionEngine
import com.ovigest.core.decision.DecisionInput
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.repository.BodyConditionRepository
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.domain.repository.TaskAssistantRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class DecisionUiState(
    val report: DecisionReport? = null,
    val classFilter: AnimalClass? = null,
    val search: String = "",
    val loading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DecisionViewModel @Inject constructor(
    flockRepository: FlockRepository,
    breedRepository: BreedRepository,
    domainRepository: DashboardDomainRepository,
    reproductionRepository: ReproductionRepository,
    growthRepository: GrowthRepository,
    healthRepository: HealthRepository,
    nutritionRepository: NutritionRepository,
    economicsRepository: EconomicsRepository,
    productionRepository: ProductionRepository,
    settingsRepository: SettingsRepository,
    bodyConditionRepository: BodyConditionRepository,
    taskAssistantRepository: TaskAssistantRepository,
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val classFilter = MutableStateFlow<AnimalClass?>(null)
    private val search = MutableStateFlow("")

    private val day: Flow<LocalDate> = dayTicker(clock, zone).shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val withdrawals = day.flatMapLatest { d -> healthRepository.observeActiveWithdrawals(d) }
    private val vaccinesDue = day.flatMapLatest { d -> healthRepository.observeVaccinationsDue(d.plusDays(60)) }
    // COPILOT v2 (A7) : fenêtre élargie à 730 j — le dernier diagnostic d'une brebis reste
    // visible même ancien (la détection de gestation ne dépend plus d'une fenêtre courte).
    private val checks = day.flatMapLatest { d -> reproductionRepository.observePregnancyChecksBetween(d.minusDays(730), d.plusDays(170)) }

    private data class Refs(
        val breeds: List<com.ovigest.core.domain.model.Breed>,
        val lots: List<com.ovigest.core.domain.model.Lot>,
        val pedigree: List<com.ovigest.core.domain.model.PedigreeLink>,
        val currency: String, val country: FarmCountry, val milkEnabled: Boolean,
    )

    private val refs = combine(
        breedRepository.observeBreeds(), flockRepository.observeLots(),
        flockRepository.observePedigreeLinks(), settingsRepository.observePreferences(),
    ) { breeds, lots, links, prefs ->
        Refs(breeds, lots, links, prefs.currencyCode, prefs.farm?.country ?: FarmCountry.TUNISIA, prefs.milkRecordingEnabled)
    }

    private data class ReproData(
        val campaigns: List<com.ovigest.core.domain.model.MatingCampaign>,
        val matings: List<com.ovigest.core.domain.model.Mating>,
        val kindlings: List<com.ovigest.core.domain.model.Kindling>,
        val lambs: List<com.ovigest.core.domain.model.LambBirth>,
        val checks: List<com.ovigest.core.domain.model.PregnancyCheck>,
    )

    private val repro = combine(
        reproductionRepository.observeCampaigns(), reproductionRepository.observeMatings(),
        reproductionRepository.observeKindlings(), domainRepository.observeAllLambs(), checks,
    ) { c, m, k, l, p -> ReproData(c, m, k, l, p) }

    private data class HealthData(
        val treatments: List<com.ovigest.core.domain.model.Treatment>,
        val records: List<com.ovigest.core.domain.model.HealthRecord>,
        val coprology: List<com.ovigest.core.domain.model.CoprologyTest>,
        val latestVaccinations: List<com.ovigest.core.domain.model.Vaccination>,
        val quarantines: List<com.ovigest.core.domain.model.Quarantine>,
        val withdrawals: List<com.ovigest.core.domain.model.Treatment>,
        val vaccinesDue: List<com.ovigest.core.domain.model.Vaccination>,
    )

    private val health = combine(
        combine(
            domainRepository.observeAllTreatments(), domainRepository.observeAllRecords(),
            domainRepository.observeAllCoprology(), healthRepository.observeLatestVaccinations(),
            healthRepository.observeActiveQuarantines(),
        ) { t, r, c, v, q -> Quint(t, r, c, v, q) },
        withdrawals, vaccinesDue,
    ) { lists, w, d -> HealthData(lists.a, lists.b, lists.c, lists.d, lists.e, w, d) }

    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

    private data class NutritionData(
        val stocks: List<com.ovigest.core.domain.model.FeedStock>,
        val lowStocks: List<com.ovigest.core.domain.model.FeedStock>,
        val distributions: List<com.ovigest.core.domain.model.FeedDistribution>,
        val feedstuffs: List<com.ovigest.core.domain.model.Feedstuff>,
        val bcsScores: List<com.ovigest.core.domain.model.BodyConditionScore>,
    )

    private val nutrition = combine(
        nutritionRepository.observeStocks(), nutritionRepository.observeLowStocks(),
        nutritionRepository.observeDistributions(), nutritionRepository.observeFeedstuffs(),
        bodyConditionRepository.observeAllScores(),
    ) { s, l, d, f, b -> NutritionData(s, l, d, f, b) }

    private data class EconData(
        val transactions: List<com.ovigest.core.domain.model.FinancialTransaction>,
        val milk: List<com.ovigest.core.domain.model.MilkRecord>,
    )

    private val econ = combine(economicsRepository.observeTransactions(), productionRepository.observeAllMilk()) { t, m -> EconData(t, m) }

    private data class TaskData(
        val plans: List<com.ovigest.core.domain.model.TaskPlan>,
        val occurrences: List<com.ovigest.core.domain.model.TaskOccurrence>,
        val locations: List<com.ovigest.core.domain.model.FarmLocation>,
    )

    // COPILOT v2 (A7) : fenêtre de retards élargie à 90 j — les tâches oubliées depuis plus
    // de 30 jours restent visibles dans « Retards » (objectif « ne rien oublier »).
    private val occurrences = day.flatMapLatest { d -> taskAssistantRepository.observeOccurrences(d.minusDays(90), d.plusDays(7)) }
    private val tasks = combine(
        taskAssistantRepository.observePlans(), occurrences, flockRepository.observeLocations(),
    ) { p, o, l -> TaskData(p, o, l) }

    private data class Selection(val today: LocalDate, val filter: AnimalClass?, val query: String)
    private val selection = combine(day, classFilter, search) { d, f, q -> Selection(d, f, q) }

    private data class Raw(
        val animals: List<com.ovigest.core.domain.model.Animal>, val refs: Refs, val repro: ReproData,
        val health: HealthData, val nutrition: NutritionData, val econ: EconData,
        val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val targets: List<com.ovigest.core.domain.model.GrowthTarget>, val selection: Selection,
        val tasks: TaskData,
    )

    val state: StateFlow<DecisionUiState> = combine(
        combine(flockRepository.observeAnimals(), refs, repro, health, nutrition) { animals, r, rp, h, n -> RawPart1(animals, r, rp, h, n) },
        combine(econ, domainRepository.observeAllWeighings(), growthRepository.observeAllTargets(), selection, tasks) { e, w, t, s, k -> RawPart2(e, w, t, s, k) },
    ) { p1, p2 -> Raw(p1.animals, p1.refs, p1.repro, p1.health, p1.nutrition, p2.econ, p2.weighings, p2.targets, p2.selection, p2.tasks) }
        .mapLatest { raw ->
            val report = DecisionEngine.analyze(
                DecisionInput(
                    today = raw.selection.today, animals = raw.animals, breeds = raw.refs.breeds,
                    lots = raw.refs.lots, pedigree = raw.refs.pedigree, campaigns = raw.repro.campaigns,
                    matings = raw.repro.matings, kindlings = raw.repro.kindlings, lambs = raw.repro.lambs,
                    pregnancyChecks = raw.repro.checks, weighings = raw.weighings, growthTargets = raw.targets,
                    treatments = raw.health.treatments, healthRecords = raw.health.records, coprology = raw.health.coprology,
                    latestVaccinations = raw.health.latestVaccinations, vaccinesDue = raw.health.vaccinesDue,
                    withdrawals = raw.health.withdrawals, quarantines = raw.health.quarantines,
                    stocks = raw.nutrition.stocks, lowStockIds = raw.nutrition.lowStocks.map { it.id }.toSet(),
                    distributions = raw.nutrition.distributions, transactions = raw.econ.transactions,
                    milkRecords = raw.econ.milk, currency = raw.refs.currency, country = raw.refs.country,
                    milkEnabled = raw.refs.milkEnabled, bcsScores = raw.nutrition.bcsScores, feedstuffs = raw.nutrition.feedstuffs,
                    taskPlans = raw.tasks.plans, taskOccurrences = raw.tasks.occurrences, locations = raw.tasks.locations,
                ),
            )
            DecisionUiState(report, raw.selection.filter, raw.selection.query, loading = false)
        }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecisionUiState())

    private data class RawPart1(
        val animals: List<com.ovigest.core.domain.model.Animal>, val refs: Refs,
        val repro: ReproData, val health: HealthData, val nutrition: NutritionData,
    )

    private data class RawPart2(
        val econ: EconData, val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val targets: List<com.ovigest.core.domain.model.GrowthTarget>, val selection: Selection,
        val tasks: TaskData,
    )

    fun setClassFilter(value: AnimalClass?) = classFilter.update { if (it == value) null else value }

    fun setSearch(value: String) { search.value = value }
}

private fun dayTicker(clock: AppClock, zone: ZoneId): Flow<LocalDate> = flow {
    while (currentCoroutineContext().isActive) {
        val now = clock.now().atZone(zone)
        val today = now.toLocalDate()
        emit(today)
        val nextMidnight = today.plusDays(1).atStartOfDay(zone)
        delay(Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1L))
    }
}