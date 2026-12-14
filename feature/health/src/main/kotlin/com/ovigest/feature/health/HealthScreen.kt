@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.health

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.feature.health.R as HealthR
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/** Module Santé : soins + délais d'attente, vaccins + rappels, observations, coprologie, quarantaine. */
@Composable
fun HealthScreen(viewModel: HealthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(
                R.string.health_tab_treatments, R.string.health_tab_vaccines, R.string.health_tab_records,
                R.string.health_tab_coprology, R.string.health_tab_quarantine, HealthR.string.health_tab_insights,
            ).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (tab) {
            0 -> TreatmentsTab(state, viewModel)
            1 -> VaccinesTab(state, viewModel)
            2 -> RecordsTab(state, viewModel)
            3 -> CoprologyTab(state, viewModel)
            4 -> QuarantineTab(state, viewModel)
            5 -> HealthInsightsTab(state)
        }
    }
}

// ==================== Soins ====================

@Composable
private fun TreatmentsTab(state: HealthUiState, viewModel: HealthViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Treatment?>(null) }
    var deleting by remember { mutableStateOf<Treatment?>(null) }
    var creatingMed by remember { mutableStateOf(false) }
    var editingMed by remember { mutableStateOf<Medication?>(null) }
    var deletingMed by remember { mutableStateOf<Medication?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.treatment_add)) } }
        item { SectionTitle(stringResource(R.string.withdrawal_active_title)) }
        if (state.withdrawals.isEmpty()) item { EmptyText(stringResource(R.string.withdrawal_none)) }
        items(state.withdrawals, key = { "wd-${it.id}" }) { t ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("${state.codes[t.animalId] ?: "—"} · ${t.medicationName}", style = MaterialTheme.typography.titleMedium)
                    t.withdrawalMeatUntil?.let {
                        Text("${stringResource(R.string.withdrawal_meat)} ${Formatters.date(it, locale)}",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    t.withdrawalMilkUntil?.let {
                        Text("${stringResource(R.string.withdrawal_milk)} ${Formatters.date(it, locale)}",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.treatments)) }
        if (state.treatments.isEmpty()) item { EmptyText(stringResource(R.string.no_treatments)) }
        items(state.treatments, key = { "tr-${it.id}" }) { t ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("${state.codes[t.animalId] ?: "—"} · ${t.medicationName}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        Formatters.date(t.startDate, locale) +
                            (t.durationDays?.let { " · $it j" } ?: "") +
                            (t.route?.let { " · ${stringResource(administrationRouteLabel(it))}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    t.withdrawalMeatUntil?.let { InfoRow(stringResource(R.string.withdrawal_meat), Formatters.date(it, locale)) }
                    t.withdrawalMilkUntil?.let { InfoRow(stringResource(R.string.withdrawal_milk), Formatters.date(it, locale)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = t }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = t }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.medications_title))
            OutlinedButton(onClick = { creatingMed = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.medication_add)) }
            if (state.medications.isEmpty()) EmptyText(stringResource(R.string.medication_empty))
        }
        items(state.medications, key = { "med-${it.id}" }) { med ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(med.name, style = MaterialTheme.typography.titleMedium)
                    med.activeIngredient?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    med.defaultWithdrawalMeatDays?.let { InfoRow(stringResource(R.string.withdrawal_meat), "$it j") }
                    med.defaultWithdrawalMilkDays?.let { InfoRow(stringResource(R.string.withdrawal_milk), "$it j") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editingMed = med }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deletingMed = med }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        TreatmentDialog(
            state,
            existing = editing,
            onSave = viewModel::saveTreatment,
            onEdit = viewModel::editTreatment,
            onDismiss = { adding = false; editing = null },
        )
    }
    deleting?.let { t ->
        ConfirmDialog(stringResource(R.string.treatment_delete), stringResource(R.string.treatment_delete_message),
            { viewModel.deleteTreatment(t.id) }, { deleting = null })
    }
    if (creatingMed || editingMed != null) {
        MedicationDialog(editingMed, onSave = viewModel::saveMedication, onDismiss = { creatingMed = false; editingMed = null })
    }
    deletingMed?.let { med ->
        ConfirmDialog(stringResource(HealthR.string.medication_delete), stringResource(HealthR.string.medication_delete_message),
            { viewModel.deleteMedication(med.id) }, { deletingMed = null })
    }
}

@Composable
private fun TreatmentDialog(
    state: HealthUiState,
    existing: Treatment? = null,
    onSave: (String, String?, String, String, String, AdministrationRoute?, LocalDate, String, String, String, String, String) -> Unit,
    onEdit: ((Treatment, String, String?, String, String, String, AdministrationRoute?, LocalDate, String, String, String, String, String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(existing?.animalId) }
    var medicationId by remember { mutableStateOf<String?>(existing?.medicationId) }
    var name by remember { mutableStateOf(existing?.medicationName ?: "") }
    var dose by remember { mutableStateOf(existing?.doseAmount?.toString() ?: "") }
    var unit by remember { mutableStateOf(existing?.doseUnit ?: "") }
    var route by remember { mutableStateOf<AdministrationRoute?>(existing?.route) }
    var start by remember { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var duration by remember { mutableStateOf(existing?.durationDays?.toString() ?: "1") }
    var meat by remember { mutableStateOf(existing?.withdrawalMeatDays?.toString() ?: "") }
    var milk by remember { mutableStateOf(existing?.withdrawalMilkDays?.toString() ?: "") }
    var prescriber by remember { mutableStateOf(existing?.prescribedBy ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var picker by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.treatment_add else HealthR.string.treatment_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "animal" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "medication" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.treatment_medication) + " : " +
                        (state.medications.firstOrNull { it.id == medicationId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.treatment_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(dose, { dose = it }, label = { Text(stringResource(R.string.treatment_dose)) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(unit, { unit = it }, label = { Text(stringResource(R.string.treatment_unit)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text(stringResource(R.string.treatment_route), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(route == null, { route = null }, { Text(stringResource(R.string.choice_none)) })
                    AdministrationRoute.entries.forEach { r ->
                        FilterChip(route == r, { route = r }, { Text(stringResource(administrationRouteLabel(r))) })
                    }
                }
                DatePickerField(stringResource(R.string.treatment_start), start, { start = it }, allowFutureDates = false)
                OutlinedTextField(duration, { duration = it }, label = { Text(stringResource(R.string.treatment_duration)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(meat, { meat = it }, label = { Text(stringResource(R.string.treatment_withdrawal_meat_days)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(milk, { milk = it }, label = { Text(stringResource(R.string.treatment_withdrawal_milk_days)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(prescriber, { prescriber = it }, label = { Text(stringResource(R.string.treatment_prescriber)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.label_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val a = animalId
                    if (a != null) {
                        if (existing != null && onEdit != null) {
                            onEdit(existing, a, medicationId, name, dose, unit, route, start, duration, meat, milk, prescriber, notes)
                        } else {
                            onSave(a, medicationId, name, dose, unit, route, start, duration, meat, milk, prescriber, notes)
                        }
                    }
                    onDismiss()
                },
                enabled = animalId != null && name.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "animal" -> SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = null })
        "medication" -> SelectorDialog(
            stringResource(R.string.treatment_medication),
            state.medications.map { it.id to it.name }, medicationId, true,
            { id ->
                medicationId = id
                // Préremplissage depuis le catalogue : nom + délais par défaut (modifiables).
                state.medications.firstOrNull { it.id == id }?.let { med ->
                    name = med.name
                    meat = med.defaultWithdrawalMeatDays?.toString() ?: ""
                    milk = med.defaultWithdrawalMilkDays?.toString() ?: ""
                    if (unit.isBlank()) unit = med.unit.orEmpty()
                }
            },
            { picker = null },
        )
    }
}

@Composable
private fun MedicationDialog(
    medication: Medication?,
    onSave: (String?, String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(medication?.name ?: "") }
    var ingredient by remember { mutableStateOf(medication?.activeIngredient ?: "") }
    var unit by remember { mutableStateOf(medication?.unit ?: "") }
    var meat by remember { mutableStateOf(medication?.defaultWithdrawalMeatDays?.toString() ?: "") }
    var milk by remember { mutableStateOf(medication?.defaultWithdrawalMilkDays?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (medication == null) R.string.medication_add else R.string.medication_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.feed_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ingredient, { ingredient = it }, label = { Text(stringResource(R.string.medication_ingredient)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(unit, { unit = it }, label = { Text(stringResource(R.string.treatment_unit)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(meat, { meat = it }, label = { Text(stringResource(R.string.medication_default_meat)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(milk, { milk = it }, label = { Text(stringResource(R.string.medication_default_milk)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(medication?.id, name, ingredient, unit, meat, milk); onDismiss() }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ==================== Vaccins ====================

@Composable
private fun VaccinesTab(state: HealthUiState, viewModel: HealthViewModel) {
    var addingVaccination by remember { mutableStateOf(false) }
    var editingVaccination by remember { mutableStateOf<Vaccination?>(null) }
    var addingVaccine by remember { mutableStateOf(false) }
    var editingVaccine by remember { mutableStateOf<Vaccine?>(null) }
    var deleting by remember { mutableStateOf<Vaccination?>(null) }
    var deletingVaccine by remember { mutableStateOf<Vaccine?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = { addingVaccination = true }, enabled = state.vaccines.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.vaccination_add))
            }
            if (state.vaccines.isEmpty()) EmptyText(stringResource(R.string.vaccine_empty))
            SectionTitle(stringResource(R.string.vaccination_due_title))
        }
        if (state.vaccinationsDue.isEmpty()) item { EmptyText(stringResource(R.string.vaccination_due_empty)) }
        items(state.vaccinationsDue, key = { "due-${it.id}" }) { v ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(state.codes[v.animalId] ?: "—", style = MaterialTheme.typography.titleMedium)
                    Text(state.vaccines.firstOrNull { it.id == v.vaccineId }?.name ?: "—",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    v.nextDueDate?.let { InfoRow(stringResource(R.string.vaccination_next_due), Formatters.date(it, locale)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editingVaccination = v }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = v }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.vaccines_title))
            OutlinedButton(onClick = { addingVaccine = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.vaccine_add)) }
        }
        items(state.vaccines, key = { "vac-${it.id}" }) { vaccine ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(vaccine.name, style = MaterialTheme.typography.titleMedium)
                    Text(vaccine.disease, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    vaccine.revaccinationDays?.let { InfoRow(stringResource(R.string.vaccine_revaccination), it.toString()) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editingVaccine = vaccine }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deletingVaccine = vaccine }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (addingVaccination || editingVaccination != null) {
        VaccinationDialog(
            state,
            existing = editingVaccination,
            onSave = viewModel::addVaccination,
            onEdit = viewModel::editVaccination,
            onDismiss = { addingVaccination = false; editingVaccination = null },
        )
    }
    if (addingVaccine || editingVaccine != null) {
        VaccineDialog(
            existing = editingVaccine,
            onSave = viewModel::addVaccine,
            onEdit = viewModel::editVaccine,
            onDismiss = { addingVaccine = false; editingVaccine = null },
        )
    }
    deleting?.let { v ->
        ConfirmDialog(stringResource(R.string.vaccination_delete), stringResource(R.string.vaccination_delete_message),
            { viewModel.deleteVaccination(v.id) }, { deleting = null })
    }
    deletingVaccine?.let { vaccine ->
        ConfirmDialog(stringResource(HealthR.string.vaccine_delete), stringResource(HealthR.string.vaccine_delete_message),
            { viewModel.deleteVaccine(vaccine.id) }, { deletingVaccine = null })
    }
}

@Composable
private fun VaccinationDialog(
    state: HealthUiState,
    existing: Vaccination? = null,
    onSave: (String, String, LocalDate, String, LocalDate?, String) -> Unit,
    onEdit: ((Vaccination, String, String, LocalDate, String, LocalDate?, String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(existing?.animalId) }
    var vaccineId by remember { mutableStateOf<String?>(existing?.vaccineId) }
    var date by remember { mutableStateOf(existing?.vaccinationDate ?: LocalDate.now()) }
    var batch by remember { mutableStateOf(existing?.batchNumber ?: "") }
    var nextDue by remember { mutableStateOf<LocalDate?>(existing?.nextDueDate) }
    var administeredBy by remember { mutableStateOf(existing?.administeredBy ?: "") }
    var picker by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.vaccination_add else HealthR.string.vaccination_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "animal" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "vaccine" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.vaccination_vaccine) + " : " +
                        (state.vaccines.firstOrNull { it.id == vaccineId }?.name ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(batch, { batch = it }, label = { Text(stringResource(R.string.vaccination_batch)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DatePickerField(stringResource(R.string.vaccination_next_due), nextDue, { nextDue = it })
                if (nextDue != null) TextButton(onClick = { nextDue = null }) { Text(stringResource(R.string.choice_none)) }
                OutlinedTextField(administeredBy, { administeredBy = it }, label = { Text(stringResource(R.string.vaccination_administered_by)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val a = animalId; val v = vaccineId
                    if (a != null && v != null) {
                        if (existing != null && onEdit != null) onEdit(existing, a, v, date, batch, nextDue, administeredBy)
                        else onSave(a, v, date, batch, nextDue, administeredBy)
                    }
                    onDismiss()
                },
                enabled = animalId != null && vaccineId != null,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "animal" -> SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = null })
        "vaccine" -> SelectorDialog(stringResource(R.string.vaccination_vaccine), state.vaccines.map { it.id to it.name }, vaccineId, false, { id -> id?.let { vaccineId = it } }, { picker = null })
    }
}

@Composable
private fun VaccineDialog(
    existing: Vaccine? = null,
    onSave: (String, String, String) -> Unit,
    onEdit: ((Vaccine, String, String, String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var disease by remember { mutableStateOf(existing?.disease ?: "") }
    var revacc by remember { mutableStateOf(existing?.revaccinationDays?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.vaccine_add else HealthR.string.vaccine_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.vaccine_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(disease, { disease = it }, label = { Text(stringResource(R.string.vaccine_disease)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(revacc, { revacc = it }, label = { Text(stringResource(R.string.vaccine_revaccination)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (existing != null && onEdit != null) onEdit(existing, name, disease, revacc)
                    else onSave(name, disease, revacc)
                    onDismiss()
                },
                enabled = name.isNotBlank() && disease.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ==================== Observations ====================

@Composable
private fun RecordsTab(state: HealthUiState, viewModel: HealthViewModel) {
    var adding by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.record_add)) } }
        if (state.records.isEmpty()) item { EmptyText(stringResource(R.string.no_health)) }
        items(state.records, key = { it.id }) { record ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("${state.codes[record.animalId] ?: "—"} · ${stringResource(healthRecordTypeLabel(record.type))}",
                        style = MaterialTheme.typography.titleMedium)
                    Text(Formatters.date(record.recordDate, locale), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    record.diagnosis?.let { InfoRow(stringResource(R.string.record_diagnosis), it) }
                    if (record.symptoms.isNotEmpty()) InfoRow(stringResource(R.string.record_symptoms), record.symptoms.joinToString(", "))
                    record.veterinarian?.let { InfoRow(stringResource(R.string.record_vet), it) }
                }
            }
        }
    }
    if (adding) RecordDialog(state, onSave = viewModel::addRecord, onDismiss = { adding = false })
}

@Composable
private fun RecordDialog(
    state: HealthUiState,
    onSave: (String, LocalDate, HealthRecordType, String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var type by remember { mutableStateOf(HealthRecordType.OBSERVATION) }
    var symptoms by remember { mutableStateOf("") }
    var diagnosis by remember { mutableStateOf("") }
    var vet by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.record_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                Text(stringResource(R.string.record_type), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HealthRecordType.entries.forEach { t ->
                        FilterChip(type == t, { type = t }, { Text(stringResource(healthRecordTypeLabel(t))) })
                    }
                }
                OutlinedTextField(symptoms, { symptoms = it }, label = { Text(stringResource(R.string.record_symptoms)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(diagnosis, { diagnosis = it }, label = { Text(stringResource(R.string.record_diagnosis)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(vet, { vet = it }, label = { Text(stringResource(R.string.record_vet)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.label_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { animalId?.let { onSave(it, date, type, symptoms, diagnosis, vet, notes) }; onDismiss() },
                enabled = animalId != null,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (picker) SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = false })
}

// ==================== Coprologie ====================

@Composable
private fun CoprologyTab(state: HealthUiState, viewModel: HealthViewModel) {
    var adding by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.coprology_add)) } }
        if (state.coprology.isEmpty()) item { EmptyText(stringResource(R.string.coprology_empty)) }
        items(state.coprology, key = { it.id }) { test ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(state.codes[test.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.date(test.testDate, locale), style = MaterialTheme.typography.bodyMedium)
                    }
                    test.epg?.let { InfoRow(stringResource(R.string.coprology_epg), it.toString()) }
                    test.famachaScore?.let { InfoRow(stringResource(R.string.coprology_famacha), it.toString()) }
                    test.method?.let { InfoRow(stringResource(R.string.coprology_method), it) }
                }
            }
        }
    }
    if (adding) CoprologyDialog(state, onSave = viewModel::addCoprology, onDismiss = { adding = false })
}

@Composable
private fun CoprologyDialog(
    state: HealthUiState,
    onSave: (String, LocalDate, String, String, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var epg by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("") }
    var famacha by remember { mutableStateOf<Int?>(null) }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.coprology_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(epg, { epg = it }, label = { Text(stringResource(R.string.coprology_epg)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(method, { method = it }, label = { Text(stringResource(R.string.coprology_method)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.coprology_famacha), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(famacha == null, { famacha = null }, { Text(stringResource(R.string.choice_none)) })
                    (1..5).forEach { score ->
                        FilterChip(famacha == score, { famacha = score }, { Text(score.toString()) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { animalId?.let { onSave(it, date, epg, method, famacha) }; onDismiss() }, enabled = animalId != null) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (picker) SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = false })
}

// ==================== Quarantaine ====================

@Composable
private fun QuarantineTab(state: HealthUiState, viewModel: HealthViewModel) {
    var adding by remember { mutableStateOf(false) }
    var releasing by remember { mutableStateOf<Quarantine?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.quarantine_add)) } }
        if (state.quarantines.isEmpty()) item { EmptyText(stringResource(R.string.quarantine_empty)) }
        items(state.quarantines, key = { it.id }) { q ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(state.codes[q.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(quarantineStatusLabel(q.status))) })
                    }
                    Text(
                        Formatters.date(q.startDate, locale) +
                            (q.plannedEndDate?.let { " → ${Formatters.date(it, locale)}" } ?: "") +
                            (q.actualEndDate?.let { " (${Formatters.date(it, locale)})" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    q.reason?.let { InfoRow(stringResource(R.string.quarantine_reason), it) }
                    state.locations.firstOrNull { it.id == q.locationId }?.let { InfoRow(stringResource(R.string.location), it.name) }
                    if (q.status == QuarantineStatus.ACTIVE) {
                        TextButton(onClick = { releasing = q }) { Text(stringResource(R.string.quarantine_release)) }
                    }
                }
            }
        }
    }
    if (adding) QuarantineDialog(state, onSave = viewModel::addQuarantine, onDismiss = { adding = false })
    releasing?.let { q ->
        ConfirmDialog(stringResource(R.string.quarantine_release), stringResource(R.string.quarantine_release_message),
            { viewModel.releaseQuarantine(q) }, { releasing = null })
    }
}

@Composable
private fun QuarantineDialog(
    state: HealthUiState,
    onSave: (String, String?, LocalDate, LocalDate?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var locationId by remember { mutableStateOf<String?>(null) }
    var start by remember { mutableStateOf(LocalDate.now()) }
    var plannedEnd by remember { mutableStateOf<LocalDate?>(null) }
    var reason by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quarantine_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "animal" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "location" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.quarantine_location) + " : " +
                        (state.locations.firstOrNull { it.id == locationId }?.name ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.quarantine_start), start, { start = it }, allowFutureDates = false)
                DatePickerField(stringResource(R.string.quarantine_planned_end), plannedEnd, { plannedEnd = it })
                if (plannedEnd != null) TextButton(onClick = { plannedEnd = null }) { Text(stringResource(R.string.choice_none)) }
                OutlinedTextField(reason, { reason = it }, label = { Text(stringResource(R.string.quarantine_reason)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { animalId?.let { onSave(it, locationId, start, plannedEnd, reason) }; onDismiss() }, enabled = animalId != null) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "animal" -> SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = null })
        "location" -> SelectorDialog(stringResource(R.string.location), state.locations.map { it.id to it.name }, locationId, true, { locationId = it }, { picker = null })
    }
}