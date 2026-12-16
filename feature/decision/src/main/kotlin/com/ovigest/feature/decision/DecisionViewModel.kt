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

/**
 * Câblage réactif du module Décision — aligné STRICTEMENT sur DashboardViewModel :
 * combines typés, mapLatest + flowOn(DefaultDispatcher) (jamais de calcul sur l'UI),
 * jour courant ré-ancré à minuit (requêtes fenêtrées fraîches : délais d'attente,
 * rappels vaccinaux, diagnostics). Toute écriture Room déclenche un recalcul complet :
 * les recommandations s'actualisent automatiquement, sans WorkManager supplémentaire
 * (les rappels quotidiens existants restent dans feature:taskassistant — pas de doublon).
 *
 * CORRECTIF K2 — setSearch : une affectation (search.value = value) est une INSTRUCTION,
 * pas une expression : le corps expression `fun f() = x = y` est illégal en Kotlin.
 * Corps bloc obligatoire (même convention que DashboardViewModel, qui n'utilise la
 * forme `= …` qu'avec des appels de fonction comme filter.update { … }).
 */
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
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val classFilter = MutableStateFlow<AnimalClass?>(null)
    private val search = MutableStateFlow("")

    private val day: Flow<LocalDate> =
        dayTicker(clock, zone).shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val withdrawals = day.flatMapLatest { d -> healthRepository.observeActiveWithdrawals(d) }
    private val vaccinesDue = day.flatMapLatest { d -> healthRepository.observeVaccinationsDue(d.plusDays(60)) }
    private val checks = day.flatMapLatest { d ->
        reproductionRepository.observePregnancyChecksBetween(d.minusDays(420), d.plusDays(170))
    }

    private data class Refs(
        val breeds: List<com.ovigest.core.domain.model.Breed>,
        val lots: List<com.ovigest.core.domain.model.Lot>,
        val pedigree: List<com.ovigest.core.domain.model.PedigreeLink>,
        val currency: String,
        val country: FarmCountry,
        val milkEnabled: Boolean,
    )

    private val refs = combine(
        breedRepository.observeBreeds(),
        flockRepository.observeLots(),
        flockRepository.observePedigreeLinks(),
        settingsRepository.observePreferences(),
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
        reproductionRepository.observeCampaigns(),
        reproductionRepository.observeMatings(),
        reproductionRepository.observeKindlings(),
        domainRepository.observeAllLambs(),
        checks,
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
            domainRepository.observeAllTreatments(),
            domainRepository.observeAllRecords(),
            domainRepository.observeAllCoprology(),
            healthRepository.observeLatestVaccinations(),
            healthRepository.observeActiveQuarantines(),
        ) { t, r, c, v, q -> Quint(t, r, c, v, q) },
        withdrawals,
        vaccinesDue,
    ) { lists, w, d ->
        HealthData(lists.a, lists.b, lists.c, lists.d, lists.e, w, d)
    }

    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

    private data class NutritionData(
        val stocks: List<com.ovigest.core.domain.model.FeedStock>,
        val lowStocks: List<com.ovigest.core.domain.model.FeedStock>,
        val distributions: List<com.ovigest.core.domain.model.FeedDistribution>,
    )

    private val nutrition = combine(
        nutritionRepository.observeStocks(),
        nutritionRepository.observeLowStocks(),
        nutritionRepository.observeDistributions(),
    ) { s, l, d -> NutritionData(s, l, d) }

    private data class EconData(
        val transactions: List<com.ovigest.core.domain.model.FinancialTransaction>,
        val milk: List<com.ovigest.core.domain.model.MilkRecord>,
    )

    private val econ = combine(
        economicsRepository.observeTransactions(),
        productionRepository.observeAllMilk(),
    ) { t, m -> EconData(t, m) }

    private data class Selection(val today: LocalDate, val filter: AnimalClass?, val query: String)
    private val selection = combine(day, classFilter, search) { d, f, q -> Selection(d, f, q) }

    private data class Raw(
        val animals: List<com.ovigest.core.domain.model.Animal>,
        val refs: Refs,
        val repro: ReproData,
        val health: HealthData,
        val nutrition: NutritionData,
        val econ: EconData,
        val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val targets: List<com.ovigest.core.domain.model.GrowthTarget>,
        val selection: Selection,
    )

    val state: StateFlow<DecisionUiState> = combine(
        combine(
            flockRepository.observeAnimals(),
            refs,
            repro,
            health,
            nutrition,
        ) { animals, r, rp, h, n -> RawPart1(animals, r, rp, h, n) },
        combine(econ, domainRepository.observeAllWeighings(), growthRepository.observeAllTargets(), selection) { e, w, t, s ->
            RawPart2(e, w, t, s)
        },
    ) { p1, p2 ->
        Raw(p1.animals, p1.refs, p1.repro, p1.health, p1.nutrition, p2.econ, p2.weighings, p2.targets, p2.selection)
    }
        .mapLatest { raw ->
            val report = DecisionEngine.analyze(
                DecisionInput(
                    today = raw.selection.today,
                    animals = raw.animals,
                    breeds = raw.refs.breeds,
                    lots = raw.refs.lots,
                    pedigree = raw.refs.pedigree,
                    campaigns = raw.repro.campaigns,
                    matings = raw.repro.matings,
                    kindlings = raw.repro.kindlings,
                    lambs = raw.repro.lambs,
                    pregnancyChecks = raw.repro.checks,
                    weighings = raw.weighings,
                    growthTargets = raw.targets,
                    treatments = raw.health.treatments,
                    healthRecords = raw.health.records,
                    coprology = raw.health.coprology,
                    latestVaccinations = raw.health.latestVaccinations,
                    vaccinesDue = raw.health.vaccinesDue,
                    withdrawals = raw.health.withdrawals,
                    quarantines = raw.health.quarantines,
                    stocks = raw.nutrition.stocks,
                    lowStockIds = raw.nutrition.lowStocks.map { it.id }.toSet(),
                    distributions = raw.nutrition.distributions,
                    transactions = raw.econ.transactions,
                    milkRecords = raw.econ.milk,
                    currency = raw.refs.currency,
                    country = raw.refs.country,
                    milkEnabled = raw.refs.milkEnabled,
                ),
            )
            DecisionUiState(report, raw.selection.filter, raw.selection.query, loading = false)
        }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecisionUiState())

    private data class RawPart1(
        val animals: List<com.ovigest.core.domain.model.Animal>,
        val refs: Refs, val repro: ReproData, val health: HealthData, val nutrition: NutritionData,
    )

    private data class RawPart2(
        val econ: EconData,
        val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val targets: List<com.ovigest.core.domain.model.GrowthTarget>,
        val selection: Selection,
    )

    fun setClassFilter(value: AnimalClass?) = classFilter.update { if (it == value) null else value }

    // CORRECTIF K2 : corps BLOC (une affectation n'est pas une expression en Kotlin).
    fun setSearch(value: String) {
        search.value = value
    }
}

/** Jour courant ré-émis à minuit (même garde NTP que le centre de pilotage). */
private fun dayTicker(clock: AppClock, zone: ZoneId): Flow<LocalDate> = flow {
    while (currentCoroutineContext().isActive) {
        val now = clock.now().atZone(zone)
        val today = now.toLocalDate()
        emit(today)
        val nextMidnight = today.plusDays(1).atStartOfDay(zone)
        delay(Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1L))
    }
}