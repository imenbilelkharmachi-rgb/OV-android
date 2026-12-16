package com.ovigest.feature.production

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Alert
import com.ovigest.core.domain.model.AlertDomain
import com.ovigest.core.domain.model.AlertSeverity
import com.ovigest.core.domain.model.AlertStatus
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.WoolQuality
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.EventRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.MilkSummary
import com.ovigest.core.zootech.MonthlyPoint
import com.ovigest.core.zootech.ProductionMetrics
import com.ovigest.core.zootech.WoolSummary
import com.ovigest.core.zootech.valueOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/** Période d'analyse (pattern EconomicsViewModel). Plus de KPI « tout l'historique » implicite. */
data class ProductionPeriod(val from: LocalDate, val to: LocalDate, val preset: Preset) {
    enum class Preset { MONTH, DAYS30, YEAR, CUSTOM }
}

data class ProductionUiState(
    val loading: Boolean = true,
    /** Défaut aligné sur AppPreferences : plus de flash d'onglets au premier frame. */
    val milkEnabled: Boolean = false,
    val currencyCode: String = "TND",
    val period: ProductionPeriod? = null,
    val codes: Map<String, String> = emptyMap(),
    val animals: List<Pair<String, String>> = emptyList(),
    val eweOptions: List<Pair<String, String>> = emptyList(),
    val lactatingEwes: List<Animal> = emptyList(),
    val partners: List<Partner> = emptyList(),
    // ---- Laine ----
    val shearings: List<ShearingRecord> = emptyList(),
    val wool: WoolSummary? = null,
    val woolByQuality: List<WoolQualityStats> = emptyList(),
    val stapleAvgCm: Double? = null,
    val woolSeries: List<MonthlyPoint> = emptyList(),
    val unsoldShearings: List<ShearingRecord> = emptyList(),
    val unsoldKg: Double = 0.0,
    val shearingDue: List<ShearingDue> = emptyList(),
    val activeShearingAlerts: List<Alert> = emptyList(),
    // ---- Lait ----
    val milk: List<MilkRecord> = emptyList(),
    val milkSummary: MilkSummary? = null,
    val milkKpis: MilkPeriodKpis? = null,
    val milkSeries: List<MonthlyPoint> = emptyList(),
    val selectedEweId: String? = null,
    val lactation: LactationDetail? = null,
    val lactationHistory: List<LactationSummary> = emptyList(),
    val sessionDate: LocalDate? = null,
    val session: MilkSession = MilkSession.MORNING,
    val sessionExisting: Map<String, Double> = emptyMap(),
    val sessionVersion: Int = 0,
    val dryOff: List<DryOffCandidate> = emptyList(),
    val activeDryOffAlerts: List<Alert> = emptyList(),
    // ---- LOT PILOTAGE LAITIER ----
    val milkWatch: List<MilkDropSignal> = emptyList(),
    val activeMilkDropAlerts: List<Alert> = emptyList(),
    val performance: List<EweMilkPerformance> = emptyList(),
    val lowProducerIds: Set<String> = emptySet(),
    val milkBalance: MilkBalance? = null,
    val sessionReference: Map<String, SessionReference> = emptyMap(),
    // ---- Livraisons ----
    val deliveries: List<MilkDelivery> = emptyList(),
    val deliveryKpis: DeliveryKpis? = null,
    // ---- Retour utilisateur ----
    val busy: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
)

/**
 * LOT FINAL — ViewModel Production.
 *
 * 1. `lactationDay` dérivé des agnelages réels à CHAQUE saisie (individuelle et session).
 * 2. KPI bornés par période ; tendance 12 mois via requête bornée dédiée ; session bornée au jour.
 * 3. TB/TP pondérés par litres, couverture affichée.
 * 4. Feuille de traite par session (matin/soir/unique) : une écriture transactionnelle par brebis.
 * 5. Vente de laine LIÉE par tonte (double vente refusée par le repository).
 * 6. Registre de livraisons : prix modulé TB/TP calculé par le moteur pur, montant recalculé.
 * 7. Tarissement dérivé des diagnostics positifs ; passage à DRY via FlockRepository.
 * 8. Rappels tonte / tarissement via EventRepository, dédupliqués et résolus à l'acte réel.
 *
 * LOT PILOTAGE LAITIER — extensions ADDITIVES (aucune API existante modifiée) :
 * 9. Vigilance traite : détection pure des chutes de lait (MilkWatchLogic) sur fenêtre bornée
 *    de 21 jours ; rappel santé HEALTH dédupliqué, résolu manuellement (« Contrôlée ») ou
 *    automatiquement dès qu'une nouvelle traite confirme le retour à la normale.
 * 10. Classement des brebis + repérage « faible production » + bilan lait de la période.
 * 11. Référence de saisie RÉELLE par brebis (dernière séance de même session, fenêtre 7 j).
 *
 * Toutes les écritures délèguent aux repositories (transaction + changelog + tombstones).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProductionViewModel @Inject constructor(
    private val repository: ProductionRepository,
    private val reproductionRepository: ReproductionRepository,
    private val economicsRepository: EconomicsRepository,
    private val eventRepository: EventRepository,
    private val flockRepository: FlockRepository,
    settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val initToday = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

    private val period = MutableStateFlow(
        ProductionPeriod(initToday.withDayOfMonth(1), initToday, ProductionPeriod.Preset.MONTH),
    )
    private val selectedEwe = MutableStateFlow<String?>(null)
    private val sessionDate = MutableStateFlow(initToday)
    private val sessionChoice = MutableStateFlow(MilkSession.MORNING)

    private data class LocalState(
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val messageArgs: List<Any> = emptyList(),
        val sessionVersion: Int = 0,
    )
    private val local = MutableStateFlow(LocalState())

    private val shearingsPeriod = period.flatMapLatest { repository.observeShearingsBetween(it.from, it.to) }
    private val milkPeriod = period.flatMapLatest { repository.observeMilkBetween(it.from, it.to) }
    private val deliveriesPeriod = period.flatMapLatest { repository.observeDeliveriesBetween(it.from, it.to) }
    private val sessionRecords = combine(sessionDate, sessionChoice) { d, s -> d to s }
        .flatMapLatest { (date, _) -> repository.observeMilkBetween(date, date) }
    private val eweMilk = selectedEwe.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMilk(id)
    }
    private val trendFrom = initToday.minusMonths(11).withDayOfMonth(1)
    private val milkTrend = repository.observeMilkBetween(trendFrom, initToday)
    private val woolTrend = repository.observeShearingsBetween(trendFrom, initToday)

    /**
     * LOT PILOTAGE LAITIER — fenêtre bornée de la vigilance (21 jours) : couvre le dernier
     * jour (fraîcheur ≤ 3 j) + les 14 jours de référence + marge. Jamais d'historique complet.
     */
    private val milkWatchWindow = repository.observeMilkBetween(initToday.minusDays(20), initToday)

    /** LOT PILOTAGE LAITIER — références de saisie : 7 jours avant le jour de session choisi. */
    private val sessionReferenceRecords = sessionDate.flatMapLatest { date ->
        repository.observeMilkBetween(date.minusDays(7), date.minusDays(1))
    }

    /** Caches lecture seule : dérivation du jour de lactation et déduplication des rappels. */
    private val kindlingsCache = reproductionRepository.observeKindlings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val alertsCache = eventRepository.observeActiveAlerts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private data class CoreData(
        val shearings: List<ShearingRecord>,
        val milk: List<MilkRecord>,
        val deliveries: List<MilkDelivery>,
        val allShearings: List<ShearingRecord>,
        val sessionRecords: List<MilkRecord>,
    )
    private data class ReproData(val kindlings: List<Kindling>, val upcoming: List<PregnancyCheck>)
    private data class RefData(
        val animals: List<Animal>,
        val codes: Map<String, String>,
        val partners: List<Partner>,
        val alerts: List<Alert>,
        val currency: String,
        val milkEnabled: Boolean,
    )
    private data class ViewData(
        val period: ProductionPeriod,
        val selectedEweId: String?,
        val sessionDate: LocalDate,
        val session: MilkSession,
        val eweMilk: List<MilkRecord>,
    )
    private data class AuxData(
        val milkTrend: List<MilkRecord>,
        val woolTrend: List<ShearingRecord>,
        val watchRecords: List<MilkRecord>,
        val sessionRefRecords: List<MilkRecord>,
        val local: LocalState,
    )

    val state: StateFlow<ProductionUiState> = combine(
        combine(shearingsPeriod, milkPeriod, deliveriesPeriod, repository.observeAllShearings(), sessionRecords) { s, m, d, all, sr ->
            CoreData(s, m, d, all, sr)
        },
        combine(
            reproductionRepository.observeKindlings(),
            reproductionRepository.observeUpcomingKindlings(initToday, initToday.plusDays(240)),
        ) { kindlings, upcoming -> ReproData(kindlings, upcoming) },
        combine(
            flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
            flockRepository.observePedigreeLinks(),
            economicsRepository.observePartners(),
            eventRepository.observeActiveAlerts(),
            settingsRepository.observePreferences(),
        ) { animals, links, partners, alerts, prefs ->
            RefData(animals, links.associate { it.id to it.code }, partners, alerts, prefs.currencyCode, prefs.milkRecordingEnabled)
        },
        combine(period, selectedEwe, sessionDate, sessionChoice, eweMilk) { p, ewe, date, session, milk ->
            ViewData(p, ewe, date, session, milk)
        },
        combine(milkTrend, woolTrend, milkWatchWindow, sessionReferenceRecords, local) { m, w, watch, ref, loc ->
            AuxData(m, w, watch, ref, loc)
        },
    ) { core, repro, refs, view, aux ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val months = DashboardDomainMetrics.lastMonths(12, today)
        val kindlingsByEwe = repro.kindlings.filter { it.deletedAt == null }.groupBy { it.motherId }
        val aliveIds = refs.animals.map { it.id }.toSet()
        val eweKindlings = view.selectedEweId?.let { kindlingsByEwe[it] }.orEmpty()
        val stapleValues = core.shearings.mapNotNull { it.stapleLengthCm }.filter { it > 0.0 }
        val unsold = ProductionAnalytics.unsoldShearings(core.shearings)
        val performance = ProductionAnalytics.ewePerformance(core.milk)
        ProductionUiState(
            loading = false,
            milkEnabled = refs.milkEnabled,
            currencyCode = refs.currency,
            period = view.period,
            codes = refs.codes,
            animals = refs.animals.map { it.id to it.internalCode },
            eweOptions = refs.animals.filter { it.sex == Sex.FEMALE }
                .sortedBy { it.internalCode }.map { it.id to it.internalCode },
            lactatingEwes = MilkingSessionLogic.eligibleEwes(refs.animals),
            partners = refs.partners,
            shearings = core.shearings,
            wool = ProductionMetrics.summarizeWool(core.shearings),
            woolByQuality = ProductionAnalytics.woolByQuality(core.shearings),
            stapleAvgCm = stapleValues.takeIf { it.isNotEmpty() }?.average(),
            woolSeries = DashboardDomainMetrics.monthlySeries(aux.woolTrend, months, { it.shearingDate }, { it.fleeceWeightKg }),
            unsoldShearings = unsold,
            unsoldKg = unsold.sumOf { it.fleeceWeightKg },
            shearingDue = ProductionAnalytics.shearingDue(core.allShearings, aliveIds, today),
            activeShearingAlerts = refs.alerts.filter { it.sourceType == EntityTypes.SHEARING_RECORD && it.deletedAt == null },
            milk = core.milk,
            milkSummary = ProductionMetrics.summarizeMilk(core.milk),
            milkKpis = ProductionAnalytics.milkPeriodKpis(core.milk),
            milkSeries = DashboardDomainMetrics.monthlySeries(aux.milkTrend, months, { it.recordDate }, { it.quantityLiters }),
            selectedEweId = view.selectedEweId,
            lactation = view.selectedEweId?.let { ProductionAnalytics.currentLactation(eweKindlings, view.eweMilk, today) },
            lactationHistory = view.selectedEweId?.let { ProductionAnalytics.lactationHistory(eweKindlings, view.eweMilk) }.orEmpty(),
            sessionDate = view.sessionDate,
            session = view.session,
            sessionExisting = MilkingSessionLogic.recordedByEwe(core.sessionRecords, view.sessionDate, view.session),
            sessionVersion = aux.local.sessionVersion,
            dryOff = DryOffLogic.candidates(refs.animals, repro.upcoming, today),
            activeDryOffAlerts = refs.alerts.filter { it.sourceType == SOURCE_DRY_OFF && it.deletedAt == null },
            milkWatch = MilkWatchLogic.detect(refs.animals, aux.watchRecords, today),
            activeMilkDropAlerts = refs.alerts.filter { it.sourceType == SOURCE_MILK_DROP && it.deletedAt == null },
            performance = performance,
            lowProducerIds = ProductionAnalytics.lowProducerIds(performance),
            milkBalance = ProductionAnalytics.milkBalance(core.milk, core.deliveries),
            sessionReference = MilkingSessionLogic.previousByEwe(aux.sessionRefRecords, view.session, view.sessionDate),
            deliveries = core.deliveries,
            deliveryKpis = ProductionAnalytics.deliveryKpis(core.deliveries),
            busy = aux.local.busy,
            errorKey = aux.local.errorKey,
            messageKey = aux.local.messageKey,
            messageArgs = aux.local.messageArgs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductionUiState())

    // ==================== Période, sélection, session ====================

    fun setPreset(preset: ProductionPeriod.Preset) {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val (from, to) = when (preset) {
            ProductionPeriod.Preset.MONTH -> today.withDayOfMonth(1) to today
            ProductionPeriod.Preset.DAYS30 -> today.minusDays(29) to today
            ProductionPeriod.Preset.YEAR -> today.withDayOfYear(1) to today
            ProductionPeriod.Preset.CUSTOM -> return
        }
        period.value = ProductionPeriod(from, to, preset)
    }

    fun setCustomPeriod(from: LocalDate, to: LocalDate) {
        if (to.isBefore(from)) { fail("error_date_range"); return }
        period.value = ProductionPeriod(from, to, ProductionPeriod.Preset.CUSTOM)
    }

    fun selectEwe(id: String?) { selectedEwe.value = id }
    fun setSessionDate(date: LocalDate) { sessionDate.value = date }
    fun setSession(session: MilkSession) { sessionChoice.value = session }
    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }

    private fun fail(key: String) { local.update { it.copy(errorKey = key, busy = false) } }

    private fun launchResult(block: suspend () -> AppResult<*>) {
        viewModelScope.launch {
            val result = block()
            if (result is AppResult.Failure) fail(result.error.messageKey)
        }
    }

    private fun lactationDayFor(animalId: String, date: LocalDate): Int? =
        ProductionAnalytics.lactationDay(kindlingsCache.value.filter { it.motherId == animalId }, date)

    private suspend fun resolveAlerts(animalId: String, sourceType: String) {
        alertsCache.value
            .filter { it.animalId == animalId && it.sourceType == sourceType && it.deletedAt == null }
            .forEach { eventRepository.setAlertStatus(it.id, AlertStatus.RESOLVED) }
    }

    /**
     * LOT PILOTAGE LAITIER — résolution AUTOMATIQUE à l'acte réel : après une saisie
     * (individuelle ou session), si la chute n'est plus détectée sur l'historique réel
     * de la brebis, son rappel santé est résolu. Lecture bornée par brebis concernée.
     */
    private suspend fun resolveRecoveredMilkDrops(eweIds: Set<String>) {
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val concerned = alertsCache.value
            .filter { it.sourceType == SOURCE_MILK_DROP && it.deletedAt == null }
            .mapNotNull { it.animalId }
            .filter { it in eweIds }
            .distinct()
        concerned.forEach { animalId ->
            val records = repository.observeMilk(animalId).first()
            if (MilkWatchLogic.detectForEwe(animalId, records, today) == null) {
                resolveAlerts(animalId, SOURCE_MILK_DROP)
            }
        }
    }

    // ==================== Laine ====================

    fun addShearing(animalId: String, date: LocalDate, weightText: String, quality: WoolQuality, stapleText: String) {
        val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
        if (weight == null || weight <= 0.0) { fail("error_weight_positive"); return }
        val staple = stapleText.trim().replace(',', '.').toDoubleOrNull()
        if (stapleText.isNotBlank() && (staple == null || staple <= 0.0)) { fail("error_weight_positive"); return }
        launchResult {
            val now = clock.now()
            // Une tonte créée n'est JAMAIS pré-vendue : saleTransactionId = null.
            val result = repository.addShearing(
                ShearingRecord(newUuid(), animalId, date, weight, quality, staple, null, now, now, null, null),
            )
            if (result is AppResult.Success) resolveAlerts(animalId, EntityTypes.SHEARING_RECORD)
            result
        }
    }

    fun deleteShearing(id: String) = launchResult { repository.deleteShearing(id) }

    fun createShearingReminder(due: ShearingDue) {
        if (alertsCache.value.any { it.animalId == due.animalId && it.sourceType == EntityTypes.SHEARING_RECORD }) return
        launchResult {
            val now = clock.now()
            val result = eventRepository.recordAlert(
                Alert(
                    id = newUuid(), domain = AlertDomain.GENERAL, severity = AlertSeverity.INFO,
                    status = AlertStatus.ACTIVE, title = "alert_shearing_due", message = null,
                    animalId = due.animalId, sourceType = EntityTypes.SHEARING_RECORD,
                    sourceId = due.lastShearingId, dueDate = due.dueDate, resolvedAt = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
            if (result is AppResult.Success) {
                local.update { it.copy(messageKey = "production_reminder_created", messageArgs = emptyList()) }
            }
            result
        }
    }

    /**
     * Vente de lot : kg des tontes NON VENDUES de la période × prix saisi.
     * Le repository lie chaque tonte à la recette et refuse toute double vente.
     */
    fun sellWool(priceText: String, partnerId: String?, date: LocalDate, label: String) {
        if (local.value.busy) return
        val targets = state.value.unsoldShearings
        if (targets.isEmpty()) { fail("production_error_no_unsold"); return }
        val price = priceText.trim().replace(',', '.').toDoubleOrNull()
        if (price == null || price <= 0.0) { fail("production_error_price_positive"); return }
        val kg = targets.sumOf { it.fleeceWeightKg }
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null) }
            val now = clock.now()
            val result = repository.recordWoolSale(
                targets.map { it.id },
                FinancialTransaction(
                    id = newUuid(), type = TransactionType.INCOME, category = TransactionCategory.WOOL_SALE,
                    transactionDate = date, amount = kg * price, currency = state.value.currencyCode,
                    label = label, partnerId = partnerId, animalId = null, lotId = null,
                    paymentMethod = null, notes = "${num(kg)} kg × ${num(price)}/kg",
                    createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
            when (result) {
                is AppResult.Success -> local.update {
                    it.copy(busy = false, messageKey = "production_sale_created", messageArgs = emptyList())
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }

    // ==================== Lait ====================

    fun addMilk(
        animalId: String, date: LocalDate, litersText: String,
        fatText: String, proteinText: String, session: MilkSession,
    ) {
        val liters = MilkingSessionLogic.parseLiters(litersText)
        if (liters == null) { fail("error_quantity_positive"); return }
        val fat = MilkingSessionLogic.parsePct(fatText)
        val protein = MilkingSessionLogic.parsePct(proteinText)
        if ((fatText.isNotBlank() && fat == null) || (proteinText.isNotBlank() && protein == null)) {
            fail("error_feed_values_invalid"); return
        }
        launchResult {
            val now = clock.now()
            val result = repository.addMilk(
                MilkRecord(
                    newUuid(), animalId, date, liters, fat, protein,
                    lactationDayFor(animalId, date), null, now, now, null, session,
                ),
            )
            if (result is AppResult.Success) resolveRecoveredMilkDrops(setOf(animalId))
            result
        }
    }

    fun deleteMilk(id: String) = launchResult { repository.deleteMilk(id) }

    /**
     * Feuille de traite : une écriture transactionnelle PAR brebis (changelog + tombstone
     * individuels). Échec partiel : les lignes enregistrées restent valides, l'opération est
     * relançable (les volumes « déjà saisi » reflètent l'état réel). Pattern weanLitter.
     */
    fun saveSession(inputs: Map<String, String>, fatText: String, proteinText: String) {
        if (local.value.busy) return
        val fat = MilkingSessionLogic.parsePct(fatText)
        val protein = MilkingSessionLogic.parsePct(proteinText)
        if ((fatText.isNotBlank() && fat == null) || (proteinText.isNotBlank() && protein == null)) {
            fail("error_feed_values_invalid"); return
        }
        val draft = MilkingSessionLogic.buildDraft(inputs)
        if (draft.invalidEweIds.isNotEmpty()) { fail("production_error_session_invalid"); return }
        if (draft.litersByEwe.isEmpty()) { fail("production_error_session_empty"); return }
        val date = sessionDate.value
        val session = sessionChoice.value
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, messageKey = null) }
            var saved = 0
            try {
                draft.litersByEwe.forEach { (eweId, liters) ->
                    val now = clock.now()
                    val result = repository.addMilk(
                        MilkRecord(
                            newUuid(), eweId, date, liters, fat, protein,
                            lactationDayFor(eweId, date), null, now, now, null, session,
                        ),
                    )
                    if (result is AppResult.Failure) {
                        local.update {
                            it.copy(
                                errorKey = result.error.messageKey,
                                messageKey = "production_session_saved",
                                messageArgs = listOf(saved),
                            )
                        }
                        return@launch
                    }
                    saved++
                }
                resolveRecoveredMilkDrops(draft.litersByEwe.keys)
                local.update {
                    it.copy(
                        messageKey = "production_session_saved",
                        messageArgs = listOf(saved),
                        sessionVersion = it.sessionVersion + 1,
                    )
                }
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }

    // ==================== LOT PILOTAGE LAITIER — vigilance traite ====================

    /**
     * Rappel santé lié à une chute de lait détectée : domaine HEALTH (alimente le compteur
     * d'alertes du Dashboard et l'export des rapports), dédupliqué par brebis. La sévérité
     * vient du moteur pur (WARNING ≥ 20 %, CRITICAL ≥ 40 %). Aucun diagnostic automatique.
     */
    fun createMilkDropAlert(signal: MilkDropSignal) {
        if (alertsCache.value.any { it.animalId == signal.animalId && it.sourceType == SOURCE_MILK_DROP && it.deletedAt == null }) return
        launchResult {
            val now = clock.now()
            val result = eventRepository.recordAlert(
                Alert(
                    id = newUuid(), domain = AlertDomain.HEALTH, severity = signal.severity,
                    status = AlertStatus.ACTIVE, title = "alert_milk_drop", message = null,
                    animalId = signal.animalId, sourceType = SOURCE_MILK_DROP,
                    sourceId = signal.animalId, dueDate = signal.lastDate, resolvedAt = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
            if (result is AppResult.Success) {
                local.update { it.copy(messageKey = "production_reminder_created", messageArgs = emptyList()) }
            }
            result
        }
    }

    /** Contrôle manuel (« Contrôlée ») : le rappel santé de la brebis est résolu et tracé. */
    fun resolveMilkDropAlert(animalId: String) {
        viewModelScope.launch {
            resolveAlerts(animalId, SOURCE_MILK_DROP)
            local.update { it.copy(messageKey = "production_watch_resolved", messageArgs = emptyList()) }
        }
    }

    // ==================== Tarissement ====================

    fun createDryOffReminder(candidate: DryOffCandidate) {
        if (alertsCache.value.any { it.animalId == candidate.animalId && it.sourceType == SOURCE_DRY_OFF }) return
        launchResult {
            val now = clock.now()
            val result = eventRepository.recordAlert(
                Alert(
                    id = newUuid(), domain = AlertDomain.GENERAL, severity = AlertSeverity.WARNING,
                    status = AlertStatus.ACTIVE, title = "alert_dry_off", message = null,
                    animalId = candidate.animalId, sourceType = SOURCE_DRY_OFF,
                    sourceId = candidate.animalId, dueDate = candidate.dryOffDate, resolvedAt = null,
                    createdAt = now, updatedAt = now, deletedAt = null,
                ),
            )
            if (result is AppResult.Success) {
                local.update { it.copy(messageKey = "production_reminder_created", messageArgs = emptyList()) }
            }
            result
        }
    }

    /** Tarissement effectif : statut DRY tracé (upsert animal), rappel résolu. */
    fun markDry(animalId: String) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null) }
            val animal = flockRepository.getAnimal(animalId)
            if (animal == null || animal.deletedAt != null) {
                local.update { it.copy(busy = false, errorKey = "error_animal_not_found") }
                return@launch
            }
            when (
                val result = flockRepository.saveAnimal(
                    animal.copy(physiologicalStatus = PhysiologicalStatus.DRY, updatedAt = clock.now()),
                )
            ) {
                is AppResult.Success -> {
                    resolveAlerts(animalId, SOURCE_DRY_OFF)
                    local.update { it.copy(busy = false, messageKey = "production_dry_marked", messageArgs = emptyList()) }
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }

    // ==================== Livraisons ====================

    /**
     * Livraison de lait : prix final CALCULÉ par le moteur pur (TB/TP), montant RECALCULÉ
     * par le repository. [label] est transmis via notes : le repository l'utilise comme
     * libellé de la recette MILK_SALE éventuelle (traçabilité lisible en comptabilité).
     */
    fun recordDelivery(
        date: LocalDate,
        litersText: String,
        fatText: String,
        proteinText: String,
        basePriceText: String,
        fatBonusText: String,
        proteinBonusText: String,
        partnerId: String?,
        recordIncome: Boolean,
        label: String,
    ) {
        if (local.value.busy) return
        val liters = MilkingSessionLogic.parseLiters(litersText)
        val basePrice = MilkingSessionLogic.parseLiters(basePriceText)
        if (liters == null || basePrice == null) { fail("production_error_delivery_values"); return }
        val fat = MilkingSessionLogic.parsePct(fatText)
        val protein = MilkingSessionLogic.parsePct(proteinText)
        if ((fatText.isNotBlank() && fat == null) || (proteinText.isNotBlank() && protein == null)) {
            fail("production_error_delivery_values"); return
        }
        val fatBonus = MilkingSessionLogic.parseBonus(fatBonusText)
        val proteinBonus = MilkingSessionLogic.parseBonus(proteinBonusText)
        if ((fatBonusText.isNotBlank() && fatBonus == null) || (proteinBonusText.isNotBlank() && proteinBonus == null)) {
            fail("production_error_bonus_invalid"); return
        }
        val price = ProductionMetrics.modulatedMilkPricePerLiter(
            basePrice, fat, protein, fatBonus, proteinBonus,
        ).valueOrNull()
        if (price == null) { fail("production_error_delivery_values"); return }
        val amount = ProductionMetrics.milkDeliveryAmount(liters, price).valueOrNull()
        if (amount == null) { fail("production_error_delivery_values"); return }
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null) }
            val now = clock.now()
            val result = repository.recordMilkDelivery(
                MilkDelivery(
                    id = newUuid(), deliveryDate = date, partnerId = partnerId, liters = liters,
                    fatPct = fat, proteinPct = protein, basePricePerLiter = basePrice,
                    fatBonusPerPoint = fatBonus, proteinBonusPerPoint = proteinBonus,
                    pricePerLiter = price, amount = amount, currency = state.value.currencyCode,
                    transactionId = null, notes = label, createdAt = now, updatedAt = now, deletedAt = null,
                ),
                recordIncome,
            )
            when (result) {
                is AppResult.Success -> local.update {
                    it.copy(busy = false, messageKey = "production_delivery_created", messageArgs = emptyList())
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }

    /** Suppression logique ; la recette liée est conservée puis déliée (historique financier). */
    fun deleteDelivery(id: String) = launchResult {
        val result = repository.deleteMilkDelivery(id)
        if (result is AppResult.Success) {
            local.update { it.copy(messageKey = "production_delivery_deleted", messageArgs = emptyList()) }
        }
        result
    }

    /** Aperçu du prix modulé pour le dialogue de livraison (aucune écriture). */
    fun previewPrice(
        basePriceText: String, fatText: String, proteinText: String,
        fatBonusText: String, proteinBonusText: String,
    ): Double? {
        val base = MilkingSessionLogic.parseLiters(basePriceText) ?: return null
        val fat = MilkingSessionLogic.parsePct(fatText)
        val protein = MilkingSessionLogic.parsePct(proteinText)
        val fatBonus = MilkingSessionLogic.parseBonus(fatBonusText)
        val proteinBonus = MilkingSessionLogic.parseBonus(proteinBonusText)
        return ProductionMetrics.modulatedMilkPricePerLiter(base, fat, protein, fatBonus, proteinBonus).valueOrNull()
    }

    private fun num(value: Double): String = Formatters.number(value, Locale.getDefault(), 2)

    /** Points de tendance localisés (axe court / légende complète), pattern Dashboard. */
    fun trendPoints(series: List<MonthlyPoint>): List<ProductionTrendPoint> {
        val locale = Locale.getDefault()
        return series.map { point ->
            ProductionTrendPoint(
                label = point.month.month.getDisplayName(TextStyle.NARROW, locale),
                fullLabel = point.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + point.month.year,
                value = point.value,
            )
        }
    }

    private companion object {
        /** Source stable des rappels de tarissement (chaîne libre, aucun FK). */
        const val SOURCE_DRY_OFF = "dry_off"

        /** LOT PILOTAGE LAITIER — source stable des rappels de chute de lait (chaîne libre, aucun FK). */
        const val SOURCE_MILK_DROP = "milk_drop"
    }
}