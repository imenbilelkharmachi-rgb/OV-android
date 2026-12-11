package com.ovigest.feature.genetics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import java.util.Locale

/**
 * Plan de lutte : périmètre (lot ou toutes les brebis, gestantes exclues par défaut),
 * capacité optionnelle par bélier, puis affectation gloutonne minimisant la consanguinité
 * attendue des produits. Résultat : couple brebis → bélier, F attendu, niveau de risque,
 * charge par bélier, brebis non affectées. La saisie réelle des saillies reste dans le
 * module Reproduction (garde-fous physiologiques) — aucune duplication fonctionnelle.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneticsPlanTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var lotPicker by remember { mutableStateOf(false) }
    var capacityText by remember(state.planCapacity) { mutableStateOf(state.planCapacity?.toString() ?: "") }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SectionTitle(stringResource(R.string.plan_scope))
            OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(DesignR.string.lot) + " : " +
                        (state.lots.firstOrNull { it.id == state.planLotId }?.name ?: stringResource(R.string.plan_all_ewes)),
                )
            }
            OutlinedTextField(
                value = capacityText,
                onValueChange = { text ->
                    capacityText = text
                    viewModel.setPlanCapacity(text.trim().toIntOrNull()?.takeIf { it >= 1 })
                },
                label = { Text(stringResource(R.string.plan_capacity)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = state.planExcludePregnant,
                    onCheckedChange = viewModel::setPlanExcludePregnant,
                )
                Text(stringResource(R.string.plan_exclude_pregnant), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                pluralStringResource(R.plurals.plan_scope_count, state.planEweCount, state.planEweCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = viewModel::requestPlan,
                enabled = state.planEweCount > 0 && state.sires.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.plan_compute)) }
            Text(
                stringResource(R.string.plan_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.planEweCount == 0) EmptyText(stringResource(R.string.plan_no_ewes))
            if (state.sires.isEmpty()) EmptyText(stringResource(R.string.plan_no_rams))
        }
        val plan = state.plan
        if (plan != null) {
            item {
                SectionTitle(stringResource(R.string.plan_result_title))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatCard(stringResource(R.string.plan_assigned), plan.entries.size.toString())
                    StatCard(stringResource(R.string.plan_mean_f), formatPercent(plan.averageOffspringInbreeding, locale))
                    StatCard(stringResource(R.string.plan_risky), (plan.moderateCount + plan.highCount).toString())
                    StatCard(stringResource(R.string.plan_unknown_count), plan.unknownCount.toString())
                }
            }
            items(plan.entries, key = { it.eweId }) { entry ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        state.codes[entry.eweId] ?: entry.eweId,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        state.codes[entry.sireId] ?: entry.sireId,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatPercent(entry.offspringInbreeding, locale), style = MaterialTheme.typography.bodyMedium)
                    RiskBadge(entry.level)
                }
            }
            if (plan.unassignedEweIds.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.plan_unassigned)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        plan.unassignedEweIds.forEach { id ->
                            AssistChip(onClick = {}, label = { Text(state.codes[id] ?: id) })
                        }
                    }
                }
            }
            if (plan.ramLoads.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.plan_ram_loads)) }
                items(plan.ramLoads, key = { it.first }) { (ramId, load) ->
                    InfoRow(state.codes[ramId] ?: ramId, load.toString())
                }
            }
        }
    }
    if (lotPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.lot),
            options = state.lots.map { it.id to it.name },
            selectedId = state.planLotId,
            onSelect = viewModel::selectPlanLot,
            onDismiss = { lotPicker = false },
        )
    }
}