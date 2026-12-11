package com.ovigest.feature.flock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import com.ovigest.feature.flock.R as FlockR
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * LOT CHEPTEL+ : options catégorie/physiologie filtrées par sexe (règles pures
 * AnimalFormRules), aperçu d'âge sous la date de naissance. Tout le reste
 * (sélecteurs, DatePicker sans dates futures, erreurs, sauvegarde) est inchangé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimalEditScreen(onDone: () -> Unit, viewModel: AnimalEditViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var picker by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(if (state.id == null) R.string.add_animal else R.string.edit_animal), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(state.internalCode, { v -> viewModel.update { it.copy(internalCode = v) } }, label = { Text(stringResource(R.string.internal_code)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.earTag, { v -> viewModel.update { it.copy(earTag = v) } }, label = { Text(stringResource(R.string.ear_tag)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.rfid, { v -> viewModel.update { it.copy(rfid = v) } }, label = { Text(stringResource(R.string.rfid)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.qr, { v -> viewModel.update { it.copy(qr = v) } }, label = { Text(stringResource(R.string.qr_code)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SelectorButton(stringResource(R.string.breed), state.breeds.firstOrNull { it.id == state.breedId }?.name) { picker = "breed" }
        SelectorButton(stringResource(R.string.birth_date), state.birthDate?.toString()) { showDatePicker = true }
        state.birthDate?.let { birth ->
            Text(
                stringResource(FlockR.string.flock_age) + " : " + ageLabel(birth, LocalDate.now()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(state.birthWeight, { v -> viewModel.update { it.copy(birthWeight = v) } }, label = { Text(stringResource(R.string.birth_weight)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.sex), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sex.entries.forEach { s -> FilterChip(state.sex == s, { viewModel.update { it.copy(sex = s) } }, { Text(stringResource(sexLabel(s))) }) }
        }
        SelectorButton(stringResource(R.string.category), stringResource(categoryLabel(state.category))) { picker = "category" }
        SelectorButton(stringResource(R.string.physio), stringResource(physioLabel(state.physio))) { picker = "physio" }
        SelectorButton(stringResource(R.string.life_status), stringResource(lifeStatusLabel(state.lifeStatus))) { picker = "life" }
        SelectorButton(stringResource(R.string.mother), state.mothers.firstOrNull { it.id == state.motherId }?.internalCode) { picker = "mother" }
        SelectorButton(stringResource(R.string.father), state.fathers.firstOrNull { it.id == state.fatherId }?.internalCode) { picker = "father" }
        SelectorButton(stringResource(R.string.lot), state.lots.firstOrNull { it.id == state.lotId }?.name) { picker = "lot" }
        SelectorButton(stringResource(R.string.location), state.locations.firstOrNull { it.id == state.locationId }?.name) { picker = "location" }
        OutlinedTextField(state.notes, { v -> viewModel.update { it.copy(notes = v) } }, label = { Text(stringResource(R.string.notes)) }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        ErrorText(state.errorKey)
        Button(onClick = viewModel::save, enabled = !state.saving && state.internalCode.isNotBlank(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(stringResource(if (state.saving) R.string.saving else R.string.save))
        }
        Spacer(Modifier.height(24.dp))
    }
    if (showDatePicker) {
        // Créé à l'ouverture : préselectionne la date existante et interdit les dates futures.
        val todayMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = state.birthDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
                ?: todayMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        viewModel.update { it.copy(birthDate = date) }
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state = dateState) }
    }
    when (picker) {
        "breed" -> SelectorDialog(stringResource(R.string.breed), state.breeds.map { it.id to it.name }, state.breedId, true, { id -> viewModel.update { it.copy(breedId = id) } }, { picker = null })
        "category" -> SelectorDialog(stringResource(R.string.category), AnimalFormRules.categoriesFor(state.sex).map { it.name to stringResource(categoryLabel(it)) }, state.category.name, false, { name -> name?.let { n -> viewModel.update { it.copy(category = AnimalCategory.valueOf(n)) } } }, { picker = null })
        "physio" -> SelectorDialog(stringResource(R.string.physio), AnimalFormRules.physioStatusesFor(state.sex).map { it.name to stringResource(physioLabel(it)) }, state.physio.name, false, { name -> name?.let { n -> viewModel.update { it.copy(physio = PhysiologicalStatus.valueOf(n)) } } }, { picker = null })
        "life" -> SelectorDialog(stringResource(R.string.life_status), LifeStatus.entries.map { it.name to stringResource(lifeStatusLabel(it)) }, state.lifeStatus.name, false, { name -> name?.let { n -> viewModel.update { it.copy(lifeStatus = LifeStatus.valueOf(n)) } } }, { picker = null })
        "mother" -> SelectorDialog(stringResource(R.string.mother), state.mothers.map { it.id to it.internalCode }, state.motherId, true, { id -> viewModel.update { it.copy(motherId = id) } }, { picker = null })
        "father" -> SelectorDialog(stringResource(R.string.father), state.fathers.map { it.id to it.internalCode }, state.fatherId, true, { id -> viewModel.update { it.copy(fatherId = id) } }, { picker = null })
        "lot" -> SelectorDialog(stringResource(R.string.lot), state.lots.map { it.id to it.name }, state.lotId, true, { id -> viewModel.update { it.copy(lotId = id) } }, { picker = null })
        "location" -> SelectorDialog(stringResource(R.string.location), state.locations.map { it.id to it.name }, state.locationId, true, { id -> viewModel.update { it.copy(locationId = id) } }, { picker = null })
    }
}

@Composable
private fun SelectorButton(label: String, value: String?, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text("$label : ${value ?: stringResource(R.string.none)}")
    }
}