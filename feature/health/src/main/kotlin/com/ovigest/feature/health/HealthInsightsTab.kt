package com.ovigest.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.domain.model.LifeStatus
import java.time.LocalDate
import java.util.Locale

/**
 * LOT H2 — onglet « Pilotage » : aide à la décision sanitaire en lecture seule.
 *
 * N'utilise que des champs HealthUiState vérifiés (treatments, records, coprology,
 * quarantines, vaccinationsDue). Animaux / codes / lots proviennent du
 * HealthSessionViewModel (FlockRepository), ce qui évite toute hypothèse sur les
 * champs de référence de HealthUiState.
 *
 * Le CRUD des 5 onglets historiques n'est pas modifié.
 */
@Composable
fun HealthInsightsTab(
    state: HealthUiState,
    sessionViewModel: HealthSessionViewModel = hiltViewModel(),
) {
    val refs by sessionViewModel.refs.collectAsStateWithLifecycle()
    val session by sessionViewModel.session.collectAsStateWithLifecycle()
    val locale = Locale.getDefault()
    val today = LocalDate.now()
    var showSession by remember { mutableStateOf(false) }

    val aliveIds = remember(refs.animals) {
        refs.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
            .map { it.id }.toSet()
    }
    val triage = remember(state.coprology, aliveIds) { HealthAnalytics.parasiteTriage(state.coprology, aliveIds) }
    val fecrt = remember(state.coprology, aliveIds) { HealthAnalytics.fecrt(state.coprology, aliveIds) }
    val recurrences = remember(state.treatments, aliveIds) { HealthAnalytics.recurrences(state.treatments, aliveIds) }
    val morbidity = remember(state.records, state.treatments, aliveIds) {
        HealthAnalytics.morbidity(state.records, state.treatments, aliveIds, today.minusDays(30), today)
    }
    val quarantineAlerts = remember(state.quarantines, aliveIds) {
        HealthAnalytics.quarantineAlerts(state.quarantines, aliveIds, today)
    }
    val withdrawals = remember(state.treatments, aliveIds) {
        HealthAnalytics.withdrawalSafety(state.treatments, aliveIds, today)
    }

    fun percent(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"
    fun code(animalId: String): String = refs.codes[animalId] ?: "—"

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(
                onClick = { showSession = true },
                enabled = refs.lots.isNotEmpty() && !session.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.health_session_treat_lot)) }
        }

        item {
            val report = session.report
            if (report != null) {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(
                                if (report.failed > 0) R.string.health_session_partial else R.string.health_session_success,
                                report.written,
                                report.failed,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (report.failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                        if (report.alreadyDone > 0) {
                            Text(stringResource(R.string.health_session_already_done, report.alreadyDone))
                        }
                    }
                }
            }
        }

        item {
            SectionTitle(stringResource(R.string.insights_kpi_title))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.insights_incidence), percent(morbidity.incidencePercent))
                    InfoRow(stringResource(R.string.insights_refugia), percent(triage.refugiaPercent))
                    InfoRow(
                        stringResource(R.string.insights_boosters_due),
                        Formatters.number(state.vaccinationsDue.size.toDouble(), locale, 0),
                    )
                    InfoRow(
                        stringResource(R.string.insights_withdrawals_active),
                        Formatters.number(withdrawals.size.toDouble(), locale, 0),
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.insights_triage_title)) }
        if (triage.toTreat.isEmpty() && triage.toRecheck.isEmpty()) {
            item { EmptyText(stringResource(R.string.insights_triage_empty)) }
        }
        items(triage.toTreat, key = { "treat-${it.animalId}" }) { c ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(code(c.animalId), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.insights_treat_now),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    c.famacha?.let { InfoRow(stringResource(R.string.insights_famacha), it.toString()) }
                    c.epg?.let { InfoRow(stringResource(R.string.insights_epg), it.toString()) }
                    InfoRow(stringResource(R.string.insights_test_date), Formatters.date(c.testDate, locale))
                }
            }
        }
        items(triage.toRecheck, key = { "recheck-${it.animalId}" }) { c ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(code(c.animalId), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.insights_recheck), style = MaterialTheme.typography.bodyMedium)
                    c.famacha?.let { InfoRow(stringResource(R.string.insights_famacha), it.toString()) }
                    c.epg?.let { InfoRow(stringResource(R.string.insights_epg), it.toString()) }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.insights_fecrt_title)) }
        if (fecrt.isEmpty()) item { EmptyText(stringResource(R.string.insights_fecrt_empty)) }
        items(fecrt, key = { "fecrt-${it.animalId}-${it.postDate}" }) { r ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(code(r.animalId), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            percent(r.reductionPercent),
                            color = if (r.effective) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            stringResource(
                                if (r.effective) R.string.insights_fecrt_effective else R.string.insights_fecrt_suspect,
                            ),
                        )
                    }
                    InfoRow(
                        stringResource(R.string.insights_fecrt_pair),
                        "${r.preEpg} → ${r.postEpg} · ${Formatters.date(r.preDate, locale)} → ${Formatters.date(r.postDate, locale)}",
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.insights_recurrence_title)) }
        if (recurrences.isEmpty()) item { EmptyText(stringResource(R.string.insights_recurrence_empty)) }
        items(recurrences, key = { "rec-${it.animalId}-${it.secondDate}-${it.medicationName}" }) { r ->
            InfoRow(
                code(r.animalId) + " · " + r.medicationName,
                stringResource(R.string.insights_recurrence_days, r.daysBetween.toInt()),
            )
        }

        item { SectionTitle(stringResource(R.string.insights_quarantine_title)) }
        if (quarantineAlerts.isEmpty()) item { EmptyText(stringResource(R.string.insights_quarantine_empty)) }
        items(quarantineAlerts, key = { "qa-${it.quarantine.id}" }) { alert ->
            InfoRow(
                code(alert.quarantine.animalId),
                stringResource(R.string.insights_quarantine_overdue, alert.daysOverdue.toInt()),
            )
        }

        item { SectionTitle(stringResource(R.string.insights_withdrawal_title)) }
        if (withdrawals.isEmpty()) item { EmptyText(stringResource(R.string.insights_withdrawal_empty)) }
        items(withdrawals, key = { "wd-${it.animalId}" }) { w ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(code(w.animalId), style = MaterialTheme.typography.titleMedium)
                    w.meatUntil?.let {
                        InfoRow(
                            stringResource(R.string.insights_meat),
                            Formatters.date(it, locale) + " · " +
                                stringResource(R.string.insights_days_left, w.meatDaysLeft?.toInt() ?: 0),
                        )
                    }
                    w.milkUntil?.let {
                        InfoRow(
                            stringResource(R.string.insights_milk),
                            Formatters.date(it, locale) + " · " +
                                stringResource(R.string.insights_days_left, w.milkDaysLeft?.toInt() ?: 0),
                        )
                    }
                }
            }
        }
    }

    if (showSession) {
        HealthSessionDialog(
            lots = refs.lots,
            busy = session.busy,
            blockKey = session.block,
            onDismiss = { showSession = false; sessionViewModel.clearSession() },
            onSave = { lotId, form ->
                sessionViewModel.startTreatmentSession(lotId, state.treatments, form)
            },
        )
    }
}