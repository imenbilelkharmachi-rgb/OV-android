package com.ovigest.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.time.AppClock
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
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Centre de pilotage — câblage réactif (le calcul métier vit dans [DashboardEngine], pur et testé).
 *
 * CORRECTIFS PERFORMANCE / FRAÎCHEUR (vérifiés sur le code antérieur) :
 *  1. L'assemblage complet (filtrage de ~15 tables, 10 synthèses ×2 périodes, intelligence,
 *     6 séries, besoins) était inliné dans le `combine` terminal → exécuté sur le thread
 *     principal. Il passe désormais par `mapLatest { DashboardEngine.buildState(...) }`
 *     `flowOn(DefaultDispatcher)` : annulable, « dernier gagne », jamais sur l'UI
 *     (alignement strict sur GeneticsViewModel / NutritionViewModel / ReproductionViewModel).
 *  2. `initToday` figeait les fenêtres des requêtes `observeUpcomingKindlings`,
 *     `observeActiveWithdrawals`, `observeVaccinationsDue` : les délais d'attente sanitaire,
 *     rappels vaccinaux et agnelages devenaient silencieusement périmés au changement de jour.
 *     Un flux jour ([dayTicker]) ré-ancré à minuit pilote ces requêtes via `flatMapLatest`
 *     ET fournit la date du moteur : indicateurs et fenêtres partagent la même date.
 *  3. Le cast non sûr `listOf(...)` + `@Suppress("UNCHECKED_CAST")` de HealthData est remplacé
 *     par des combines typés.
 *
 * FONCTIONNEL ADDITIF : le preset de période (MONTH / DAYS30 / YEAR) est mémorisé
 * ([DashboardPeriodStore]) et restauré au démarrage tant que l'éleveur n'a pas touché la
 * période. CUSTOM n'est pas persisté (dates périssables). Les filtres restent session-only
 * (le bandeau « sélection active » de l'écran reste la source de vérité).
 *
 * API publique STRICTEMENT inchangée (mêmes méthodes, mêmes types) : aucun écran modifié.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val preferences: DashboardPeriodStore,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val initialToday: LocalDate = LocalDate.ofInstant(clock.now(), zone)

    private val filter = MutableStateFlow(DashboardFilter())
    private val period = MutableStateFlow(
        DashboardPeriod(initialToday.withDayOfMonth(1), initialToday, DashboardPeriod.Preset.MONTH),
    )
    /** Vrai dès que l'éleveur touche la période : la restauration du preset ne doit plus écraser son choix. */
    private var periodTouched = false

    /** Jour courant, ré-émis à chaque minuit (et immédiatement à la souscription). Partagé aux requêtes fenêtrées. */
    private val day: Flow<LocalDate> =
        dayTicker(clock, zone).shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    // Requêtes fenêtrées RÉ-ANCRÉES au changement de jour (correctif de fraîcheur).
    private val upcoming = day.flatMapLatest { d ->
        reproductionRepository.observeUpcomingKindlings(d, d.plusDays(UPCOMING_HORIZON_DAYS))
    }
    private val withdrawals = day.flatMapLatest { d -> healthRepository.observeActiveWithdrawals(d) }
    private val vaccinesDue = day.flatMapLatest { d ->
        healthRepository.observeVaccinationsDue(d.plusDays(VACCINE_DUE_HORIZON_DAYS))
    }

    private data class Refs(
        val breeds: List<Breed>, val lots: List<Lot>, val farmName: String?,
        val currency: String, val milkEnabled: Boolean, val adviceEnabled: Boolean,
        val codes: Map<String, String>,
    )
    private data class Counters(val alerts: Int, val lots: Int)
    private data class Selection(val filter: DashboardFilter, val period: DashboardPeriod, val today: LocalDate)
    private data class ReproData(
        val matings: List<Mating>, val kindlings: List<Kindling>,
        val lambs: List<LambBirth>, val upcoming: List<PregnancyCheck>,
    )
    private data class HealthLists(
        val treatments: List<Treatment>, val records: List<HealthRecord>,
        val coprology: List<CoprologyTest>, val vaccinations: List<Vaccination>,
    )
    private data class HealthData(
        val treatments: List<Treatment>, val records: List<HealthRecord>,
        val coprology: List<CoprologyTest>, val vaccinations: List<Vaccination>,
        val withdrawals: List<Treatment>, val vaccinesDue: List<Vaccination>,
        val quarantines: List<Quarantine>,
    )
    private data class NutritionData(
        val feedstuffs: List<Feedstuff>, val stocks: List<FeedStock>,
        val lowStocks: List<FeedStock>, val distributions: List<FeedDistribution>,
    )
    private data class EconData(
        val transactions: List<FinancialTransaction>, val shearings: List<ShearingRecord>,
        val milk: List<MilkRecord>,
    )
    private data class DomainData(
        val repro: ReproData, val health: HealthData, val weighings: List<Weighing>,
        val nutrition: NutritionData, val econ: EconData,
    )
    private data class Raw(
        val animals: List<Animal>, val refs: Refs, val counters: Counters,
        val selection: Selection, val domain: DomainData,
    )

    private val refs = combine(
        breedRepository.observeBreeds(),
        flockRepository.observeLots(),
        settingsRepository.observePreferences(),
        flockRepository.observePedigreeLinks(),
    ) { breeds, lots, prefs, links ->
        Refs(
            breeds, lots, prefs.farm?.name, prefs.currencyCode,
            prefs.milkRecordingEnabled, prefs.adviceEnabled,
            links.associate { it.id to it.code },
        )
    }

    private val counters = combine(
        dashboardRepository.observeActiveAlertCount(),
        dashboardRepository.observeLotCount(),
    ) { alerts, lots -> Counters(alerts, lots) }

    private val selection = combine(filter, period, day) { f, p, d -> Selection(f, p, d) }

    private val repro = combine(
        reproductionRepository.observeMatings(),
        reproductionRepository.observeKindlings(),
        domainRepository.observeAllLambs(),
        upcoming,
    ) { matings, kindlings, lambs, up -> ReproData(matings, kindlings, lambs, up) }

    private val health = combine(
        combine(
            domainRepository.observeAllTreatments(),
            domainRepository.observeAllRecords(),
            domainRepository.observeAllCoprology(),
            domainRepository.observeAllVaccinations(),
        ) { t, r, c, v -> HealthLists(t, r, c, v) },
        combine(withdrawals, vaccinesDue, healthRepository.observeActiveQuarantines()) { w, d, q -> Triple(w, d, q) },
    ) { lists, windowed ->
        HealthData(
            lists.treatments, lists.records, lists.coprology, lists.vaccinations,
            windowed.first, windowed.second, windowed.third,
        )
    }

    private val nutrition = combine(
        nutritionRepository.observeFeedstuffs(),
        nutritionRepository.observeStocks(),
        nutritionRepository.observeLowStocks(),
        nutritionRepository.observeDistributions(),
    ) { feeds, stocks, low, distributions -> NutritionData(feeds, stocks, low, distributions) }

    private val econ = combine(
        economicsRepository.observeTransactions(),
        productionRepository.observeAllShearings(),
        productionRepository.observeAllMilk(),
    ) { transactions, shearings, milk -> EconData(transactions, shearings, milk) }

    private val domain = combine(repro, health, domainRepository.observeAllWeighings(), nutrition, econ) { r, h, w, n, e ->
        DomainData(r, h, w, n, e)
    }

    val state: StateFlow<DashboardUiState> = combine(
        flockRepository.observeAnimals(),
        refs,
        counters,
        selection,
        domain,
    ) { animals, references, counts, sel, dom -> Raw(animals, references, counts, sel, dom) }
        .mapLatest { raw ->
            DashboardEngine.buildState(
                DashboardInput(
                    today = raw.selection.today,
                    animals = raw.animals,
                    breeds = raw.refs.breeds,
                    lots = raw.refs.lots,
                    codes = raw.refs.codes,
                    farmName = raw.refs.farmName,
                    currency = raw.refs.currency,
                    milkEnabled = raw.refs.milkEnabled,
                    adviceEnabled = raw.refs.adviceEnabled,
                    alertCount = raw.counters.alerts,
                    lotCount = raw.counters.lots,
                    filter = raw.selection.filter,
                    period = raw.selection.period,
                    matings = raw.domain.repro.matings,
                    kindlings = raw.domain.repro.kindlings,
                    lambs = raw.domain.repro.lambs,
                    upcoming = raw.domain.repro.upcoming,
                    treatments = raw.domain.health.treatments,
                    records = raw.domain.health.records,
                    coprology = raw.domain.health.coprology,
                    vaccinations = raw.domain.health.vaccinations,
                    withdrawals = raw.domain.health.withdrawals,
                    vaccinesDue = raw.domain.health.vaccinesDue,
                    quarantines = raw.domain.health.quarantines,
                    weighings = raw.domain.weighings,
                    feedstuffs = raw.domain.nutrition.feedstuffs,
                    stocks = raw.domain.nutrition.stocks,
                    lowStocks = raw.domain.nutrition.lowStocks,
                    distributions = raw.domain.nutrition.distributions,
                    transactions = raw.domain.econ.transactions,
                    shearings = raw.domain.econ.shearings,
                    milk = raw.domain.econ.milk,
                ),
            )
        }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    init {
        // Restauration du preset mémorisé, une seule fois, sans écraser un choix déjà fait.
        viewModelScope.launch {
            val stored = preferences.preset.first()
            if (!periodTouched) {
                val preset = stored?.let { runCatching { DashboardPeriod.Preset.valueOf(it) }.getOrNull() }
                if (preset != null && preset != DashboardPeriod.Preset.CUSTOM) {
                    applyPreset(preset, persist = false)
                }
            }
        }
    }

    // ---- Filtres (API historique inchangée) ----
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

    // ---- Période ----
    fun setPreset(preset: DashboardPeriod.Preset) {
        if (preset == DashboardPeriod.Preset.CUSTOM) return
        periodTouched = true
        applyPreset(preset, persist = true)
    }

    fun setCustomPeriod(from: LocalDate, to: LocalDate) {
        if (to.isBefore(from)) return
        periodTouched = true
        // CUSTOM n'est pas persisté : ses dates deviendraient fausses au prochain démarrage.
        period.value = DashboardPeriod(from, to, DashboardPeriod.Preset.CUSTOM)
    }

    private fun applyPreset(preset: DashboardPeriod.Preset, persist: Boolean) {
        val today = LocalDate.ofInstant(clock.now(), zone)
        val (from, to) = when (preset) {
            DashboardPeriod.Preset.MONTH -> today.withDayOfMonth(1) to today
            DashboardPeriod.Preset.DAYS30 -> today.minusDays(29) to today
            DashboardPeriod.Preset.YEAR -> today.withDayOfYear(1) to today
            DashboardPeriod.Preset.CUSTOM -> return
        }
        period.value = DashboardPeriod(from, to, preset)
        if (persist) viewModelScope.launch { preferences.setPreset(preset.name) }
    }

    private companion object {
        /** Horizons historiques des requêtes fenêtrées (inchangés). */
        const val UPCOMING_HORIZON_DAYS = 120L
        const val VACCINE_DUE_HORIZON_DAYS = 60L
    }
}

/**
 * Flux du jour courant : émet immédiatement la date du jour (horloge injectable), puis
 * se ré-émet à chaque minuit local. Pur vis-à-vis de l'horloge : testable avec un TestScope
 * dont le scheduler pilote [clock]. La garde `coerceAtLeast(1)` évite toute boucle serrée
 * si l'horloge système recule (NTP) ; `atStartOfDay(zone)` absorbe les changements d'heure.
 */
internal fun dayTicker(clock: AppClock, zone: ZoneId): Flow<LocalDate> = flow {
    while (currentCoroutineContext().isActive) {
        val now = clock.now().atZone(zone)
        val today = now.toLocalDate()
        emit(today)
        val nextMidnight = today.plusDays(1).atStartOfDay(zone)
        delay(Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1L))
    }
}