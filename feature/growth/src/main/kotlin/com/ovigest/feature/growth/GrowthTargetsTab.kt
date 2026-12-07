package com.ovigest.feature.growth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.Sex
import java.util.Locale

/**
 * LOT G3 — gestion des objectifs : liste complète (indépendante de la sélection animal),
 * création avec sexe, édition, suppression logique confirmée. La garde doublon
 * (race/sexe/âge) est enforced par le repository et remontée via GrowthError.
 */
@Composable
internal fun GrowthTargetsTab(state: GrowthUiState, viewModel: GrowthViewModel) {
    val locale = Locale.getDefault()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GrowthTarget?>(null) }
    var deleting by remember { mutableStateOf<GrowthTarget?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.growth_add_target))
            }
            if (state.allTargets.isEmpty()) EmptyText(stringResource(DesignR.string.growth_targets_empty))
        }
        items(state.allTargets, key = { it.id }) { target ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${target.ageDays} j · " +
                                (state.breeds.firstOrNull { it.id == target.breedId }?.name
                                    ?: stringResource(DesignR.string.choice_all)) + " · " +
                                (target.sex?.let { stringResource(sexLabel(it)) }
                                    ?: stringResource(DesignR.string.choice_all)),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Formatters.number(target.targetWeightKg, locale, 1) + " kg",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    target.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = target }) { Text(stringResource(DesignR.string.edit)) }
                        TextButton(onClick = { deleting = target }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        val existing = editing
        TargetDialog(
            existing = existing,
            breeds = state.breeds.map { it.id to it.name },
            onSave = { age, weight, breedId, sex ->
                if (existing == null) viewModel.addTarget(age, weight, breedId, sex)
                else viewModel.saveTarget(existing, age, weight, breedId, sex)
            },
            onDismiss = { creating = false; editing = null },
        )
    }
    deleting?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.growth_target_delete),
            message = stringResource(
                R.string.growth_target_delete_message,
                target.ageDays,
                Formatters.number(target.targetWeightKg, locale, 1),
            ),
            onConfirm = { viewModel.deleteTarget(target.id) },
            onDismiss = { deleting = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetDialog(
    existing: GrowthTarget?,
    breeds: List<Pair<String, String>>,
    onSave: (String, String, String?, Sex?) -> Unit,
    onDismiss: () -> Unit,
) {
    var age by remember { mutableStateOf(existing?.ageDays?.toString() ?: "") }
    var weight by remember { mutableStateOf(existing?.targetWeightKg?.toString() ?: "") }
    var breedId by remember { mutableStateOf(existing?.breedId) }
    var sex by remember { mutableStateOf(existing?.sex) }
    var breedPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (existing == null) DesignR.string.growth_add_target else R.string.growth_target_edit))
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    age, { age = it },
                    label = { Text(stringResource(DesignR.string.target_age)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    weight, { weight = it },
                    label = { Text(stringResource(DesignR.string.target_weight)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { breedPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.target_breed) + " : " +
                            (breeds.firstOrNull { it.first == breedId }?.second
                                ?: stringResource(DesignR.string.choice_all)),
                    )
                }
                Text(stringResource(DesignR.string.sex), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(sex == null, { sex = null }, { Text(stringResource(DesignR.string.choice_all)) })
                    FilterChip(sex == Sex.FEMALE, { sex = Sex.FEMALE }, { Text(stringResource(sexLabel(Sex.FEMALE))) })
                    FilterChip(sex == Sex.MALE, { sex = Sex.MALE }, { Text(stringResource(sexLabel(Sex.MALE))) })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(age, weight, breedId, sex); onDismiss() },
                enabled = age.isNotBlank() && weight.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (breedPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.target_breed),
            options = breeds,
            selectedId = breedId,
            allowNone = true,
            onSelect = { breedId = it },
            onDismiss = { breedPicker = false },
        )
    }
}