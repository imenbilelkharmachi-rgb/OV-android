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
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.domain.model.LifeStatus
import java.util.Locale

/**
 * LOT H2 — onglet « Pilotage » : aide à la décision sanitaire.
 * LOT H4 — fiabilité et actions de lot :
 *
 *  1. DÉLAIS D'ATTENTE EXACTS : withdrawalSafety est calculé sur [HealthUiState.withdrawals]
 *     (port observeActiveWithdrawals = historique COMPLET), plus jamais sur la liste
 *     tronquée des 100 derniers soins. Aucun délai actif ne peut disparaître de l'écran.
 *  2. RAPPELS VACCINAUX CORRECTS : HealthAnalytics.prophylaxis déduplique la dernière dose
 *     par (animal, vaccin) et sépare EN RETARD / À VENIR (30 j).
 *  3. ACTIONS DE LOT : session de traitement (+ coût comptabilisé) et session de VACCINATION,
 *     rapports honnêtes et relançables.
 *  4. HORLOGE : date du jour = [HealthUiState.today] (AppClock), plus de LocalDate.now().
 *
 * LOT H5 — analyses sans troncature :
 *  5. triage / FECRT sur [HealthUiState.insightCoprology] (180 j), récidives / morbidité sur
 *     [HealthUiState.insightTreatments] / [HealthUiState.insightRecords] (90 j) ;
 *  6. rappels sur [HealthUiState.latestVaccinations] (dernière dose par animal/vaccin,
 *     historique complet) — une revaccination annule définitivement l'ancien rappel ;
 *  7. déduplication de la session de soins sur la fenêtre 90 j (meilleure couverture).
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
    val today = state.today
    var showTreatmentSession by remember { mutableStateOf(false) }
    var showVaccinationSession by remember { mutableStateOf(false) }

    val aliveIds = remember(refs.animals) {
        refs.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
            .map { it.id }.toSet()
    }
    val triage = remember(state.insightCoprology, aliveIds) { HealthAnalytics.parasiteTriage(state.insightCoprology, aliveIds) }
    val fecrt = remember(state.insightCoprology, aliveIds) { HealthAnalytics.fecrt(state.insightCoprology, aliveIds) }
    val recurrences = remember(state.insightTreatments, aliveIds) { HealthAnalytics.recurrences(state.insightTreatments, aliveIds) }
    val morbidity = remember(state.insightRecords, state.insightTreatments, aliveIds, today) {
        HealthAnalytics.morbidity(state.insightRecords, state.insightTreatments, aliveIds, today.minusDays(30), today)
    }
    val quarantineAlerts = remember(state.quarantines, aliveIds, today) {
        HealthAnalytics.quarantineAlerts(state.quarantines, aliveIds, today)
    }
    // H4 — source EXACTE : tous les délais d'attente actifs, quel que soit l'ancienneté du soin.
    val withdrawals = remember(state.withdrawals, aliveIds, today) {
        HealthAnalytics.withdrawalSafety(state.withdrawals, aliveIds, today)
    }
    // H5 — rappels sur la DERNIÈRE dose par (animal, vaccin), historique complet.
    val prophylaxis = remember(state.latestVaccinations, aliveIds, today) {
        HealthAnalytics.prophylaxis(
            vaccinations = state.latestVaccinations,
            aliveAnimalIds = aliveIds,
            today = today,
            from = today.minusDays(365),
            to = today,
        )
    }

    fun percent(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"
    fun code(animalId: String): String = refs.codes[animalId] ?: "—"
    fun vaccineName(vaccineId: String): String = state.vaccines.firstOrNull { it.id == vaccineId }?.name ?: "—"

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SectionTitle(stringResource(R.string.health_h4_sessions_title)) }
        item {
            Button(
                onClick = { showTreatmentSession = true },
                enabled = refs.lots.isNotEmpty() && !session.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.health_session_treat_lot)) }
        }
        item {
            Button(
                onClick = { showVaccinationSession = true },
                enabled = refs.lots.isNotEmpty() && state.vaccines.isNotEmpty() && !session.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.health_session_vaccinate_lot)) }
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
                        session.expenseSavedAmount?.let { amount ->
                            Text(
                                stringResource(
                                    R.string.health_h4_expense_saved,
                                    Formatters.number(amount, locale, 2) + " " + refs.currency,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (session.expenseErrorKey != null) {
                            Text(
                                stringResource(R.string.health_h4_expense_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            ErrorText(session.expenseErrorKey)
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
                        Formatters.number(prophylaxis.overdue.size.toDouble(), locale, 0),
                    )
                    InfoRow(
                        stringResource(R.string.health_h4_boosters_upcoming),
                        Formatters.number(prophylaxis.upcoming.size.toDouble(), locale, 0),
                    )
                    InfoRow(
                        stringResource(R.string.insights_withdrawals_active),
                        Formatters.number(withdrawals.size.toDouble(), locale, 0),
                    )
                }
            }
        }
        item {
            Text(
                stringResource(R.string.health_h5_coverage_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item { SectionTitle(stringResource(R.string.health_h4_prophylaxis_title)) }
        item {
            Text(
                stringResource(R.string.health_h5_prophylaxis_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (prophylaxis.overdue.isEmpty() && prophylaxis.upcoming.isEmpty()) {
            item { EmptyText(stringResource(R.string.health_h4_prophylaxis_empty)) }
        }
        if (prophylaxis.overdue.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.health_h4_overdue_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            items(prophylaxis.overdue, key = { "ov-${it.id}" }) { v ->
                InfoRow(
                    code(v.animalId) + " · " + vaccineName(v.vaccineId),
                    v.nextDueDate?.let { Formatters.date(it, locale) } ?: "—",
                )
            }
        }
        if (prophylaxis.upcoming.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.health_h4_upcoming_title),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(prophylaxis.upcoming, key = { "up-${it.id}" }) { v ->
                InfoRow(
                    code(v.animalId) + " · " + vaccineName(v.vaccineId),
                    v.nextDueDate?.let { Formatters.date(it, locale) } ?: "—",
                )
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

    if (showTreatmentSession) {
        HealthSessionDialog(
            lots = refs.lots,
            busy = session.busy,
            blockKey = session.block,
            costInvalid = session.costInvalid,
            currency = refs.currency,
            onDismiss = { showTreatmentSession = false; sessionViewModel.clearSession() },
            onSave = { lotId, form ->
                sessionViewModel.startTreatmentSession(lotId, state.insightTreatments, form)
            },
        )
    }
    if (showVaccinationSession) {
        VaccinationSessionDialog(
            lots = refs.lots,
            vaccines = state.vaccines,
            busy = session.busy,
            blockKey = session.block,
            onDismiss = { showVaccinationSession = false; sessionViewModel.clearSession() },
            onSave = { lotId, form ->
                sessionViewModel.startVaccinationSession(lotId, form)
            },
        )
    }
}