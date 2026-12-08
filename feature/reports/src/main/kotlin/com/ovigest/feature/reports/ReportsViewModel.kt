package com.ovigest.feature.reports

import android.content.Context
import android.content.Intent
import android.text.TextUtils
import android.view.View
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.designsystem.R as DS
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.EventRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.storage.PrivateStorage
import com.ovigest.core.zootech.DateRange
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/**
 * État du module Rapports.
 * - Compteurs réactifs + 3 exports CSV « rapides » historiques (inchangés, aucune régression).
 * - Compositeur professionnel : type / période / format, fichier prêt à partager ([pendingExport]).
 * - Historique des exports (ReportStore) avec re-partage et suppression.
 */
data class ReportsUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val animalCount: Int = 0,
    val transactionCount: Int = 0,
    val alertCount: Int = 0,
    val reportType: ReportType = ReportType.ZOOTECH,
    val reportFormat: ReportFormat = ReportFormat.PDF,
    val period: ReportPeriod = ReportPeriod.MONTH,
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    val selectedAnimalId: String? = null,
    val animalOptions: List<Pair<String, String>> = emptyList(),
    val history: List<ReportStore.Info> = emptyList(),
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
    val pendingShare: File? = null,
    val pendingExport: ExportedReport? = null,
)

/**
 * Rapports 100 % hors ligne. Réutilise les repositories existants et les moteurs zootechniques
 * purs (aucune requête nouvelle, aucune duplication de données). PrivateStorage.reportsDir est
 * déjà déclaré dans file_paths.xml du FileProvider applicatif. OVIGEST n'envoie jamais rien
 * sur le réseau : le partage passe par le sélecteur Android.
 *
 * CORRECTIF COMPILATION — les fonctions locales animalCodes()/vaccineNames() de buildDocument
 * sont déclarées `suspend` : une fonction locale n'hérite pas du caractère suspend de la
 * fonction englobante, or elles appellent Flow.first() (suspend).
 */
@HiltViewModel
class ReportsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val flockRepository: FlockRepository,
    private val breedRepository: BreedRepository,
    private val economicsRepository: EconomicsRepository,
    private val eventRepository: EventRepository,
    private val healthRepository: HealthRepository,
    private val reproductionRepository: ReproductionRepository,
    private val growthRepository: GrowthRepository,
    private val productionRepository: ProductionRepository,
    private val dashboardDomainRepository: DashboardDomainRepository,
    private val settingsRepository: SettingsRepository,
    private val storage: PrivateStorage,
    private val clock: AppClock,
    private val exporter: ReportExporter,
    private val store: ReportStore,
) : ViewModel() {

    private val local = MutableStateFlow(ReportsUiState())

    val state: StateFlow<ReportsUiState> = combine(
        flockRepository.observeAnimals(),
        economicsRepository.observeTransactions(),
        eventRepository.observeActiveAlerts(),
        local,
    ) { animals, transactions, alerts, l ->
        val active = animals.filter { it.deletedAt == null }
        l.copy(
            loading = false,
            animalCount = active.size,
            transactionCount = transactions.count { it.deletedAt == null },
            alertCount = alerts.size,
            animalOptions = active.sortedBy { it.internalCode }.map { it.id to it.internalCode },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUiState())

    init {
        viewModelScope.launch { refreshHistory() }
    }

    // ── Feedback / consommation des événements ───────────────────────────────────────────
    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }
    fun consumeShare() { local.update { it.copy(pendingShare = null) } }
    fun consumeExport() { local.update { it.copy(pendingExport = null) } }
    fun shareFailed() { local.update { it.copy(errorKey = "error_export_failed") } }

    // ── Sélection du compositeur professionnel ───────────────────────────────────────────
    fun selectType(type: ReportType) { local.update { it.copy(reportType = type, errorKey = null) } }
    fun selectFormat(format: ReportFormat) { local.update { it.copy(reportFormat = format) } }
    fun selectPeriod(period: ReportPeriod) { local.update { it.copy(period = period, errorKey = null) } }
    fun setCustomFrom(date: LocalDate) { local.update { it.copy(customFrom = date, errorKey = null) } }
    fun setCustomTo(date: LocalDate) { local.update { it.copy(customTo = date, errorKey = null) } }
    fun selectAnimal(id: String?) { local.update { it.copy(selectedAnimalId = id, errorKey = null) } }

    /** Intent de partage (délégué à ReportExporter : FileProvider + grants, source unique). */
    fun shareIntent(exported: ExportedReport): Intent = exporter.shareIntent(exported)

    // ── Export professionnel ─────────────────────────────────────────────────────────────
    fun exportReport() {
        if (local.value.busy) return
        val sel = local.value
        viewModelScope.launch {
            local.update {
                it.copy(busy = true, errorKey = null, messageKey = null, messageArgs = emptyList(), pendingExport = null, pendingShare = null)
            }
            val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            val range = ReportPeriod.range(sel.period, today, sel.customFrom, sel.customTo)
            if (range == null) {
                local.update { it.copy(busy = false, errorKey = "error_date_range") }
                return@launch
            }
            val prefs = settingsRepository.observePreferences().first()
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            val built = appResultOf { buildDocument(sel, today, range, prefs.currencyCode, locale) }
            when (built) {
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = built.error.messageKey) }
                is AppResult.Success -> {
                    val meta = ReportRenderMeta(
                        farmName = prefs.farm?.name,
                        generatedAtLabel = context.getString(R.string.reports_generated),
                        periodLabel = context.getString(DS.string.period),
                        pageLabel = context.getString(R.string.reports_page),
                        locale = locale,
                        rtl = TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL,
                    )
                    val baseName = "${sel.reportType.name.lowercase(Locale.ROOT)}_$today"
                    when (val exp = exporter.export(built.data, sel.reportFormat, baseName, meta)) {
                        is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = exp.error.messageKey) }
                        is AppResult.Success -> {
                            val history = store.list()
                            local.update {
                                it.copy(
                                    busy = false,
                                    messageKey = "reports_exported",
                                    messageArgs = listOf(exp.data.fileName),
                                    pendingExport = exp.data,
                                    history = history,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** Assemble le document selon le type, en réutilisant repositories + moteurs purs. */
    private suspend fun buildDocument(
        sel: ReportsUiState, today: LocalDate, range: DateRange, currency: String, locale: Locale,
    ): ReportDocument {
        val builder = ReportDocumentBuilder(context, locale)
        val generatedAt = clock.now().toEpochMilli()

        // Fonctions locales SUSPEND : elles appellent Flow.first() et sont invoquées
        // depuis le corps coroutine de buildDocument (correctif compilation).
        suspend fun animalCodes(): Map<String, String> =
            flockRepository.observePedigreeLinks().first().associate { it.id to it.code }

        suspend fun vaccineNames(): Map<String, String> =
            healthRepository.observeVaccines().first().associate { it.id to it.name }

        return when (sel.reportType) {
            ReportType.ZOOTECH -> {
                val animals = flockRepository.observeAnimals().first()
                if (animals.none { it.deletedAt == null }) throw AppException(appError("report_empty", "error_report_empty"))
                builder.zootech(
                    generatedAt, today, range, animals,
                    reproductionRepository.observeMatings().first(),
                    reproductionRepository.observeKindlings().first(),
                    dashboardDomainRepository.observeAllLambs().first(),
                    dashboardDomainRepository.observeAllWeighings().first(),
                )
            }
            ReportType.HEALTH -> {
                val treatments = dashboardDomainRepository.observeAllTreatments().first()
                val records = dashboardDomainRepository.observeAllRecords().first()
                val coprology = dashboardDomainRepository.observeAllCoprology().first()
                val vaccinations = dashboardDomainRepository.observeAllVaccinations().first()
                val withdrawals = healthRepository.observeActiveWithdrawals(today).first()
                val quarantines = healthRepository.observeActiveQuarantines().first()
                val due = healthRepository.observeVaccinationsDue(today.plusDays(60)).first()
                val empty = treatments.none { range.contains(it.startDate) } &&
                    records.none { range.contains(it.recordDate) } &&
                    coprology.none { range.contains(it.testDate) } &&
                    vaccinations.none { range.contains(it.vaccinationDate) } &&
                    withdrawals.isEmpty() && quarantines.isEmpty() && due.isEmpty()
                if (empty) throw AppException(appError("report_empty", "error_report_empty"))
                builder.health(
                    generatedAt, range, records, treatments, coprology, vaccinations,
                    withdrawals, quarantines, due, vaccineNames(), animalCodes(),
                )
            }
            ReportType.ECONOMICS -> {
                val transactions = economicsRepository.observeTransactionsBetween(range.from, range.to).first()
                if (transactions.isEmpty()) throw AppException(appError("report_empty", "error_report_empty"))
                val alive = flockRepository.observeAnimals().first()
                    .count { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
                builder.economics(generatedAt, range, currency, transactions, economicsRepository.observePartners().first(), alive)
            }
            ReportType.PRODUCTION -> {
                val shearings = productionRepository.observeShearingsBetween(range.from, range.to).first()
                val milk = productionRepository.observeMilkBetween(range.from, range.to).first()
                val deliveries = productionRepository.observeDeliveriesBetween(range.from, range.to).first()
                if (shearings.isEmpty() && milk.isEmpty() && deliveries.isEmpty()) {
                    throw AppException(appError("report_empty", "error_report_empty"))
                }
                builder.production(generatedAt, range, currency, shearings, milk, deliveries, economicsRepository.observePartners().first(), animalCodes())
            }
            ReportType.ANIMAL_DOSSIER -> {
                val id = sel.selectedAnimalId ?: throw AppException(appError("not_found", "error_not_found"))
                val animal = flockRepository.getAnimal(id)
                if (animal == null || animal.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
                val breeds = breedRepository.observeBreeds().first().associate { it.id to it.name }
                val lots = flockRepository.observeLots().first().associate { it.id to it.name }
                val codes = animalCodes()
                builder.animalDossier(
                    generatedAt, today, animal,
                    animal.breedId?.let { breeds[it] }, animal.lotId?.let { lots[it] },
                    animal.motherId?.let { codes[it] }, animal.fatherId?.let { codes[it] },
                    growthRepository.observeWeighings(id).first(),
                    healthRepository.observeTreatments(id).first(),
                    healthRepository.observeRecords(id).first(),
                    healthRepository.observeVaccinations(id).first(),
                    healthRepository.observeCoprology(id).first(),
                    healthRepository.observeQuarantines().first().filter { it.animalId == id },
                    reproductionRepository.observeMatingsForEwe(id).first(),
                    reproductionRepository.observeKindlingsForMother(id).first(),
                    reproductionRepository.observePregnancyChecks(id).first(),
                    vaccineNames(),
                )
            }
            ReportType.SANITARY_REGISTER -> {
                val rows = SanitaryRegister.build(
                    dashboardDomainRepository.observeAllTreatments().first(),
                    dashboardDomainRepository.observeAllRecords().first(),
                    dashboardDomainRepository.observeAllVaccinations().first(),
                    dashboardDomainRepository.observeAllCoprology().first(),
                    healthRepository.observeQuarantines().first(),
                    range.from, range.to,
                )
                if (rows.isEmpty()) throw AppException(appError("report_empty", "error_report_empty"))
                builder.sanitaryRegister(generatedAt, range, rows, animalCodes(), vaccineNames())
            }
            ReportType.FLOCK_INVENTORY -> {
                val animals = flockRepository.observeAnimals().first()
                if (animals.none { it.deletedAt == null }) throw AppException(appError("report_empty", "error_report_empty"))
                builder.flockInventory(generatedAt, today, animals, breedRepository.observeBreeds().first(), flockRepository.observeLots().first())
            }
        }
    }

    // ── Historique : re-partage / suppression ────────────────────────────────────────────
    fun shareHistory(fileName: String) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, pendingExport = null) }
            when (val result = exporter.historyShare(fileName)) {
                is AppResult.Success -> local.update { it.copy(busy = false, pendingExport = result.data) }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }

    fun deleteHistory(fileName: String) {
        viewModelScope.launch {
            store.delete(fileName)
            refreshHistory()
        }
    }

    private suspend fun refreshHistory() {
        val history = store.list()
        local.update { it.copy(history = history) }
    }

    // ── Exports CSV « rapides » historiques (comportement strictement inchangé) ──────────
    fun exportAnimals() = export("cheptel") {
        val animals = flockRepository.observeAnimals().first().filter { it.deletedAt == null }
        if (animals.isEmpty()) throw AppException(appError("report_empty", "error_report_empty"))
        ReportsCsv.animals(animals, breedRepository.observeBreeds().first(), flockRepository.observeLots().first())
    }

    fun exportTransactions() = export("transactions") {
        val transactions = economicsRepository.observeTransactions().first().filter { it.deletedAt == null }
        if (transactions.isEmpty()) throw AppException(appError("report_empty", "error_report_empty"))
        ReportsCsv.transactions(transactions, economicsRepository.observePartners().first())
    }

    fun exportAlerts() = export("alertes") {
        val alerts = eventRepository.observeActiveAlerts().first()
        if (alerts.isEmpty()) throw AppException(appError("report_empty", "error_report_empty"))
        ReportsCsv.alerts(alerts)
    }

    private fun export(prefix: String, build: suspend () -> String) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update {
                it.copy(busy = true, errorKey = null, messageKey = null, messageArgs = emptyList(), pendingShare = null, pendingExport = null)
            }
            val result = appResultOf {
                val csv = build()
                val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
                val file = File(storage.reportsDir, ReportsCsv.fileName(prefix, today))
                try {
                    file.outputStream().use { out ->
                        out.write(0xEF); out.write(0xBB); out.write(0xBF) // BOM UTF-8 (Excel)
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    }
                } catch (_: IOException) {
                    throw AppException(appError("export_failed", "error_export_failed"))
                }
                file
            }
            when (result) {
                is AppResult.Success -> local.update {
                    it.copy(
                        busy = false,
                        messageKey = "reports_exported",
                        messageArgs = listOf(result.data.name),
                        pendingShare = result.data,
                    )
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }
}