package com.ovigest.feature.flock

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.lotPurposeLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.*

/**
 * LOT PAYSAGE — listes du cheptel en grille adaptative (GridCells.Adaptive) :
 * 1 colonne en téléphone portrait (rendu historique STRICTEMENT identique),
 * 2 à 3 colonnes en paysage / tablette selon la largeur réellement disponible.
 * Recherche, filtres, dialogues, NFC et navigation : comportement inchangé.
 */
@Composable
fun FlockListScreen(
    onAnimalClick: (String) -> Unit,
    onAddAnimal: () -> Unit,
    viewModel: FlockListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var showFilters by remember { mutableStateOf(false) }
    Scaffold(
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(onClick = onAddAnimal, icon = { Icon(Icons.Filled.Add, null) }, text = { Text(stringResource(R.string.add_animal)) })
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_animals)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_lots)) })
            }
            if (tab == 0) {
                AnimalListContent(state, viewModel, onAnimalClick, onOpenFilters = { showFilters = true })
            } else {
                LotsContent(state.lots, viewModel)
            }
        }
    }
    if (showFilters) FiltersDialog(state, viewModel) { showFilters = false }
}

@Composable
private fun AnimalListContent(
    state: FlockListUiState,
    viewModel: FlockListViewModel,
    onAnimalClick: (String) -> Unit,
    onOpenFilters: () -> Unit,
) {
    var search by remember(state.filter.search) { mutableStateOf(state.filter.search ?: "") }
    var showNfcScan by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val badgeNotFoundMsg = stringResource(R.string.interop_badge_not_found)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it; viewModel.setSearch(it) },
            label = { Text(stringResource(R.string.search_animal)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = onOpenFilters, label = { Text(stringResource(R.string.filters)) })
            AssistChip(onClick = { showNfcScan = true }, label = { Text(stringResource(R.string.interop_nfc_scan)) })
            FilterChip(state.filter.sex == Sex.FEMALE, { viewModel.setSex(if (state.filter.sex == Sex.FEMALE) null else Sex.FEMALE) }, { Text(stringResource(R.string.sex_female)) })
            FilterChip(state.filter.sex == Sex.MALE, { viewModel.setSex(if (state.filter.sex == Sex.MALE) null else Sex.MALE) }, { Text(stringResource(R.string.sex_male)) })
            FilterChip(state.filter.lifeStatus == LifeStatus.ALIVE, { viewModel.setLifeStatus(if (state.filter.lifeStatus == LifeStatus.ALIVE) null else LifeStatus.ALIVE) }, { Text(stringResource(R.string.status_alive)) })
            if (state.filter.breedId != null || state.filter.lotId != null || state.filter.category != null) {
                AssistChip(onClick = viewModel::clearFilters, label = { Text(stringResource(R.string.clear_filters)) })
            }
        }
        when {
            state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            state.animals.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { EmptyText(stringResource(R.string.empty_animals)) }
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(state.animals, key = { it.id }) { animal ->
                    ElevatedCard(Modifier.fillMaxWidth().clickable { onAnimalClick(animal.id) }) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(animal.internalCode, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                LifeStatusBadge(animal.lifeStatus)
                            }
                            val breedName = state.breeds.firstOrNull { it.id == animal.breedId }?.name
                            Text(
                                text = listOfNotNull(
                                    animal.earTag?.let { "${stringResource(R.string.ear_tag)}: $it" },
                                    breedName,
                                    stringResource(sexLabel(animal.sex)),
                                    stringResource(categoryLabel(animal.category)),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // Dégagement du FAB (pleine largeur de grille, toutes configurations).
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(88.dp)) }
            }
        }
        if (showNfcScan) {
            NfcReadDialog(
                onUid = { uid ->
                    showNfcScan = false
                    viewModel.findByBadge(
                        uid,
                        onFound = onAnimalClick,
                        onNotFound = {
                            viewModel.setSearch(uid)
                            Toast.makeText(context, badgeNotFoundMsg, Toast.LENGTH_SHORT).show()
                        },
                    )
                },
                onDismiss = { showNfcScan = false },
            )
        }
    }
}

@Composable
private fun FiltersDialog(state: FlockListUiState, viewModel: FlockListViewModel, onDismiss: () -> Unit) {
    var breedPicker by remember { mutableStateOf(false) }
    var lotPicker by remember { mutableStateOf(false) }
    var categoryPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filters)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { breedPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.breed) + ": " + (state.breeds.firstOrNull { it.id == state.filter.breedId }?.name ?: stringResource(R.string.all)))
                }
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.lot) + ": " + (state.lots.firstOrNull { it.id == state.filter.lotId }?.name ?: stringResource(R.string.all)))
                }
                OutlinedButton(onClick = { categoryPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.category) + ": " + (state.filter.category?.let { stringResource(categoryLabel(it)) } ?: stringResource(R.string.all)))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = { TextButton(onClick = { viewModel.clearFilters(); onDismiss() }) { Text(stringResource(R.string.clear_filters)) } },
    )
    if (breedPicker) SelectorDialog(stringResource(R.string.breed), state.breeds.map { it.id to it.name }, state.filter.breedId, true, { viewModel.setBreed(it) }, { breedPicker = false })
    if (lotPicker) SelectorDialog(stringResource(R.string.lot), state.lots.map { it.id to it.name }, state.filter.lotId, true, { viewModel.setLot(it) }, { lotPicker = false })
    if (categoryPicker) SelectorDialog(stringResource(R.string.category), AnimalCategory.entries.map { it.name to stringResource(categoryLabel(it)) }, state.filter.category?.name, true, { name -> viewModel.setCategory(name?.let(AnimalCategory::valueOf)) }, { categoryPicker = false })
}

@Composable
private fun LotsContent(lots: List<Lot>, viewModel: FlockListViewModel) {
    var editing by remember { mutableStateOf<Lot?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Lot?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_lot)) }
        if (lots.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { EmptyText(stringResource(R.string.empty_lots)) }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(lots, key = { it.id }) { lot ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(lot.name, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(lotPurposeLabel(lot.purpose)) + (lot.capacity?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { editing = lot }) { Text(stringResource(R.string.edit)) }
                                TextButton(onClick = { deleting = lot }) { Text(stringResource(R.string.delete)) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        LotDialog(lot = editing, onSave = { id, name, purpose, capacity -> viewModel.saveLot(id, name, purpose, capacity) }, onDismiss = { creating = false; editing = null })
    }
    deleting?.let { lot ->
        ConfirmDialog(stringResource(R.string.delete_lot), stringResource(R.string.delete_lot_message, lot.name), { viewModel.deleteLot(lot.id) }, { deleting = null })
    }
}

@Composable
private fun LotDialog(lot: Lot?, onSave: (String?, String, LotPurpose, Int?) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(lot?.name ?: "") }
    var purpose by remember { mutableStateOf(lot?.purpose ?: LotPurpose.MIXED) }
    var capacity by remember { mutableStateOf(lot?.capacity?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (lot == null) R.string.add_lot else R.string.edit_lot)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.lot_name)) }, singleLine = true)
                OutlinedTextField(capacity, { capacity = it }, label = { Text(stringResource(R.string.capacity)) }, singleLine = true)
                Text(stringResource(R.string.purpose), style = MaterialTheme.typography.bodyMedium)
                Column {
                    LotPurpose.entries.forEach { p ->
                        FilterChip(purpose == p, { purpose = p }, { Text(stringResource(lotPurposeLabel(p))) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(lot?.id, name, purpose, capacity.toIntOrNull()); onDismiss() }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}