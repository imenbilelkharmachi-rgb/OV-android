package com.ovigest.feature.reproduction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import java.util.Locale

/**
 * LOT R4 — UI du pilotage : onglet Béliers (audit de fertilité), bilan de campagne,
 * carte des diagnostics à rappeler, bouton de rappel dédupliqué. Aucun calcul ici :
 * tout provient de l'état `pilot` (moteur pur ReproductionPerformance, hors thread UI).
 */

/** Clé unique d'un rappel actif (même convention que ReproductionViewModel.reminderKeys). */
internal fun reproReminderKey(sourceType: String, sourceId: String): String = "$sourceType:$sourceId"

/** Message utilisateur du module (null = clé inconnue, jamais de texte inventé). */
@Composable
internal fun reproMessageOrNull(key: String): String? = when (key) {
    "repro_reminder_created" -> stringResource(R.string.repro_reminder_created)
    else -> null
}

/** Bouton de création de rappel ; remplacé par un chip « Rappel actif » si dédupliqué. */
@Composable
internal fun ReproReminderButton(active: Boolean, label: String, onClick: () -> Unit) {
    if (active) {
        AssistChip(onClick = {}, label = { Text(stringResource(R.string.repro_reminder_active)) })
    } else {
        TextButton(onClick = onClick) { Text(label) }
    }
}

// ==================== Onglet Béliers ====================

@Composable
internal fun RamsTab(pilot: ReproPilotUiState, viewModel: ReproductionViewModel) {
    val locale = Locale.getDefault()
    var campaignPicker by remember { mutableStateOf(false) }
    val selectedName = pilot.campaigns.firstOrNull { it.id == pilot.campaignId }?.name
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = { campaignPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.repro_rams_pick_campaign) + " : " +
                        (selectedName ?: stringResource(R.string.repro_rams_scope_all)),
                )
            }
            if (pilot.from != null && pilot.to != null) {
                Text(
                    stringResource(
                        R.string.repro_rams_window,
                        Formatters.date(pilot.from, locale),
                        Formatters.date(pilot.to, locale),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                stringResource(R.string.repro_rams_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (pilot.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        val audit = pilot.audit
        if (!pilot.loading && (audit == null || audit.rams.isEmpty())) {
            item { EmptyText(stringResource(R.string.repro_rams_empty)) }
        }
        if (audit != null && audit.ambiguousKindlings > 0) {
            item {
                Text(
                    stringResource(R.string.repro_ram_ambiguous, audit.ambiguousKindlings),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        if (audit != null) {
            items(audit.rams, key = { it.ramId }) { ram ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Text(
                                pilot.codes[ram.ramId] ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (ram.review) {
                                AssistChip(
                                    onClick = {},
                                    label = {
                                        Text(
                                            stringResource(R.string.repro_ram_review),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                )
                            }
                        }
                        if (!ram.alive) {
                            Text(
                                stringResource(R.string.repro_ram_not_alive),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        InfoRow(stringResource(R.string.repro_ram_served), ram.servedEwes.toString())
                        InfoRow(stringResource(R.string.repro_ram_matings), ram.matingCount.toString())
                        InfoRow(
                            stringResource(R.string.repro_ram_last),
                            ram.lastMatingDate?.let { Formatters.date(it, locale) },
                        )
                        InfoRow(
                            stringResource(R.string.repro_ram_confirmed),
                            "${ram.confirmedEwes} / ${ram.checkedEwes}" +
                                (ram.confirmedPercent?.let {
                                    " · " + Formatters.number(it, locale, 1) + " %"
                                } ?: ""),
                        )
                        InfoRow(stringResource(R.string.repro_ram_mature), ram.matureEwes.toString())
                        InfoRow(
                            stringResource(R.string.repro_ram_fertility),
                            ram.fertilityPercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
                        )
                        InfoRow(stringResource(R.string.repro_ram_lambed), ram.lambedEwes.toString())
                        InfoRow(stringResource(R.string.repro_ram_born), ram.bornAlive.toString())
                        InfoRow(stringResource(R.string.repro_ram_stillborn), ram.stillborn.toString())
                        InfoRow(
                            stringResource(R.string.repro_ram_prolificacy),
                            ram.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
                        )
                        InfoRow(
                            stringResource(R.string.repro_ram_nonreturn),
                            ram.nonReturnPercent?.let {
                                Formatters.number(it, locale, 1) + " % · " +
                                    stringResource(R.string.repro_kpi_sample, ram.nonReturnSample)
                            } ?: "—",
                        )
                        ram.reviewReasons.forEach { reason ->
                            Text(
                                stringResource(
                                    when (reason) {
                                        ReproductionPerformance.RamReviewReason.LOW_FERTILITY -> R.string.repro_ram_review_fertility
                                        ReproductionPerformance.RamReviewReason.LOW_NON_RETURN -> R.string.repro_ram_review_nonreturn
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
    if (campaignPicker) {
        SelectorDialog(
            stringResource(R.string.repro_rams_pick_campaign),
            pilot.campaigns.map { it.id to it.name },
            pilot.campaignId,
            true,
            viewModel::setPilotCampaign,
        ) { campaignPicker = false }
    }
}

// ==================== Bilan de campagne (onglet Campagnes) ====================

@Composable
internal fun ReproCampaignReportCard(report: ReproductionPerformance.CampaignReport) {
    val locale = Locale.getDefault()
    SectionTitle(stringResource(R.string.repro_report_title))
    InfoRow(
        stringResource(R.string.repro_report_fertility),
        report.fertilityPercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
    )
    InfoRow(stringResource(R.string.repro_report_born), report.bornAlive.toString())
    InfoRow(stringResource(R.string.repro_report_stillborn), report.stillborn.toString())
    InfoRow(
        stringResource(R.string.repro_report_prolificacy),
        report.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
    )
    InfoRow(
        stringResource(R.string.repro_report_actual_window),
        if (report.firstKindling != null && report.lastKindling != null) {
            Formatters.date(report.firstKindling, locale) + " → " + Formatters.date(report.lastKindling, locale)
        } else {
            "—"
        },
    )
    SectionTitle(stringResource(R.string.repro_report_waves))
    if (report.waves.isEmpty()) {
        EmptyText(stringResource(R.string.repro_report_waves_empty))
    } else {
        report.waves.forEach { wave ->
            Text(
                stringResource(
                    R.string.repro_report_wave_row,
                    Formatters.date(wave.weekStart, locale),
                    wave.expected,
                    wave.confirmed,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

// ==================== Diagnostics à rappeler (onglet Synthèse) ====================

@Composable
internal fun ReproCheckRemindersCard(
    state: ReproductionUiState,
    pilot: ReproPilotUiState,
    viewModel: ReproductionViewModel,
) {
    val locale = Locale.getDefault()
    val pending = state.statuses
        .filter {
            (it.phase == EwePhaseUi.MATED || it.phase == EwePhaseUi.CHECK_OVERDUE) && it.checkDueDate != null
        }
        .sortedBy { it.checkDueDate }
        .take(10)
    SectionTitle(stringResource(R.string.repro_reminders_title))
    if (pending.isEmpty()) {
        EmptyText(stringResource(R.string.repro_reminders_empty))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        pending.forEach { status ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(state.codes[status.eweId] ?: "—", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        Formatters.date(status.checkDueDate!!, locale),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ReproReminderButton(
                    active = reproReminderKey(ReproductionViewModel.SOURCE_REPRO_CHECK, status.eweId) in pilot.reminderKeys,
                    label = stringResource(R.string.repro_reminder_create),
                ) { viewModel.createCheckReminder(status) }
            }
        }
    }
}