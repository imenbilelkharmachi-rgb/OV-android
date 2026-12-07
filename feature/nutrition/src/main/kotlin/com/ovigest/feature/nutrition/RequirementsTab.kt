@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.UndefinedReason
import com.ovigest.core.zootech.ZootechResult
import java.util.Locale

/**
 * Calculateur de besoins journaliers (modèle SIMPLIFIÉ, résultat ESTIMATED).
 * Préremplissage possible depuis un animal (dernière pesée + statut physiologique).
 */
@Composable
internal fun RequirementsTab(viewModel: NutritionViewModel) {
    val requirements by viewModel.requirements.collectAsStateWithLifecycle()
    val moduleState by viewModel.state.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    val form = requirements.form
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(stringResource(R.string.needs_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.needs_disclaimer),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.needs_prefill))
            }
            OutlinedTextField(
                form.weightText, { v -> viewModel.updateForm { it.copy(weightText = v) } },
                label = { Text(stringResource(R.string.needs_weight)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.sex), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Sex.entries.forEach { s ->
                    FilterChip(form.sex == s, { viewModel.updateForm { it.copy(sex = s) } }, { Text(stringResource(sexLabel(s))) })
                }
            }
            Text(stringResource(R.string.needs_status), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhysiologicalStatus.entries.forEach { s ->
                    FilterChip(form.status == s, { viewModel.updateForm { it.copy(status = s) } }, { Text(stringResource(physioLabel(s))) })
                }
            }
            ToggleRow(stringResource(R.string.needs_late_gestation), form.lateGestation) { v -> viewModel.updateForm { it.copy(lateGestation = v) } }
            OutlinedTextField(
                form.litterText, { v -> viewModel.updateForm { it.copy(litterText = v) } },
                label = { Text(stringResource(R.string.needs_litter)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                form.milkText, { v -> viewModel.updateForm { it.copy(milkText = v) } },
                label = { Text(stringResource(R.string.needs_milk)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                form.gainText, { v -> viewModel.updateForm { it.copy(gainText = v) } },
                label = { Text(stringResource(R.string.needs_gain)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            ToggleRow(stringResource(R.string.needs_flushing), form.flushing) { v -> viewModel.updateForm { it.copy(flushing = v) } }
            ToggleRow(stringResource(R.string.needs_ram_season), form.ramSeason) { v -> viewModel.updateForm { it.copy(ramSeason = v) } }
        }
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    when (val result = requirements.result) {
                        is ZootechResult.Estimated -> {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.estimated_badge)) })
                            InfoRow(stringResource(R.string.needs_dm), Formatters.number(result.value.dryMatterIntakeKg, locale, 2))
                            InfoRow(stringResource(R.string.needs_me), Formatters.number(result.value.energyMeMjPerDay, locale, 1))
                            InfoRow(stringResource(R.string.needs_cp), Formatters.number(result.value.crudeProteinGPerDay, locale, 0))
                            InfoRow(stringResource(R.string.needs_ca), Formatters.number(result.value.calciumGPerDay, locale, 1))
                            InfoRow(stringResource(R.string.needs_p), Formatters.number(result.value.phosphorusGPerDay, locale, 1))
                        }
                        is ZootechResult.Undefined -> EmptyText(stringResource(undefinedReasonLabel(result.reason)))
                        else -> EmptyText(stringResource(R.string.calc_insufficient_data))
                    }
                }
            }
        }
    }
    if (picker) {
        SelectorDialog(
            title = stringResource(R.string.needs_prefill),
            options = moduleState.animals,
            selectedId = null,
            allowNone = true,
            onSelect = { id -> id?.let(viewModel::prefillFromAnimal) },
            onDismiss = { picker = false },
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun undefinedReasonLabel(reason: UndefinedReason): Int = when (reason) {
    UndefinedReason.INVALID_INPUT -> R.string.calc_invalid_input
    UndefinedReason.INSUFFICIENT_DATA -> R.string.calc_insufficient_data
    UndefinedReason.ZERO_DENOMINATOR -> R.string.calc_zero_denominator
    UndefinedReason.NEGATIVE_TIME_INTERVAL -> R.string.calc_negative_interval
}