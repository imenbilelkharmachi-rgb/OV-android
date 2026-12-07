package com.ovigest.feature.genetics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.RiskLevel
import com.ovigest.core.zootech.RiskReason
import com.ovigest.core.zootech.ZootechResult
import kotlinx.coroutines.delay
import java.util.Locale

/** Module Génétique : races (CRUD), pedigree 3 générations, consanguinité, risque d'accouplement. */
@Composable
fun GeneticsScreen(viewModel: GeneticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(R.string.genetics_tab_breeds, R.string.genetics_tab_pedigree, R.string.genetics_tab_risk)
                .forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
                }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (tab) {
            0 -> BreedsTab(state, viewModel)
            1 -> PedigreeTab(state, viewModel)
            2 -> RiskTab(state, viewModel)
        }
    }
}

// ---- Races ----

@Composable
private fun BreedsTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Breed?>(null) }
    var deleting by remember { mutableStateOf<Breed?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.breed_add))
            }
        }
        if (state.breeds.isEmpty()) item { EmptyText(stringResource(R.string.breed_empty)) }
        items(state.breeds, key = { it.id }) { breed ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(breed.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (breed.isPreloaded) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.breed_preloaded)) })
                        }
                    }
                    breed.origin?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    InfoRow(stringResource(R.string.breed_gestation), breed.gestationLengthDays.toString())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = breed }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = breed }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        BreedDialog(
            breed = editing,
            onSave = { id, name, origin, gestation -> viewModel.saveBreed(id, name, origin, gestation) },
            onDismiss = { creating = false; editing = null },
        )
    }
    deleting?.let { breed ->
        ConfirmDialog(
            stringResource(R.string.breed_delete),
            stringResource(R.string.breed_delete_message, breed.name),
            { viewModel.deleteBreed(breed.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun BreedDialog(breed: Breed?, onSave: (String?, String, String, Int) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(breed?.name ?: "") }
    var origin by remember { mutableStateOf(breed?.origin ?: "") }
    var gestation by remember { mutableStateOf(breed?.gestationLengthDays?.toString() ?: "150") }
    val gestationValue = gestation.trim().toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (breed == null) R.string.breed_add else R.string.breed_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.breed_name)) }, singleLine = true)
                OutlinedTextField(origin, { origin = it }, label = { Text(stringResource(R.string.breed_origin)) }, singleLine = true)
                OutlinedTextField(
                    gestation, { gestation = it },
                    label = { Text(stringResource(R.string.breed_gestation)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { gestationValue?.let { onSave(breed?.id, name, origin, it) }; onDismiss() },
                enabled = name.isNotBlank() && gestationValue != null,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---- Pedigree ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PedigreeTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var picker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pedigree_animal) + " : " + (state.codes[state.selectedAnimalId] ?: stringResource(R.string.none)))
            }
            val selected = state.selectedAnimalId
            if (selected == null) {
                EmptyText(stringResource(R.string.pedigree_empty))
            } else {
                val coefficient = remember(selected, state.pedigree) {
                    GeneticsMetrics.inbreedingCoefficient(selected, state.pedigree)
                }
                InfoRow(
                    stringResource(R.string.pedigree_inbreeding),
                    when (coefficient) {
                        is ZootechResult.Calculated -> Formatters.number(coefficient.value * 100.0, locale, 2) + " %"
                        else -> "—"
                    },
                )
                fun node(id: String?): PedigreeAnimal? = id?.let { state.pedigree[it] }
                val sire = node(selected)?.sireId
                val dam = node(selected)?.damId
                SectionTitle(stringResource(R.string.pedigree_parents))
                InfoRow(stringResource(R.string.risk_sire), state.codes[sire])
                InfoRow(stringResource(R.string.risk_dam), state.codes[dam])
                // Ordre : grands-parents paternels (père, mère) puis maternels (père, mère).
                val grandparents = listOf(node(sire)?.sireId, node(sire)?.damId, node(dam)?.sireId, node(dam)?.damId)
                SectionTitle(stringResource(R.string.pedigree_grandparents))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    grandparents.forEach { id -> AssistChip(onClick = {}, label = { Text(state.codes[id] ?: "—") }) }
                }
                val great = grandparents.flatMap { id -> listOf(node(id)?.sireId, node(id)?.damId) }
                SectionTitle(stringResource(R.string.pedigree_great))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    great.forEach { id -> AssistChip(onClick = {}, label = { Text(state.codes[id] ?: "—") }) }
                }
            }
        }
    }
    if (picker) {
        SelectorDialog(
            title = stringResource(R.string.pedigree_animal),
            options = state.codes.entries.map { it.key to it.value },
            selectedId = state.selectedAnimalId,
            onSelect = viewModel::selectAnimal,
            onDismiss = { picker = false },
        )
    }
}

// ---- Risque d'accouplement ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RiskTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var sirePicker by remember { mutableStateOf(false) }
    var damPicker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = { sirePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.risk_sire) + " : " + (state.codes[state.sireId] ?: stringResource(R.string.none)))
            }
            OutlinedButton(onClick = { damPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.risk_dam) + " : " + (state.codes[state.damId] ?: stringResource(R.string.none)))
            }
            Button(
                onClick = viewModel::assess,
                enabled = state.sireId != null && state.damId != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.risk_assess)) }
        }
        state.assessment?.let { assessment ->
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val (levelRes, levelColor) = when (assessment.level) {
                            RiskLevel.LOW -> R.string.risk_low to MaterialTheme.colorScheme.primary
                            RiskLevel.MODERATE -> R.string.risk_moderate to MaterialTheme.colorScheme.tertiary
                            RiskLevel.HIGH -> R.string.risk_high to MaterialTheme.colorScheme.error
                            RiskLevel.UNKNOWN -> R.string.risk_unknown to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(stringResource(levelRes), style = MaterialTheme.typography.titleLarge, color = levelColor)
                        InfoRow(
                            stringResource(R.string.risk_offspring),
                            assessment.offspringInbreedingCoefficient?.let { Formatters.number(it * 100.0, locale, 2) + " %" } ?: "—",
                        )
                        if (assessment.reasons.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                assessment.reasons.forEach { reason ->
                                    AssistChip(onClick = {}, label = { Text(stringResource(riskReasonLabel(reason))) })
                                }
                            }
                        }
                        if (assessment.commonAncestors.isNotEmpty()) {
                            SectionTitle(stringResource(R.string.risk_common))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                assessment.commonAncestors.forEach { id ->
                                    AssistChip(onClick = {}, label = { Text(state.codes[id] ?: id) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (sirePicker) {
        SelectorDialog(stringResource(R.string.risk_sire), state.sires, state.sireId, true, viewModel::selectSire) { sirePicker = false }
    }
    if (damPicker) {
        SelectorDialog(stringResource(R.string.risk_dam), state.dams, state.damId, true, viewModel::selectDam) { damPicker = false }
    }
}

private fun riskReasonLabel(reason: RiskReason): Int = when (reason) {
    RiskReason.PARENT_OFFSPRING -> R.string.reason_parent_offspring
    RiskReason.FULL_SIBS -> R.string.reason_full_sibs
    RiskReason.HALF_SIBS -> R.string.reason_half_sibs
    RiskReason.ELEVATED_INBREEDING -> R.string.reason_elevated
    RiskReason.UNKNOWN_PEDIGREE -> R.string.reason_unknown
}