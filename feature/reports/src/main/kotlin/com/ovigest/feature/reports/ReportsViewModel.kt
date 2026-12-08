package com.ovigest.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.EventRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.storage.PrivateStorage
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

/**
 * État du module Rapports. Compteurs réactifs (mêmes flux que les modules métier),
 * [pendingShare] : fichier prêt à partager (consommé une fois par l'écran).
 */
data class ReportsUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val animalCount: Int = 0,
    val transactionCount: Int = 0,
    val alertCount: Int = 0,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
    val pendingShare: File? = null,
)

/**
 * Exports CSV 100 % hors ligne. Réutilise les repositories existants (aucune requête
 * nouvelle, aucune duplication de données) et PrivateStorage.reportsDir (déclaré dans
 * file_paths.xml du FileProvider applicatif). Le partage est déclenché par l'écran via
 * le sélecteur Android : OVIGEST n'envoie jamais rien sur le réseau.
 *
 * Garde-fous : liste vide → error_report_empty ; échec d'écriture → error_export_failed
 * (clés traduites par ErrorText du design system). Aucune exception silencieuse.
 */
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val flockRepository: FlockRepository,
    private val breedRepository: BreedRepository,
    private val economicsRepository: EconomicsRepository,
    private val eventRepository: EventRepository,
    private val storage: PrivateStorage,
    private val clock: AppClock,
) : ViewModel() {

    private val local = MutableStateFlow(ReportsUiState())

    val state: StateFlow<ReportsUiState> = combine(
        flockRepository.observeAnimals(),
        economicsRepository.observeTransactions(),
        eventRepository.observeActiveAlerts(),
        local,
    ) { animals, transactions, alerts, l ->
        l.copy(
            loading = false,
            animalCount = animals.count { it.deletedAt == null },
            transactionCount = transactions.count { it.deletedAt == null },
            alertCount = alerts.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUiState())

    fun clearError() { local.update { it.copy(errorKey = null) } }
    fun clearMessage() { local.update { it.copy(messageKey = null, messageArgs = emptyList()) } }
    fun consumeShare() { local.update { it.copy(pendingShare = null) } }
    fun shareFailed() { local.update { it.copy(errorKey = "error_export_failed") } }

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
                it.copy(busy = true, errorKey = null, messageKey = null, messageArgs = emptyList(), pendingShare = null)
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