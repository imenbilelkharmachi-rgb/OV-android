package com.ovigest.feature.production

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import java.util.Locale

/**
 * LOT PILOTAGE LAITIER — onglet Performance : classement des brebis sur la période.
 *
 * 100 % données réelles : moyenne par jour DISTINCT enregistré (comparaison honnête même
 * avec des saisies partielles), part du total troupeau, médiane des brebis « fiables ».
 * La valorisation est un INDICATEUR (litres × prix moyen réalisé des livraisons de la
 * période) : aucune recette n'est créée ici, la comptabilité reste dans Economics.
 * Le repérage « faible production » est une aide à la décision (santé/alimentation à
 * vérifier avant toute réforme), jamais une réforme automatique. RTL natif.
 */
@Composable
internal fun ProductionPerformanceTab(state: ProductionUiState, viewModel: ProductionViewModel) {
    val locale = Locale.getDefault()
    val rows = state.performance
    val avgPrice = state.deliveryKpis?.averagePricePerLiter
    val median = ProductionAnalytics.qualifiedMedianAverage(rows)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.production_perf_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.production_perf_hint, ProductionAnalytics.PERFORMANCE_MIN_DAYS),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InfoRow(
                        stringResource(R.string.production_perf_ewes),
                        rows.size.takeIf { it > 0 }?.toString() ?: "—",
                    )
                    InfoRow(
                        stringResource(R.string.production_perf_qualified, ProductionAnalytics.PERFORMANCE_MIN_DAYS),
                        rows.count { it.qualified }.takeIf { it > 0 }?.toString() ?: "—",
                    )
                    InfoRow(
                        stringResource(R.string.production_perf_total),
                        rows.takeIf { it.isNotEmpty() }
                            ?.let { Formatters.number(it.sumOf { r -> r.totalLiters }, locale, 2) + " L" } ?: "—",
                    )
                    InfoRow(
                        stringResource(R.string.production_perf_median),
                        median?.let { Formatters.number(it, locale, 2) + " L" } ?: "—",
                    )
                }
            }
        }
        if (rows.isEmpty()) {
            item { EmptyText(stringResource(R.string.production_perf_empty)) }
        } else {
            item {
                SectionTitle(stringResource(R.string.production_perf_title))
                PerformanceTable(rows, state, avgPrice) { id -> viewModel.selectEwe(id) }
                if (avgPrice != null) {
                    Text(
                        stringResource(R.string.production_perf_value_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (state.lowProducerIds.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.production_perf_low_title))
                Text(
                    stringResource(R.string.production_perf_low_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(
                rows.filter { it.animalId in state.lowProducerIds },
                key = { "low-${it.animalId}" },
            ) { row ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(state.codes[row.animalId] ?: "—", style = MaterialTheme.typography.titleMedium)
                            Text(
                                Formatters.number(row.averagePerRecordedDayLiters, locale, 2) + " L/j · " +
                                    stringResource(R.string.production_days_short, row.recordedDays),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    stringResource(R.string.production_perf_low_badge),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                        )
                        TextButton(onClick = { viewModel.selectEwe(row.animalId) }) {
                            Text(stringResource(R.string.production_perf_follow))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerformanceTable(
    rows: List<EweMilkPerformance>,
    state: ProductionUiState,
    avgPrice: Double?,
    onSelect: (String) -> Unit,
) {
    val locale = Locale.getDefault()
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.production_perf_col_rank), Modifier.width(32.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_perf_col_ewe), Modifier.width(90.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_perf_col_total), Modifier.width(70.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_perf_col_days), Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_perf_col_avg), Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_perf_col_share), Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
            if (avgPrice != null) {
                Text(stringResource(R.string.production_perf_col_value), Modifier.width(100.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        rows.forEachIndexed { index, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(row.animalId) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text((index + 1).toString(), Modifier.width(32.dp), style = MaterialTheme.typography.bodyMedium)
                Text(
                    (state.codes[row.animalId] ?: "—") + if (row.animalId in state.lowProducerIds) " *" else "",
                    Modifier.width(90.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (row.animalId in state.lowProducerIds) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                )
                Text(Formatters.number(row.totalLiters, locale, 2), Modifier.width(70.dp), style = MaterialTheme.typography.bodyMedium)
                Text(row.recordedDays.toString(), Modifier.width(44.dp), style = MaterialTheme.typography.bodyMedium)
                Text(Formatters.number(row.averagePerRecordedDayLiters, locale, 2), Modifier.width(60.dp), style = MaterialTheme.typography.bodyMedium)
                Text(
                    row.sharePercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
                    Modifier.width(60.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (avgPrice != null) {
                    Text(
                        Formatters.money(row.totalLiters * avgPrice, state.currencyCode, locale),
                        Modifier.width(100.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}