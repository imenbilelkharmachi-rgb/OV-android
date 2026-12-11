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
import com.ovigest.core.designsystem.interop.ShareTarget
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.EventRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.storage.PrivateStorage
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
 * État du centre de rapports : assistant de création (audience → modèle → période →
 * périmètre → options) + bibliothèque (recherche, filtres, archivage, épinglage,
 * duplication, journal des partages) + exports CSV « rapides » historiques (inchangés).
 */
data class ReportsUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val tab: Int = 0,
    val audience: ReportAudience = ReportAudience.MANAGER,
    val reportType: ReportType = ReportType.ZOOTECH,
    val reportFormat: ReportFormat = ReportFormat.PDF,
    val period: ReportPeriod = ReportPeriod.MONTH,
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    val selectedAnimalId: String? = null,
    val selectedLotId: String? = null,
    val options: ReportOptions = ReportOptions(confidential = true),
    val animalOptions: List<Pair<String, String>> = emptyList(),
    val lotOptions: List<Pair<String, String>> = emptyList(),
    val animalCount: Int = 0,
    val transactionCount: Int = 0,
    val alertCount: Int = 0,
    val library: List<ReportStore.Entry> = emptyList(),
    val libraryQuery: String = "",
    val audienceFilter: ReportAudience? = null,
    val showArchived: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
    val pendingShare: File? = null,
    val pendingExport: ExportedReport? = null,
    val pendingOpen: String? = null,
) {
    val request: ReportRequest
        get() = ReportRequest(
            type = reportType, audience = audience, period = period,
            customFromIso = customFrom?.toString(), customToIso = customTo?.toString(),
            animalId = selectedAnimalId, lotId = selectedLotId, options = options,
        )

    val visibleLibrary: List<ReportStore.Entry>
        get() = library.filter { e ->
            (showArchived || !e.archived) &&
                (audienceFilter == null || e.audience == audienceFilter) &&
                (libraryQuery.isBlank() || e.title.contains(libraryQuery, true) || e.fileName.contains(libraryQuery, true))
        }
}

/**
 * Centre de rapports 100 % hors ligne. Réutilise les repositories existants via
 * ReportDataAssembler (aucune requête nouvelle, aucune duplication de données).
 * PrivateStorage.reportsDir est déclaré dans file_paths.xml du FileProvider applicatif.
 * OVIGEST n'envoie jamais rien sur le réseau : le partage passe par le sélecteur Android
 * ou une application cible choisie par l'éleveur (ExternalApps, repli transparent).
 */
@HiltViewModel
class ReportsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val flockRepository: FlockRepository,
    private val breedRepository: BreedRepository,
    private val economicsRepository: EconomicsRepository,
    private val eventRepository: EventRepository,
    private val settingsRepository: SettingsRepository,
    private val storage: PrivateStorage,
    private val clock: AppClock,
    private val assembler: ReportDataAssembler,
    private val exporter: ReportExporter,
    private val store: ReportStore,
) : ViewModel() {

    private val local = MutableStateFlow(ReportsUiState())

    val state: StateFlow<ReportsUiState> = combine(
        flockRepository.observeAnimals(),
        economicsRepository.observeTransactions(),
        eventRepository.observeActiveAlerts(),
        flockRepository.observeLots(),
        local,
    ) { animals, transactions, alerts, lots, l ->
        val active = animals.filter { it.deletedAt == null }
        l.copy(
            loading = false,
            animalCount = active.size,
            transactionCount = transactions.count { it.deletedAt == null },
            alertCount = alerts.size,
            animalOptions = active.sortedBy { it.internalCode }.map { it.id to it.internalCode },
            lotOptions = lots.filter { it.deletedAt == null }.sortedBy { it.name }.map { it.id to it.name },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUiState())

    init {
        viewModelScope.launch { refreshLibrary() }
    }

    // ── Feedback / consommation des événements ─────────────────────────────────────────
    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }
    fun consumeShare() { local.update { it.copy(pendingShare = null) } }
    fun consumeExport() { local.update { it.copy(pendingExport = null) } }
    fun consumeOpen() { local.update { it.copy(pendingOpen = null) } }
    fun shareFailed() { local.update { it.copy(errorKey = "error_export_failed") } }

    // ── Assistant de création ──────────────────────────────────────────────────────────
    fun selectTab(tab: Int) { local.update { it.copy(tab = tab) } }

    fun selectAudience(audience: ReportAudience) {
        local.update {
            it.copy(
                audience = audience,
                reportType = audience.types.first(),
                options = it.options.copy(confidential = audience.confidentialByDefault),
                errorKey = null,
            )
        }
    }

    fun selectType(type: ReportType) {
        local.update { if (it.audience.allows(type)) it.copy(reportType = type, errorKey = null) else it }
    }

    fun selectFormat(format: ReportFormat) { local.update { it.copy(reportFormat = format) } }
    fun selectPeriod(period: ReportPeriod) { local.update { it.copy(period = period, errorKey = null) } }
    fun setCustomFrom(date: LocalDate) { local.update { it.copy(customFrom = date, errorKey = null) } }
    fun setCustomTo(date: LocalDate) { local.update { it.copy(customTo = date, errorKey = null) } }
    fun selectAnimal(id: String?) { local.update { it.copy(selectedAnimalId = id, errorKey = null) } }
    fun selectLot(id: String?) { local.update { it.copy(selectedLotId = id, errorKey = null) } }
    fun setOptions(transform: (ReportOptions) -> ReportOptions) { local.update { it.copy(options = transform(it.options)) } }

    /** Intent de partage (délégué à ReportExporter : FileProvider + grants, source unique). */
    fun shareIntent(exported: ExportedReport): Intent = exporter.shareIntent(exported)

    // ── Génération ─────────────────────────────────────────────────────────────────────
    fun generate() {
        if (local.value.busy) return
        val request = local.value.request
        val format = local.value.reportFormat
        viewModelScope.launch {
            local.update {
                it.copy(busy = true, errorKey = null, messageKey = null, messageArgs = emptyList(), pendingExport = null, pendingShare = null)
            }
            when (val result = generateInternal(request, format)) {
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
                is AppResult.Success -> {
                    val history = store.list()
                    local.update {
                        it.copy(
                            busy = false,
                            messageKey = "reports_exported",
                            messageArgs = listOf(result.data.fileName),
                            pendingExport = result.data,
                            library = history,
                        )
                    }
                }
            }
        }
    }

    private suspend fun generateInternal(request: ReportRequest, format: ReportFormat): AppResult<ExportedReport> =
        appResultOf {
            val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            if (request.usesPeriod() && request.range(today) == null) {
                throw AppException(appError("date_range", "error_date_range"))
            }
            val prefs = settingsRepository.observePreferences().first()
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            val document = assembler.assemble(request, locale)
            val meta = renderMeta(prefs, locale, request.options)
            val baseName = "${request.type.name.lowercase(Locale.ROOT)}_$today"
            when (val exp = exporter.export(document, format, baseName, meta, request)) {
                is AppResult.Failure -> throw AppException(exp.error)
                is AppResult.Success -> exp.data
            }
        }

    private fun renderMeta(prefs: AppPreferences, locale: Locale, options: ReportOptions): ReportRenderMeta =
        ReportRenderMeta(
            farmName = prefs.farm?.name,
            generatedAtLabel = context.getString(R.string.reports_generated),
            periodLabel = context.getString(DS.string.period),
            pageLabel = context.getString(R.string.reports_page),
            locale = locale,
            rtl = TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL,
            ownerName = prefs.farm?.ownerName,
            recipientName = options.recipientName,
            recipientLabel = context.getString(R.string.reports_cover_recipient),
            referenceLabel = context.getString(R.string.reports_cover_reference),
            confidentialLabel = if (options.confidential) context.getString(R.string.reports_cover_confidential) else null,
            tocTitle = context.getString(R.string.reports_cover_toc),
            signatureTitle = context.getString(R.string.reports_cover_signature),
            establishedByLabel = context.getString(R.string.reports_cover_established_by),
            receivedByLabel = context.getString(R.string.reports_cover_received_by),
            signatureDateLabel = context.getString(DS.string.col_date),
            generatedByLabel = context.getString(R.string.reports_cover_generated_by),
        )

    // ── Bibliothèque : ouvrir, partager, dupliquer, archiver, épingler, renommer, supprimer ──
    fun openReport(fileName: String) {
        if (exporter.fileOf(fileName) == null) {
            local.update { it.copy(errorKey = "error_not_found") }
        } else {
            local.update { it.copy(pendingOpen = fileName) }
        }
    }

    fun shareEntry(fileName: String) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true, errorKey = null, pendingExport = null) }
            when (val result = exporter.historyShare(fileName)) {
                is AppResult.Success -> {
                    store.recordShare(fileName, clock.now().toEpochMilli())
                    val history = store.list()
                    local.update { it.copy(busy = false, pendingExport = result.data, library = history) }
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }

    /** Partage ciblé (WhatsApp, Gmail…) ; repli transparent sur le sélecteur Android. */
    fun shareEntryTo(fileName: String, target: ShareTarget) {
        if (local.value.busy) return
        viewModelScope.launch {
            when (val result = exporter.historyShare(fileName)) {
                is AppResult.Success -> {
                    if (exporter.shareTo(result.data, target)) {
                        store.recordShare(fileName, clock.now().toEpochMilli())
                        val history = store.list()
                        local.update { it.copy(library = history) }
                    } else {
                        shareFailed()
                    }
                }
                is AppResult.Failure -> local.update { it.copy(errorKey = result.error.messageKey) }
            }
        }
    }

    /** Duplication : même demande, nouvel instantané (nouvelles données, mêmes réglages). */
    fun duplicate(fileName: String) {
        if (local.value.busy) return
        viewModelScope.launch {
            val entry = store.find(fileName)
            val request = entry?.request
            if (entry == null || request == null) {
                local.update { it.copy(errorKey = "error_not_found") }
                return@launch
            }
            local.update { it.copy(busy = true, errorKey = null, messageKey = null, pendingExport = null) }
            when (val result = generateInternal(request, entry.format ?: ReportFormat.PDF)) {
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
                is AppResult.Success -> {
                    val history = store.list()
                    local.update {
                        it.copy(
                            busy = false,
                            messageKey = "reports_exported",
                            messageArgs = listOf(result.data.fileName),
                            pendingExport = result.data,
                            library = history,
                        )
                    }
                }
            }
        }
    }

    fun setArchived(fileName: String, archived: Boolean) {
        viewModelScope.launch {
            store.update(fileName) { it.copy(archived = archived, pinned = if (archived) false else it.pinned) }
            refreshLibrary()
        }
    }

    fun setPinned(fileName: String, pinned: Boolean) {
        viewModelScope.launch {
            store.update(fileName) { it.copy(pinned = pinned) }
            refreshLibrary()
        }
    }

    fun rename(fileName: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            store.update(fileName) { it.copy(title = title.trim()) }
            refreshLibrary()
        }
    }

    fun delete(fileName: String) {
        viewModelScope.launch {
            store.delete(fileName)
            refreshLibrary()
        }
    }

    fun setLibraryQuery(query: String) { local.update { it.copy(libraryQuery = query) } }
    fun setAudienceFilter(audience: ReportAudience?) { local.update { it.copy(audienceFilter = audience) } }
    fun setShowArchived(show: Boolean) { local.update { it.copy(showArchived = show) } }

    private suspend fun refreshLibrary() {
        val library = store.list()
        local.update { it.copy(library = library) }
    }

    // ── Exports CSV « rapides » historiques (comportement strictement inchangé) ─────────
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
                is AppResult.Success -> {
                    val history = store.list()
                    local.update {
                        it.copy(
                            busy = false,
                            messageKey = "reports_exported",
                            messageArgs = listOf(result.data.name),
                            pendingShare = result.data,
                            library = history,
                        )
                    }
                }
                is AppResult.Failure -> local.update { it.copy(busy = false, errorKey = result.error.messageKey) }
            }
        }
    }
}