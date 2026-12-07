package com.ovigest.feature.reproduction

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

internal enum class ReproPicker { EWE, RAM, CAMPAIGN }

@Composable
internal fun phaseLabel(phase: EwePhaseUi): String = stringResource(
    when (phase) {
        EwePhaseUi.OPEN -> R.string.repro_phase_open
        EwePhaseUi.MATED -> R.string.repro_phase_mated
        EwePhaseUi.CHECK_OVERDUE -> R.string.repro_phase_overdue
        EwePhaseUi.PREGNANT -> R.string.repro_phase_pregnant
        EwePhaseUi.LAMBED -> R.string.repro_phase_lambed
        EwePhaseUi.RETURN_SUSPECTED -> R.string.repro_phase_return
    },
)

@Composable
internal fun phaseColor(phase: EwePhaseUi): Color = when (phase) {
    EwePhaseUi.OPEN -> MaterialTheme.colorScheme.onSurfaceVariant
    EwePhaseUi.MATED -> MaterialTheme.colorScheme.tertiary
    EwePhaseUi.CHECK_OVERDUE -> MaterialTheme.colorScheme.error
    EwePhaseUi.PREGNANT -> MaterialTheme.colorScheme.primary
    EwePhaseUi.LAMBED -> MaterialTheme.colorScheme.secondary
    EwePhaseUi.RETURN_SUSPECTED -> MaterialTheme.colorScheme.error
}

/** Barre de filtres partagée : période + brebis / bélier / campagne. */
@Composable
internal fun ReproFilterBar(
    state: ReproductionUiState,
    viewModel: ReproductionViewModel,
    onPicker: (ReproPicker) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                state.filter.period == ReproductionPeriod.ALL,
                { viewModel.setPeriod(ReproductionPeriod.ALL) },
                { Text(stringResource(R.string.repro_period_all)) },
            )
            FilterChip(
                state.filter.period == ReproductionPeriod.MONTH,
                { viewModel.setPeriod(ReproductionPeriod.MONTH) },
                { Text(stringResource(DesignR.string.period_month)) },
            )
            FilterChip(
                state.filter.period == ReproductionPeriod.DAYS30,
                { viewModel.setPeriod(ReproductionPeriod.DAYS30) },
                { Text(stringResource(DesignR.string.period_30d)) },
            )
            FilterChip(
                state.filter.period == ReproductionPeriod.YEAR,
                { viewModel.setPeriod(ReproductionPeriod.YEAR) },
                { Text(stringResource(DesignR.string.period_year)) },
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = { onPicker(ReproPicker.EWE) },
                label = {
                    Text(
                        stringResource(R.string.repro_filter_ewe) + " : " +
                            (state.codes[state.filter.eweId] ?: stringResource(DesignR.string.all)),
                    )
                },
            )
            AssistChip(
                onClick = { onPicker(ReproPicker.RAM) },
                label = {
                    Text(
                        stringResource(R.string.repro_filter_ram) + " : " +
                            (state.codes[state.filter.ramId] ?: stringResource(DesignR.string.all)),
                    )
                },
            )
            AssistChip(
                onClick = { onPicker(ReproPicker.CAMPAIGN) },
                label = {
                    Text(
                        stringResource(R.string.repro_filter_campaign) + " : " +
                            (state.campaigns.firstOrNull { it.id == state.filter.campaignId }?.name
                                ?: stringResource(DesignR.string.all)),
                    )
                },
            )
            if (state.filter.isActive) {
                TextButton(onClick = viewModel::clearFilters) {
                    Text(stringResource(DesignR.string.clear_filters))
                }
            }
        }
    }
}

/** Indicateurs de la période. Un dénominateur nul reste « — ». */
@Composable
internal fun ReproKpiCard(state: ReproductionUiState) {
    val kpis = state.kpis ?: return
    val range = state.kpiRange ?: return
    val locale = Locale.getDefault()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(
                    R.string.repro_kpi_title,
                    Formatters.date(range.first, locale),
                    Formatters.date(range.second, locale),
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            InfoRow(
                stringResource(R.string.repro_kpi_fertility),
                kpis.fertilityPercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
            )
            InfoRow(
                stringResource(DesignR.string.report_prolificacy),
                kpis.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
            )
            InfoRow(
                stringResource(R.string.repro_kpi_interval),
                kpis.meanLambingIntervalDays?.let {
                    stringResource(R.string.repro_days_short, it.toInt())
                } ?: "—",
            )
            InfoRow(
                stringResource(R.string.repro_kpi_nonreturn),
                kpis.nonReturnPercent?.let {
                    Formatters.number(it, locale, 1) + " % · " +
                        stringResource(R.string.repro_kpi_sample, kpis.nonReturnSample)
                } ?: "—",
            )
            InfoRow(stringResource(R.string.repro_kpi_exposed), kpis.exposedEwes.toString())
            InfoRow(stringResource(R.string.repro_kpi_lambed), kpis.lambedEwes.toString())
            InfoRow(stringResource(DesignR.string.kindling_born_alive), kpis.bornAlive.toString())
        }
    }
}

/** Répartition des statuts reproductifs du suivi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReproStatusChips(statuses: List<EweStatusUi>) {
    if (statuses.isEmpty()) {
        EmptyText(stringResource(R.string.repro_filtered_empty))
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EwePhaseUi.entries.forEach { phase ->
            val count = statuses.count { it.phase == phase }
            if (count > 0) {
                AssistChip(
                    onClick = {},
                    label = { Text("${phaseLabel(phase)} ($count)", color = phaseColor(phase)) },
                )
            }
        }
    }
}

/** Agenda unifié : agnelages, diagnostics à faire, chaleurs attendues. */
@Composable
internal fun ReproAgendaCard(
    agenda: List<ReproAgendaItem>,
    codes: Map<String, String>,
    today: LocalDate,
) {
    val locale = Locale.getDefault()
    if (agenda.isEmpty()) {
        EmptyText(stringResource(R.string.repro_agenda_empty))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        agenda.take(20).forEach { item ->
            val days = ChronoUnit.DAYS.between(today, item.date)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(96.dp)) {
                    Text(
                        Formatters.date(item.date, locale),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        when {
                            days < 0 -> stringResource(R.string.repro_overdue)
                            days == 0L -> stringResource(R.string.repro_today)
                            else -> stringResource(R.string.repro_days_short, days.toInt())
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (days < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(
                            when (item.kind) {
                                ReproAgendaKind.KINDLING -> R.string.repro_agenda_kindling
                                ReproAgendaKind.PREGNANCY_CHECK -> R.string.repro_agenda_check
                                ReproAgendaKind.HEAT -> R.string.repro_agenda_heat
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        (codes[item.eweId] ?: "—") +
                            if (item.kind == ReproAgendaKind.KINDLING) {
                                " · " + stringResource(
                                    if (item.confirmed) R.string.repro_confirmed else R.string.repro_estimated,
                                )
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (agenda.size > 20) {
            Text(
                "+${agenda.size - 20}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Avancement d'une campagne de lutte. */
@Composable
internal fun ReproCampaignProgress(progress: CampaignProgressUi, lotName: String?) {
    val locale = Locale.getDefault()
    Column {
        InfoRow(stringResource(R.string.repro_campaign_ewes), progress.eweCount?.toString() ?: "—")
        InfoRow(stringResource(R.string.repro_campaign_mated), progress.matedEwes.toString())
        InfoRow(stringResource(R.string.repro_campaign_confirmed), progress.confirmedEwes.toString())
        InfoRow(stringResource(R.string.repro_campaign_lambed), progress.lambedEwes.toString())
        InfoRow(
            stringResource(R.string.repro_campaign_window),
            if (progress.expectedFirst != null && progress.expectedLast != null) {
                Formatters.date(progress.expectedFirst, locale) + " → " +
                    Formatters.date(progress.expectedLast, locale)
            } else {
                "—"
            },
        )
        InfoRow(stringResource(DesignR.string.campaign_lot), lotName ?: stringResource(R.string.repro_campaign_no_lot))
        if (progress.partial) {
            Text(
                stringResource(R.string.repro_campaign_partial),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}