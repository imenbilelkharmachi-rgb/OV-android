package com.ovigest.feature.reproduction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Alert
import com.ovigest.core.domain.model.AlertDomain
import com.ovigest.core.domain.model.AlertSeverity
import com.ovigest.core.domain.model.AlertStatus
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.HeatObservation
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.MatingMethod
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.EventRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Prévision d'agnelage exposée à l'UI (R2, inchangé). */
data class KindlingForecastUi(
    val eweId: String,
    val date: LocalDate,
    val confirmed: Boolean,
    val fromMating: Boolean,
    val matingId: String?,
    val checkId: String?,
)

/**
 * État du module. Champs LOT 1 / R2 / R3 CONSERVÉS à l'identique ; champ R4 additif :
 * [messageKey] (retour utilisateur des rappels, pattern Growth/Production).
 * [trackedEweCount] / [eligibleEweCount] décrivent la COUVERTURE réelle des diagnostics
 * (option a : lectures ciblées bornées) — l'UI l'affiche, jamais de couverture supposée.
 */
data class ReproductionUiState(
    val matings: List<Mating> = emptyList(),
    val heats: List<HeatObservation> = emptyList(),
    val campaigns: List<MatingCampaign> = emptyList(),
    val upcoming: List<PregnancyCheck> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val ewes: List<Pair<String, String>> = emptyList(),
    val rams: List<Pair<String, String>> = emptyList(),
    val errorKey: String? = null,
    // ---- R2 ----
    val filter: ReproductionFilter = ReproductionFilter(),
    val totalMatings: Int = 0,
    val forecasts: List<KindlingForecastUi> = emptyList(),
    val selectedCheckEweId: String? = null,
    val checkHistory: List<PregnancyCheck> = emptyList(),
    // ---- R3 ----
    val statuses: List<EweStatusUi> = emptyList(),
    val heatInsights: List<HeatInsightUi> = emptyList(),
    val campaignProgress: List<CampaignProgressUi> = emptyList(),
    val kpis: ReproKpisUi? = null,
    val kpiRange: Pair<LocalDate, LocalDate>? = null,
    val agenda: List<ReproAgendaItem> = emptyList(),
    val trackedEweCount: Int = 0,
    val eligibleEweCount: Int = 0,
    // ---- R4 (additif) ----
    val messageKey: String? = null,
)

/**
 * LOT R4 — état du pilotage (flux ADDITIF, séparé de l'état historique, pattern
 * EconomicsViewModel.planning). [audit] null = pas encore calculé. [reminderKeys] =
 * rappels ACTIFS (clé "sourceType:sourceId") → l'UI n'offre jamais un doublon.
 * Périmètre : campagne choisie, sinon 12 derniers mois glissants.
 */
internal data class ReproPilotUiState(
    val loading: Boolean = true,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val campaignId: String? = null,
    val campaigns: List<MatingCampaign> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val audit: ReproductionPerformance.RamAudit? = null,
    val reports: List<ReproductionPerformance.CampaignReport> = emptyList(),
    val reminderKeys: Set<String> = emptySet(),
)

/** Saisie/édition d'une saillie (R2, inchangé). */
data class MatingEntry(
    val id: String? = null,
    val eweId: String,
    val ramId: String? = null,
    val campaignId: String? = null,
    val method: MatingMethod = MatingMethod.CONTROLLED,
    val matingDate: LocalDate,
    val expectedKindlingDate: LocalDate? = null,
    val notes: String? = null,
)

/** Saisie d'un diagnostic avec saillie CHOISIE (R2, inchangé). */
data class CheckEntry(
    val animalId: String,
    val checkDate: LocalDate,
    val result: PregnancyResult,
    val matingId: String? = null,
    val method: String? = null,
    val expectedKindlingDate: LocalDate? = null,
    val notes: String? = null,
)

/**
 * LOT R3/R4 — ViewModel Reproduction.
 *
 * Suivi borné (option a, R3 inchangé) : diagnostics lus PAR BREBIS pour les seules brebis
 * à activité récente (≤ 40). Fertilité / prolificité / intervalle restent exacts.
 *
 * R4 (additif) :
 *  - flux `pilot` : audit de fertilité des béliers + bilans de campagne + vagues d'agnelage,
 *    calculé sur [DefaultDispatcher] (jamais le thread principal), diagnostics EXACTS via
 *    la lecture bornée observePregnancyChecksBetween (fenêtre + TERM_DAYS) ;
 *  - rappels persistants (diagnostic / retour / agnelage) via EventRepository, dédupliqués
 *    (pattern ProductionViewModel) et RÉSOLUS automatiquement dès l'acte réel enregistré
 *    (check, chaleur, saillie ou agnelage postérieur à la création du rappel) ;
 *  - aperçu de la date prévisionnelle calculée par le repository (gestation de la race).
 *
 * Toutes les écritures restent dans les repositories (transaction + changelog + tombstones).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReproductionViewModel @Inject constructor(
    private val repository: ReproductionRepository,
    private val flockRepository: FlockRepository,
    private val breedRepository: BreedRepository,
    private val eventRepository: EventRepository,
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val initToday = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val _errorKey = MutableStateFlow<String?>(null)
    private val _messageKey = MutableStateFlow<String?>(null)
    private val filter = MutableStateFlow(ReproductionFilter())
    private val checkEwe = MutableStateFlow<String?>(null)

    private fun today(): LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

    private val matingsCache = repository.observeMatings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val heatsCache = repository.observeHeats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    // R4 : caches partagés (état principal + pilot + résolution des rappels), même source.
    private val kindlingsCache = repository.observeKindlings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val upcomingCache = repository.observeUpcomingKindlings(
        initToday,
        initToday.plusDays(ReproductionAnalytics.FORECAST_HORIZON_DAYS),
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val alertsCache = eventRepository.observeActiveAlerts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val checkHistory = checkEwe.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePregnancyChecks(id)
    }

    /** Périmètre de suivi : recalculé à chaque changement de données ou de filtre. */
    private val tracked = combine(matingsCache, heatsCache, filter) { matings, heats, current ->
        ReproductionOverview.trackedEwes(matings, heats, current, today())
    }.distinctUntilChanged()

    /** Un flux ciblé PAR brebis suivie (borné), partagé avec la résolution des rappels (R4). */
    private val trackedChecks = tracked.map { it.ids }.distinctUntilChanged().flatMapLatest { ids ->
        if (ids.isEmpty()) flowOf(emptyList())
        else combine(ids.map { repository.observePregnancyChecks(it) }) { arrays -> arrays.flatMap { it } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private data class ReproData(
        val matings: List<Mating>,
        val heats: List<HeatObservation>,
        val campaigns: List<MatingCampaign>,
        val upcoming: List<PregnancyCheck>,
        val kindlings: List<Kindling>,
    )

    private data class Refs(val animals: List<Animal>, val codes: Map<String, String>, val lots: List<Lot>)
    private data class Selection(val filter: ReproductionFilter, val checkEweId: String?, val history: List<PregnancyCheck>)
    private data class Tracked(val scope: TrackedEwes, val checks: List<PregnancyCheck>)

    val state: StateFlow<ReproductionUiState> = combine(
        combine(
            matingsCache,
            heatsCache,
            repository.observeCampaigns(),
            upcomingCache,
            kindlingsCache,
        ) { matings, heats, campaigns, upcoming, kindlings ->
            ReproData(matings, heats, campaigns, upcoming, kindlings)
        },
        combine(
            flockRepository.observeAnimals(),
            flockRepository.observePedigreeLinks(),
            flockRepository.observeLots(),
        ) { animals, links, lots -> Refs(animals, links.associate { it.id to it.code }, lots) },
        combine(filter, checkEwe, checkHistory) { current, id, history -> Selection(current, id, history) },
        combine(tracked, trackedChecks) { scope, checks -> Tracked(scope, checks) },
        combine(_errorKey, _messageKey) { error, message -> error to message },
    ) { data, refs, selection, trackedData, feedback ->
        val today = today()
        val current = selection.filter
        val trackedIds = trackedData.scope.ids.toSet()
        val checks = trackedData.checks

        val trackedAnimals = refs.animals.filter { it.id in trackedIds }
        val statuses = ReproductionAnalytics.eweStatuses(
            animals = trackedAnimals,
            matings = data.matings,
            checks = checks,
            kindlings = data.kindlings,
            heats = data.heats,
            today = today,
        ).map(ReproductionOverview::statusUi)

        val heatInsights = ReproductionAnalytics.heatInsights(
            heats = data.heats.filter { it.eweId in trackedIds },
            matings = data.matings,
            checks = checks,
            today = today,
        ).map(ReproductionOverview::heatUi)

        val forecasts = ReproductionAnalytics.kindlingForecasts(
            matings = data.matings,
            checks = data.upcoming,
            kindlings = data.kindlings,
            today = today,
        )

        // KPI exacts (aucun diagnostic requis) ; non-retour sur le suivi uniquement.
        val range = ReproductionFilters.range(current.period, today)
            ?: DateRange(
                today.minusDays(ReproductionOverview.KPI_DEFAULT_WINDOW_DAYS - 1),
                today,
            )
        val base = ReproductionAnalytics.summarize(
            matings = data.matings, checks = checks, kindlings = data.kindlings,
            heats = data.heats, range = range, today = today,
        )
        val trackedMatings = data.matings.filter { it.deletedAt == null && it.eweId in trackedIds }
        val nonReturn = ReproductionAnalytics.nonReturnRatePercent(trackedMatings, data.heats, checks, today)
        val nonReturnSample = trackedMatings.count {
            !it.matingDate.isAfter(today.minusDays(ReproductionAnalytics.RETURN_WINDOW_END))
        }

        val visibleCampaigns = ReproductionFilters.campaigns(data.campaigns, current, today)
        val progress = visibleCampaigns.map { campaign ->
            val matedIds = data.matings
                .filter { it.deletedAt == null && it.campaignId == campaign.id }
                .map { it.eweId }.toSet()
            ReproductionOverview.campaignUi(
                progress = ReproductionAnalytics.campaignProgress(
                    campaign = campaign, animals = refs.animals, matings = data.matings,
                    checks = checks, kindlings = data.kindlings,
                ),
                partial = matedIds.any { it !in trackedIds },
            )
        }

        ReproductionUiState(
            matings = ReproductionFilters.matings(data.matings, current, today),
            heats = ReproductionFilters.heats(data.heats, current, today),
            campaigns = visibleCampaigns,
            upcoming = data.upcoming,
            lots = refs.lots,
            codes = refs.codes,
            ewes = refs.animals.filter { it.sex == Sex.FEMALE && it.lifeStatus == LifeStatus.ALIVE }
                .map { it.id to it.internalCode },
            rams = refs.animals.filter { it.sex == Sex.MALE && it.lifeStatus == LifeStatus.ALIVE }
                .map { it.id to it.internalCode },
            errorKey = feedback.first,
            messageKey = feedback.second,
            filter = current,
            totalMatings = data.matings.count { it.deletedAt == null },
            forecasts = forecasts.map { forecast ->
                KindlingForecastUi(
                    eweId = forecast.eweId,
                    date = forecast.date,
                    confirmed = forecast.confirmed,
                    fromMating = forecast.source == ReproductionAnalytics.ForecastSource.MATING,
                    matingId = forecast.matingId,
                    checkId = forecast.checkId,
                )
            },
            selectedCheckEweId = selection.checkEweId,
            checkHistory = selection.history,
            statuses = statuses,
            heatInsights = heatInsights,
            campaignProgress = progress,
            kpis = ReproKpisUi(
                matingCount = base.matingCount,
                exposedEwes = base.exposedEwes,
                lambedEwes = base.lambedEwes,
                kindlingCount = base.kindlingCount,
                bornAlive = base.bornAlive,
                stillborn = base.stillborn,
                fertilityPercent = base.fertilityPercent,
                prolificacy = base.prolificacy,
                meanLambingIntervalDays = base.meanLambingIntervalDays,
                nonReturnPercent = nonReturn,
                nonReturnSample = nonReturnSample,
            ),
            kpiRange = range.from to range.to,
            agenda = ReproductionOverview.agenda(today, forecasts, heatInsights, statuses),
            trackedEweCount = trackedData.scope.ids.size,
            eligibleEweCount = trackedData.scope.eligible,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReproductionUiState())

    // ==================== R4 : pilotage (audit béliers + bilans de campagne) ====================

    private val pilotCampaign = MutableStateFlow<String?>(null)

    private data class PilotWindow(val from: LocalDate, val to: LocalDate, val campaignId: String?)
    private data class PilotScope(val checks: List<PregnancyCheck>, val window: PilotWindow)
    private data class PilotData(
        val matings: List<Mating>,
        val heats: List<HeatObservation>,
        val kindlings: List<Kindling>,
    )
    private data class PilotRefs(
        val campaigns: List<MatingCampaign>,
        val animals: List<Animal>,
        val codes: Map<String, String>,
    )

    /** Campagne choisie → [début, fin (ou aujourd'hui)] ; sinon 12 mois glissants. */
    private val pilotWindow = combine(pilotCampaign, repository.observeCampaigns()) { id, campaigns ->
        val today = today()
        val campaign = id?.let { cid -> campaigns.firstOrNull { it.id == cid && it.deletedAt == null } }
        if (campaign != null) {
            PilotWindow(campaign.startDate, (campaign.endDate ?: today).coerceAtMost(today), campaign.id)
        } else {
            PilotWindow(
                today.minusDays(ReproductionPerformance.AUDIT_WINDOW_DAYS - 1),
                today,
                null,
            )
        }
    }

    /** Diagnostics EXACTS de la fenêtre, prolongée de TERM_DAYS (gestation après la lutte). */
    private val pilotChecks = pilotWindow.flatMapLatest { window ->
        repository.observePregnancyChecksBetween(
            window.from,
            window.to.plusDays(ReproductionPerformance.TERM_DAYS),
        )
    }

    internal val pilot: StateFlow<ReproPilotUiState> = combine(
        combine(matingsCache, heatsCache, kindlingsCache) { matings, heats, kindlings ->
            PilotData(matings, heats, kindlings)
        },
        combine(pilotChecks, pilotWindow) { checks, window -> PilotScope(checks, window) },
        combine(
            repository.observeCampaigns(),
            flockRepository.observeAnimals(),
            flockRepository.observePedigreeLinks(),
        ) { campaigns, animals, links ->
            PilotRefs(campaigns, animals, links.associate { it.id to it.code })
        },
        combine(alertsCache, upcomingCache) { alerts, upcoming -> alerts to upcoming },
    ) { data, scope, refs, aux ->
        buildPilot(data, scope, refs, aux.first, aux.second)
    }.flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReproPilotUiState())

    /** Analyse complète du pilotage — pure, exécutée sur Dispatchers.Default. */
    private fun buildPilot(
        data: PilotData,
        scope: PilotScope,
        refs: PilotRefs,
        alerts: List<Alert>,
        upcoming: List<PregnancyCheck>,
    ): ReproPilotUiState {
        val today = today()
        val aliveIds = refs.animals
            .filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
            .mapTo(mutableSetOf()) { it.id }
        val forecasts = ReproductionAnalytics.kindlingForecasts(
            matings = data.matings, checks = upcoming, kindlings = data.kindlings, today = today,
        )
        val audit = ReproductionPerformance.ramAudit(
            matings = data.matings,
            checks = scope.checks,
            kindlings = data.kindlings,
            heats = data.heats,
            aliveIds = aliveIds,
            range = DateRange(scope.window.from, scope.window.to),
            today = today,
            campaignId = scope.window.campaignId,
        )
        val reports = refs.campaigns
            .filter { it.deletedAt == null && (scope.window.campaignId == null || it.id == scope.window.campaignId) }
            .sortedByDescending { it.startDate }
            .map { ReproductionPerformance.campaignReport(it, data.matings, data.kindlings, forecasts) }
        val reminderKeys = alerts
            .filter {
                it.deletedAt == null && it.status == AlertStatus.ACTIVE &&
                    it.sourceType in REPRO_REMINDER_SOURCES && it.sourceId != null
            }
            .map { reproReminderKey(it.sourceType!!, it.sourceId!!) }
            .toSet()
        return ReproPilotUiState(
            loading = false,
            from = scope.window.from,
            to = scope.window.to,
            campaignId = scope.window.campaignId,
            campaigns = refs.campaigns.filter { it.deletedAt == null }.sortedByDescending { it.startDate },
            codes = refs.codes,
            audit = audit,
            reports = reports,
            reminderKeys = reminderKeys,
        )
    }

    fun setPilotCampaign(id: String?) { pilotCampaign.value = id }

    // ==================== R4 : rappels persistants (dédupliqués, auto-résolus) ====================

    private val resolvedReminders = mutableSetOf<String>()

    private data class ResolutionSnapshot(
        val kindlings: List<Kindling>,
        val alerts: List<Alert>,
        val checks: List<PregnancyCheck>,
        val heats: List<HeatObservation>,
        val matings: List<Mating>,
    )

    init {
        // Résolution DÉCLARATIVE : un rappel est clos dès que l'acte réel est enregistré
        // APRÈS sa création, quelle que soit la porte d'entrée (module, fiche animal, sync).
        viewModelScope.launch {
            combine(kindlingsCache, alertsCache, trackedChecks, heatsCache, matingsCache) { k, a, c, h, m ->
                ResolutionSnapshot(k, a, c, h, m)
            }.collect { snapshot ->
                snapshot.alerts
                    .filter {
                        it.deletedAt == null && it.status == AlertStatus.ACTIVE &&
                            it.sourceType in REPRO_REMINDER_SOURCES && it.animalId != null &&
                            it.id !in resolvedReminders
                    }
                    .forEach { alert ->
                        val ewe = alert.animalId!!
                        val done = when (alert.sourceType) {
                            SOURCE_REPRO_CHECK -> snapshot.checks.any {
                                it.deletedAt == null && it.animalId == ewe && it.createdAt >= alert.createdAt
                            }
                            SOURCE_REPRO_RETURN -> snapshot.heats.any {
                                it.deletedAt == null && it.eweId == ewe && it.createdAt >= alert.createdAt
                            } || snapshot.matings.any {
                                it.deletedAt == null && it.eweId == ewe && it.createdAt >= alert.createdAt
                            } || snapshot.checks.any {
                                it.deletedAt == null && it.animalId == ewe &&
                                    isPositiveResult(it.result) && it.createdAt >= alert.createdAt
                            }
                            SOURCE_REPRO_KINDLING -> snapshot.kindlings.any {
                                it.deletedAt == null && it.motherId == ewe && it.createdAt >= alert.createdAt
                            }
                            else -> false
                        }
                        if (done) {
                            resolvedReminders += alert.id
                            eventRepository.setAlertStatus(alert.id, AlertStatus.RESOLVED)
                        }
                    }
            }
        }
    }

    private fun isPositiveResult(result: PregnancyResult): Boolean =
        result == PregnancyResult.SINGLE || result == PregnancyResult.DOUBLE || result == PregnancyResult.MULTIPLE

    private fun createReminder(
        sourceType: String,
        sourceId: String,
        eweId: String,
        due: LocalDate,
        title: String,
        severity: AlertSeverity,
    ) {
        // Déduplication : un rappel ACTIF par (type, source, brebis) — pattern Production.
        if (alertsCache.value.any {
                it.deletedAt == null && it.status == AlertStatus.ACTIVE &&
                    it.sourceType == sourceType && it.sourceId == sourceId && it.animalId == eweId
            }
        ) {
            return
        }
        launchResult {
            val now = clock.now()
            val result = eventRepository.recordAlert(
                Alert(
                    id = newUuid(), domain = AlertDomain.REPRODUCTION, severity = severity,
                    status = AlertStatus.ACTIVE, title = title, message = null,
                    animalId = eweId, sourceType = sourceType, sourceId = sourceId,
                    dueDate = due, resolvedAt = null, createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
            if (result is AppResult.Success) _messageKey.value = "repro_reminder_created"
            result
        }
    }

    /** Rappel de diagnostic (brebis saillie à vérifier / en retard). Un par brebis. */
    fun createCheckReminder(status: EweStatusUi) {
        val due = status.checkDueDate ?: return
        createReminder(SOURCE_REPRO_CHECK, status.eweId, status.eweId, due, "alert_repro_check", AlertSeverity.WARNING)
    }

    /** Rappel de retour en chaleurs suspecté. Un par brebis. */
    fun createReturnReminder(insight: HeatInsightUi) {
        if (!insight.returnSuspected) return
        createReminder(
            SOURCE_REPRO_RETURN, insight.eweId, insight.eweId, insight.nextHeatDate,
            "alert_repro_return", AlertSeverity.WARNING,
        )
    }

    /** Rappel d'agnelage prévu (confirmé ou estimé). Un par prévision (check/saillie). */
    fun createKindlingReminder(forecast: KindlingForecastUi) {
        val sourceId = forecast.checkId ?: forecast.matingId ?: forecast.eweId
        createReminder(SOURCE_REPRO_KINDLING, sourceId, forecast.eweId, forecast.date, "alert_repro_kindling", AlertSeverity.INFO)
    }

    /**
     * R4 — aperçu de la date prévisionnelle que le repository calculera à l'enregistrement
     * (date de saillie + gestation de la race, défaut 150 j). Lecture seule, aucune écriture.
     */
    suspend fun suggestedExpectedKindlingDate(eweId: String?, matingDate: LocalDate): LocalDate? {
        val id = eweId ?: return null
        val ewe = flockRepository.getAnimal(id) ?: return null
        val gestation = ewe.breedId?.let { breedRepository.getBreed(it)?.gestationLengthDays }
            ?: DEFAULT_GESTATION_DAYS
        return ReproductionMetrics.expectedKindlingDate(matingDate, gestation).valueOrNull()
    }

    // ==================== Filtres & sélection (R3, inchangé) ====================

    fun setPeriod(period: ReproductionPeriod) = filter.update { it.copy(period = period) }
    fun setEweFilter(id: String?) = filter.update { it.copy(eweId = id) }
    fun setRamFilter(id: String?) = filter.update { it.copy(ramId = id) }
    fun setCampaignFilter(id: String?) = filter.update { it.copy(campaignId = id) }
    fun clearFilters() { filter.value = ReproductionFilter() }
    fun selectCheckEwe(id: String?) { checkEwe.value = id }
    fun clearError() { _errorKey.value = null }
    fun clearMessage() { _messageKey.value = null }

    private fun fail(key: String) { _errorKey.value = key }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) fail(result.error.messageKey)
        }
    }

    // ==================== Aide à la saisie (noyau pur R1, inchangé) ====================

    suspend fun checkCandidates(animalId: String, date: LocalDate): List<Mating> =
        ReproductionAnalytics.candidateMatingsForCheck(
            eweId = animalId,
            checkDate = date,
            matings = repository.observeMatingsForEwe(animalId).first(),
            kindlings = repository.observeKindlingsForMother(animalId).first(),
        )

    suspend fun suggestCheckMating(animalId: String, date: LocalDate): String? =
        ReproductionAnalytics.suggestMatingForCheck(checkCandidates(animalId, date))

    internal suspend fun checkWarnings(
        animalId: String,
        date: LocalDate,
        matingId: String?,
    ): List<ReproductionAnalytics.CheckWarningKind> {
        val mating = matingId?.let { id ->
            repository.observeMatingsForEwe(animalId).first().firstOrNull { it.id == id }
        }
        return ReproductionAnalytics.checkWarnings(date, mating)
    }

    internal suspend fun matingWarnings(
        eweId: String?,
        ramId: String?,
        date: LocalDate,
        excludeMatingId: String? = null,
    ): List<ReproductionAnalytics.MatingWarning> {
        if (eweId == null) return emptyList()
        val pedigree = flockRepository.observePedigreeLinks().first()
            .associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) }
        return ReproductionAnalytics.matingWarnings(
            ewe = flockRepository.getAnimal(eweId),
            ram = ramId?.let { flockRepository.getAnimal(it) },
            matingDate = date,
            existingMatings = repository.observeMatingsForEwe(eweId).first(),
            checks = repository.observePregnancyChecks(eweId).first(),
            kindlings = repository.observeKindlingsForMother(eweId).first(),
            pedigree = pedigree,
            excludeMatingId = excludeMatingId,
        )
    }

    // ==================== Saillies (inchangé) ====================

    /** Signature historique CONSERVÉE. */
    fun saveMating(
        eweId: String,
        ramId: String?,
        method: MatingMethod,
        date: LocalDate,
        campaignId: String?,
    ) = saveMatingEntry(
        MatingEntry(eweId = eweId, ramId = ramId, campaignId = campaignId, method = method, matingDate = date),
    )

    fun saveMatingEntry(entry: MatingEntry) {
        val today = today()
        if (entry.eweId.isBlank()) { fail("error_animal_not_found"); return }
        if (entry.matingDate.isAfter(today)) { fail("error_date_future"); return }
        val expected = entry.expectedKindlingDate
        if (expected != null && expected.isBefore(entry.matingDate)) { fail("error_date_range"); return }
        launchResult {
            val now = clock.now()
            val existing = entry.id?.let { id ->
                repository.observeMatings().first().firstOrNull { it.id == id }
            }
            repository.saveMating(
                Mating(
                    id = entry.id ?: newUuid(),
                    campaignId = entry.campaignId,
                    eweId = entry.eweId,
                    ramId = entry.ramId,
                    method = entry.method,
                    matingDate = entry.matingDate,
                    expectedKindlingDate = expected ?: existing?.expectedKindlingDate,
                    notes = if (entry.notes == null) existing?.notes else entry.notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    deletedAt = null,
                ),
            )
        }
    }

    fun deleteMating(id: String) = launchResult { repository.deleteMating(id) }

    // ==================== Diagnostics (inchangé) ====================

    /** Signature historique CONSERVÉE (suggestion pure, plus de rattachement aveugle). */
    fun addCheck(animalId: String, result: PregnancyResult, method: String?, date: LocalDate) {
        viewModelScope.launch {
            addCheckEntry(
                CheckEntry(
                    animalId = animalId, checkDate = date, result = result,
                    matingId = suggestCheckMating(animalId, date), method = method,
                ),
            )
        }
    }

    fun addCheckEntry(entry: CheckEntry) {
        val today = today()
        if (entry.animalId.isBlank()) { fail("error_animal_not_found"); return }
        if (entry.checkDate.isAfter(today)) { fail("error_date_future"); return }
        val expected = entry.expectedKindlingDate
        if (expected != null && expected.isBefore(entry.checkDate)) { fail("error_date_range"); return }
        viewModelScope.launch {
            val matingId = entry.matingId
            if (matingId != null) {
                val mating = repository.observeMatingsForEwe(entry.animalId).first()
                    .firstOrNull { it.id == matingId }
                if (mating == null) { fail("error_not_found"); return@launch }
                if (entry.checkDate.isBefore(mating.matingDate)) { fail("error_date_range"); return@launch }
            }
            val now = clock.now()
            val result = repository.addPregnancyCheck(
                PregnancyCheck(
                    id = newUuid(),
                    animalId = entry.animalId,
                    matingId = matingId,
                    checkDate = entry.checkDate,
                    result = entry.result,
                    method = entry.method?.trim()?.ifBlank { null },
                    expectedKindlingDate = expected,
                    notes = entry.notes?.trim()?.ifBlank { null },
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                ),
            )
            if (result is AppResult.Failure) fail(result.error.messageKey)
        }
    }

    // ==================== Chaleurs (inchangé) ====================

    fun addHeat(eweId: String, date: LocalDate, notes: String?) = launchResult {
        val now = clock.now()
        repository.addHeat(HeatObservation(newUuid(), eweId, date, notes?.ifBlank { null }, now, now, null))
    }

    fun deleteHeat(id: String) = launchResult { repository.deleteHeat(id) }

    // ==================== Campagnes (inchangé) ====================

    fun saveCampaign(
        id: String?,
        name: String,
        start: LocalDate,
        end: LocalDate?,
        method: MatingMethod,
        lotId: String?,
    ) {
        if (name.isBlank()) { fail("error_campaign_name_required"); return }
        if (end != null && end.isBefore(start)) { fail("error_date_range"); return }
        launchResult {
            val now = clock.now()
            val existing = id?.let { campaignId ->
                repository.observeCampaigns().first().firstOrNull { it.id == campaignId }
            }
            repository.saveCampaign(
                MatingCampaign(
                    id = id ?: newUuid(),
                    name = name.trim(),
                    startDate = start,
                    endDate = end,
                    method = method,
                    lotId = lotId,
                    notes = existing?.notes,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    deletedAt = null,
                ),
            )
        }
    }

    internal companion object {
        /** Sources stables des rappels R4 (chaînes libres, aucun FK — pattern SOURCE_DRY_OFF). */
        const val SOURCE_REPRO_CHECK = "repro_check"
        const val SOURCE_REPRO_RETURN = "repro_return"
        const val SOURCE_REPRO_KINDLING = "repro_kindling"
        val REPRO_REMINDER_SOURCES = setOf(SOURCE_REPRO_CHECK, SOURCE_REPRO_RETURN, SOURCE_REPRO_KINDLING)
        const val DEFAULT_GESTATION_DAYS = 150
    }
}