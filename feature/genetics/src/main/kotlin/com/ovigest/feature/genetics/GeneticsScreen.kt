package com.ovigest.feature.genetics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.domain.model.Breed
import kotlinx.coroutines.delay

/**
 * Module Génétique (LOT GÉNÉTIQUE 2) — cinq onglets :
 * Races (CRUD + effectifs + notes), Pedigree (arbre interactif + complétude),
 * Accouplement (évaluation du couple + classement des béliers), Troupeau (synthèse
 * génétique + audit d'intégrité), Plan de lutte (affectation brebis → béliers).
 * Toutes les fonctionnalités LOT 1 sont conservées ; aucun calcul lourd sur le thread UI.
 */
@Composable
fun GeneticsScreen(viewModel: GeneticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(
                DesignR.string.genetics_tab_breeds,
                DesignR.string.genetics_tab_pedigree,
                DesignR.string.genetics_tab_risk,
                R.string.genetics_tab_herd,
                R.string.genetics_tab_plan,
            ).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (tab) {
            0 -> BreedsTab(state, viewModel)
            1 -> GeneticsPedigreeTab(state, viewModel)
            2 -> GeneticsMatingTab(state, viewModel)
            3 -> GeneticsHerdTab(state, onOpenPedigree = { id -> viewModel.selectAnimal(id); tab = 1 })
            4 -> GeneticsPlanTab(state, viewModel)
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
                Text(stringResource(DesignR.string.breed_add))
            }
        }
        if (state.breeds.isEmpty()) item { EmptyText(stringResource(DesignR.string.breed_empty)) }
        items(state.breeds, key = { it.id }) { breed ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(breed.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (breed.isPreloaded) {
                            AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.breed_preloaded)) })
                        }
                    }
                    breed.origin?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    InfoRow(stringResource(DesignR.string.breed_gestation), breed.gestationLengthDays.toString())
                    val count = state.breedAnimalCounts[breed.id] ?: 0
                    AssistChip(
                        onClick = {},
                        label = { Text(pluralStringResource(R.plurals.breed_animal_count, count, count)) },
                    )
                    breed.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = breed }) { Text(stringResource(DesignR.string.edit)) }
                        TextButton(onClick = { deleting = breed }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        BreedDialog(
            breed = editing,
            onSave = { id, name, origin, gestation, notes -> viewModel.saveBreed(id, name, origin, gestation, notes) },
            onDismiss = { creating = false; editing = null },
        )
    }
    deleting?.let { breed ->
        ConfirmDialog(
            stringResource(DesignR.string.breed_delete),
            stringResource(DesignR.string.breed_delete_message, breed.name),
            { viewModel.deleteBreed(breed.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun BreedDialog(breed: Breed?, onSave: (String?, String, String, Int, String?) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(breed?.name ?: "") }
    var origin by remember { mutableStateOf(breed?.origin ?: "") }
    var gestation by remember { mutableStateOf(breed?.gestationLengthDays?.toString() ?: "150") }
    var notes by remember { mutableStateOf(breed?.notes ?: "") }
    val gestationValue = gestation.trim().toIntOrNull()
    // Validation locale alignée sur la garde du repository (120..180) : pas d'aller-retour d'erreur.
    val gestationValid = gestationValue != null && gestationValue in 120..180
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (breed == null) DesignR.string.breed_add else DesignR.string.breed_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(DesignR.string.breed_name)) }, singleLine = true)
                OutlinedTextField(origin, { origin = it }, label = { Text(stringResource(DesignR.string.breed_origin)) }, singleLine = true)
                OutlinedTextField(
                    gestation, { gestation = it },
                    label = { Text(stringResource(DesignR.string.breed_gestation)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(stringResource(R.string.breed_gestation_hint)) },
                    isError = gestation.isNotBlank() && !gestationValid,
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.breed_notes)) })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { gestationValue?.let { onSave(breed?.id, name, origin, it, notes) }; onDismiss() },
                enabled = name.isNotBlank() && gestationValid,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}