package com.ovigest.core.copilot

import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.time.AppClock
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Source UNIQUE du rapport décisionnel partagé (interface testable, liaison Hilt : CopilotModule). */
interface DecisionReportSource {
    val report: Flow<DecisionReport>
}

/**
 * LOT COPILOT TRANSVERSAL — assemblage réactif des données de TOUS les modules.
 *
 * Extraction STRICTE de l'assemblage historique de DecisionViewModel (mêmes flux,
 * mêmes fenêtres : retraits 730 j, échéances vaccinales 60 j, retards de tâches 90 j,
 * occurrences à venir 7 j) : le module Décision et le copilot consomment la MÊME
 * analyse — aucune duplication de logique, aucune analyse répétitive inutile.
 *
 * Toute écriture CRUD (Room) émet dans ces flux → mapLatest relance l'analyse en
 * annulant la précédente ; shareIn(WhileSubscribed) : le calcul s'arrête quand plus
 * aucune UI n'est abonnée (performance, batterie, 100 % hors ligne).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DecisionFeed @Inject constructor(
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
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
) : DecisionReportSource {

    private val zone: ZoneId = ZoneId.systemDefault()

    private val day: Flow<LocalDate> = dayTicker(clock, zone).shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val withdrawals = day.flatMapLatest { d -> healthRepository.observeActiveWithdrawals(d) }
    private val vaccinesDue = day.flatMapLatest { d -> healthRepository.observeVaccinationsDue(d.plusDays(60)) }
    // COPILOT v2 (A7) : fenêtre élargie à 730 j — le dernier diagnostic d'une brebis reste
    // visible même ancien (la détection de gestation ne dépend plus d'une fenêtre courte).
    private val checks = day.flatMapLatest { d ->
        reproductionRepository.observePregnancyChecksBetween(d.minusDays(730), d.plusDays(170))
    }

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

    // COPILOT v2 (A7) : fenêtre de retards élargie à 90 j — les tâches oubliées restent visibles.
    private val occurrences = day.flatMapLatest { d -> taskAssistantRepository.observeOccurrences(d.minusDays(90), d.plusDays(7)) }
    private val tasks = combine(
        taskAssistantRepository.observePlans(), occurrences, flockRepository.observeLocations(),
    ) { p, o, l -> TaskData(p, o, l) }

    private data class RawPart1(
        val animals: List<com.ovigest.core.domain.model.Animal>, val refs: Refs,
        val repro: ReproData, val health: HealthData, val nutrition: NutritionData,
    )

    private data class RawPart2(
        val today: LocalDate, val econ: EconData,
        val weighings: List<com.ovigest.core.domain.model.Weighing>,
        val targets: List<com.ovigest.core.domain.model.GrowthTarget>, val tasks: TaskData,
    )

    override val report: SharedFlow<DecisionReport> = combine(
        combine(flockRepository.observeAnimals(), refs, repro, health, nutrition) { animals, r, rp, h, n -> RawPart1(animals, r, rp, h, n) },
        combine(day, econ, domainRepository.observeAllWeighings(), growthRepository.observeAllTargets(), tasks) { d, e, w, t, k -> RawPart2(d, e, w, t, k) },
    ) { p1, p2 ->
        DecisionInput(
            today = p2.today, animals = p1.animals, breeds = p1.refs.breeds,
            lots = p1.refs.lots, pedigree = p1.refs.pedigree, campaigns = p1.repro.campaigns,
            matings = p1.repro.matings, kindlings = p1.repro.kindlings, lambs = p1.repro.lambs,
            pregnancyChecks = p1.repro.checks, weighings = p2.weighings, growthTargets = p2.targets,
            treatments = p1.health.treatments, healthRecords = p1.health.records, coprology = p1.health.coprology,
            latestVaccinations = p1.health.latestVaccinations, vaccinesDue = p1.health.vaccinesDue,
            withdrawals = p1.health.withdrawals, quarantines = p1.health.quarantines,
            stocks = p1.nutrition.stocks, lowStockIds = p1.nutrition.lowStocks.map { it.id }.toSet(),
            distributions = p1.nutrition.distributions, transactions = p2.econ.transactions,
            milkRecords = p2.econ.milk, currency = p1.refs.currency, country = p1.refs.country,
            milkEnabled = p1.refs.milkEnabled, bcsScores = p1.nutrition.bcsScores, feedstuffs = p1.nutrition.feedstuffs,
            taskPlans = p2.tasks.plans, taskOccurrences = p2.tasks.occurrences, locations = p2.tasks.locations,
        )
    }
        .mapLatest { input -> DecisionEngine.analyze(input) }
        .flowOn(defaultDispatcher)
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)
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