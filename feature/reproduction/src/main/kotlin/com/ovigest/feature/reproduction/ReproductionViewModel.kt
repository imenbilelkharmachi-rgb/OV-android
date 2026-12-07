package com.ovigest.feature.reproduction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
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
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.PedigreeAnimal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
 * État du module. Champs LOT 1 / R2 CONSERVÉS à l'identique ; champs R3 additifs.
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
 * LOT R3 — ViewModel Reproduction.
 *
 * Suivi borné (option a) : les diagnostics sont lus PAR BREBIS pour les seules brebis à
 * activité récente (≤ 40, les plus actives d'abord). Ce périmètre alimente statuts,
 * retours en chaleurs, non-retour et avancement de campagne ; la couverture est exposée.
 * Fertilité / prolificité / intervalle restent calculés sur TOUTES les données (exactes).
 *
 * Toutes les écritures restent dans ReproductionRepository (transaction + changelog + tombstones).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReproductionViewModel @Inject constructor(
    private val repository: ReproductionRepository,
    private val flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val initToday = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val _errorKey = MutableStateFlow<String?>(null)
    private val filter = MutableStateFlow(ReproductionFilter())
    private val checkEwe = MutableStateFlow<String?>(null)

    private fun today(): LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

    private val matingsCache = repository.observeMatings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val heatsCache = repository.observeHeats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val checkHistory = checkEwe.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePregnancyChecks(id)
    }

    /** Périmètre de suivi : recalculé à chaque changement de données ou de filtre. */
    private val tracked = combine(matingsCache, heatsCache, filter) { matings, heats, current ->
        ReproductionOverview.trackedEwes(matings, heats, current, today())
    }.distinctUntilChanged()

    /** Un flux ciblé PAR brebis suivie (borné) : jamais de collecte sur tout le cheptel. */
    private val trackedChecks = tracked.map { it.ids }.distinctUntilChanged().flatMapLatest { ids ->
        if (ids.isEmpty()) flowOf(emptyList())
        else combine(ids.map { repository.observePregnancyChecks(it) }) { arrays -> arrays.flatMap { it } }
    }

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
            repository.observeUpcomingKindlings(
                initToday,
                initToday.plusDays(ReproductionAnalytics.FORECAST_HORIZON_DAYS),
            ),
            repository.observeKindlings(),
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
        _errorKey,
    ) { data, refs, selection, trackedData, error ->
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
            errorKey = error,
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

    // ==================== Filtres & sélection ====================

    fun setPeriod(period: ReproductionPeriod) = filter.update { it.copy(period = period) }
    fun setEweFilter(id: String?) = filter.update { it.copy(eweId = id) }
    fun setRamFilter(id: String?) = filter.update { it.copy(ramId = id) }
    fun setCampaignFilter(id: String?) = filter.update { it.copy(campaignId = id) }
    fun clearFilters() { filter.value = ReproductionFilter() }
    fun selectCheckEwe(id: String?) { checkEwe.value = id }
    fun clearError() { _errorKey.value = null }

    private fun fail(key: String) { _errorKey.value = key }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) fail(result.error.messageKey)
        }
    }

    // ==================== Aide à la saisie (noyau pur R1) ====================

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

    // ==================== Saillies ====================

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

    // ==================== Diagnostics ====================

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

    // ==================== Chaleurs ====================

    fun addHeat(eweId: String, date: LocalDate, notes: String?) = launchResult {
        val now = clock.now()
        repository.addHeat(HeatObservation(newUuid(), eweId, date, notes?.ifBlank { null }, now, now, null))
    }

    fun deleteHeat(id: String) = launchResult { repository.deleteHeat(id) }

    // ==================== Campagnes ====================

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
}