package com.ovigest.feature.flock

import android.widget.Toast
import androidx.annotation.StringRes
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
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.lotPurposeLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.*
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.feature.flock.R as FlockR
import java.time.LocalDate
import java.util.Locale

/**
 * LOT PAYSAGE — listes du cheptel en grille adaptative (GridCells.Adaptive) :
 * 1 colonne en téléphone portrait (rendu historique STRICTEMENT identique),
 * 2 à 3 colonnes en paysage / tablette selon la largeur réellement disponible.
 * Recherche, filtres, dialogues, NFC et navigation : comportement inchangé.
 *
 * LOT CHEPTEL+ : synthèse d'effectifs, tri, filtre par classe d'âge, âge sur les
 * cartes, occupation des lots (effectif / capacité / surcharge) et accès direct
 * « Voir les animaux » d'un lot. Aucun composant générique dupliqué.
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
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(FlockR.string.flock_tab_exits)) })
            }
            when (tab) {
                0 -> AnimalListContent(state, viewModel, onAnimalClick, onOpenFilters = { showFilters = true })
                1 -> LotsContent(
                    state = state,
                    viewModel = viewModel,
                    onShowAnimals = { lotId ->
                        viewModel.setLot(lotId)
                        tab = 0
                    },
                )
                else -> FlockExitsTab()
            }
        }
    }
    if (showFilters) FiltersDialog(state, viewModel) { showFilters = false }
}

@StringRes
private fun sortLabel(sort: FlockSort): Int = when (sort) {
    FlockSort.CODE -> FlockR.string.flock_sort_code
    FlockSort.YOUNGEST -> FlockR.string.flock_sort_youngest
    FlockSort.OLDEST -> FlockR.string.flock_sort_oldest
    FlockSort.RECENT -> FlockR.string.flock_sort_recent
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
    var showSort by remember { mutableStateOf(false) }
    var showAge by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val today = LocalDate.now()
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
        if (!state.loading) {
            Text(
                stringResource(
                    FlockR.string.flock_summary_counts,
                    state.summary.total, state.summary.alive, state.summary.females, state.summary.males,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = onOpenFilters, label = { Text(stringResource(R.string.filters)) })
            AssistChip(onClick = { showSort = true }, label = { Text(stringResource(FlockR.string.flock_sort) + ": " + stringResource(sortLabel(state.sort))) })
            AssistChip(
                onClick = { showAge = true },
                label = { Text(state.ageClass?.let { stringResource(ageClassShortLabel(it)) } ?: stringResource(FlockR.string.flock_filter_age)) },
            )
            AssistChip(onClick = { showNfcScan = true }, label = { Text(stringResource(R.string.interop_nfc_scan)) })
            FilterChip(state.filter.sex == Sex.FEMALE, { viewModel.setSex(if (state.filter.sex == Sex.FEMALE) null else Sex.FEMALE) }, { Text(stringResource(R.string.sex_female)) })
            FilterChip(state.filter.sex == Sex.MALE, { viewModel.setSex(if (state.filter.sex == Sex.MALE) null else Sex.MALE) }, { Text(stringResource(R.string.sex_male)) })
            FilterChip(state.filter.lifeStatus == LifeStatus.ALIVE, { viewModel.setLifeStatus(if (state.filter.lifeStatus == LifeStatus.ALIVE) null else LifeStatus.ALIVE) }, { Text(stringResource(R.string.status_alive)) })
            if (state.filter.breedId != null || state.filter.lotId != null || state.filter.category != null || state.ageClass != null) {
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
                            val ageClass = FlockMetrics.ageClass(animal.birthDate, today)
                            Text(
                                text = listOfNotNull(
                                    ageLabel(animal.birthDate, today),
                                    ageClass?.let { stringResource(ageClassShortLabel(it)) },
                                    state.lots.firstOrNull { it.id == animal.lotId }?.name,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // Dégagement du FAB (pleine largeur de grille, toutes configurations).
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(88.dp)) }
            }
        }
        if (showSort) {
            SelectorDialog(
                stringResource(FlockR.string.flock_sort),
                FlockSort.entries.map { it.name to stringResource(sortLabel(it)) },
                state.sort.name,
                false,
                { name -> name?.let { viewModel.setSort(FlockSort.valueOf(it)) } },
                { showSort = false },
            )
        }
        if (showAge) {
            SelectorDialog(
                stringResource(FlockR.string.flock_filter_age),
                AgeClass.entries.map { it.name to stringResource(ageClassLabel(it)) },
                state.ageClass?.name,
                true,
                { name -> viewModel.setAgeClass(name?.let(AgeClass::valueOf)) },
                { showAge = false },
            )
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
private fun LotsContent(
    state: FlockListUiState,
    viewModel: FlockListViewModel,
    onShowAnimals: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<Lot?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Lot?>(null) }
    val locale = Locale.getDefault()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_lot)) }
        if (state.unassignedAlive > 0) {
            Text(
                stringResource(FlockR.string.flock_unassigned, state.unassignedAlive),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        if (state.lots.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { EmptyText(stringResource(R.string.empty_lots)) }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(state.lotOccupancies, key = { it.lot.id }) { occupancy ->
                    val lot = occupancy.lot
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(lot.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(lotPurposeLabel(lot.purpose)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val capacity = lot.capacity
                            Text(
                                text = if (capacity != null && capacity > 0) {
                                    stringResource(
                                        FlockR.string.flock_lot_occupancy_capacity,
                                        occupancy.alive, capacity,
                                        Formatters.number(occupancy.occupancyPercent ?: 0.0, locale, 0),
                                    )
                                } else {
                                    stringResource(FlockR.string.flock_lot_occupancy_no_capacity, occupancy.alive)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            occupancy.occupancyPercent?.let { percent ->
                                LinearProgressIndicator(
                                    progress = { (percent / 100.0).coerceIn(0.0, 1.0).toFloat() },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    color = when {
                                        occupancy.overCapacity -> MaterialTheme.colorScheme.error
                                        occupancy.nearCapacity -> MaterialTheme.colorScheme.tertiary
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                            if (occupancy.overCapacity) {
                                Text(stringResource(FlockR.string.flock_lot_over), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            } else if (occupancy.nearCapacity) {
                                Text(stringResource(FlockR.string.flock_lot_near), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { onShowAnimals(lot.id) }) { Text(stringResource(FlockR.string.flock_lot_view_animals)) }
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
    val capacityValid = AnimalFormRules.isCapacityValid(capacity)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (lot == null) R.string.add_lot else R.string.edit_lot)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.lot_name)) }, singleLine = true)
                OutlinedTextField(
                    capacity, { capacity = it },
                    label = { Text(stringResource(R.string.capacity)) },
                    singleLine = true,
                    isError = !capacityValid,
                    supportingText = if (!capacityValid) {
                        { Text(stringResource(FlockR.string.flock_error_capacity)) }
                    } else null,
                )
                Text(stringResource(R.string.purpose), style = MaterialTheme.typography.bodyMedium)
                Column {
                    LotPurpose.entries.forEach { p ->
                        FilterChip(purpose == p, { purpose = p }, { Text(stringResource(lotPurposeLabel(p))) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(lot?.id, name, purpose, capacity.trim().toIntOrNull()); onDismiss() },
                enabled = name.isNotBlank() && capacityValid,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}