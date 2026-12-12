@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.infrastructure

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import com.ovigest.feature.infrastructure.InfrastructureAnalytics.MaintenanceUrgency
import com.ovigest.feature.infrastructure.R as IR
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * Module Infrastructure : emplacements (CRUD + occupation), équipements (CRUD + coûts +
 * recherche), maintenance planifiée (urgence, report, annulation, prochaine intervention).
 */
@Composable
fun InfrastructureScreen(viewModel: InfrastructureViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(R.string.infra_tab_locations, R.string.infra_tab_equipment, R.string.infra_tab_maintenance)
                .forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
                }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (tab) {
            0 -> LocationsTab(state, viewModel)
            1 -> EquipmentTab(state, viewModel)
            2 -> MaintenanceTab(state, viewModel)
        }
    }
}

// ==================== Emplacements ====================

@Composable
private fun LocationsTab(state: InfrastructureUiState, viewModel: InfrastructureViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FarmLocation?>(null) }
    var deleting by remember { mutableStateOf<FarmLocation?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SectionTitle(stringResource(IR.string.infra_overview_title))
                    InfoRow(stringResource(IR.string.infra_housed), "${state.overview.housedAnimals} / ${state.overview.aliveAnimals}")
                    InfoRow(stringResource(IR.string.infra_unassigned), state.overview.unassignedAnimals.toString())
                    InfoRow(stringResource(IR.string.infra_over_capacity_locations), state.overview.overCapacityLocations.toString())
                }
            }
        }
        item { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.location_add)) } }
        if (state.locations.isEmpty()) item { EmptyText(stringResource(R.string.location_empty)) }
        items(state.occupancies, key = { it.location.id }) { occupancy ->
            val location = occupancy.location
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(location.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(locationKindLabel(location.kind))) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (occupancy.overCapacity) {
                            AssistChip(onClick = {}, label = { Text(stringResource(IR.string.infra_over_capacity), color = MaterialTheme.colorScheme.error) })
                        } else if (occupancy.nearCapacity) {
                            AssistChip(onClick = {}, label = { Text(stringResource(IR.string.infra_near_capacity)) })
                        }
                    }
                    if (occupancy.capacity != null) {
                        InfoRow(stringResource(IR.string.infra_occupancy), "${occupancy.totalAlive} / ${occupancy.capacity}")
                        occupancy.occupancyPercent?.let { percent ->
                            LinearProgressIndicator(
                                progress = { (percent / 100.0).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                color = if (occupancy.overCapacity) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                            InfoRow(stringResource(IR.string.infra_load_percent), Formatters.number(percent, locale, 0) + " %")
                        }
                        occupancy.freePlaces?.let { InfoRow(stringResource(IR.string.infra_free_places), it.toString()) }
                    } else {
                        InfoRow(stringResource(IR.string.infra_occupancy), "${occupancy.totalAlive} " + stringResource(IR.string.infra_heads))
                    }
                    InfoRow(stringResource(IR.string.infra_location_direct), occupancy.directAlive.toString())
                    InfoRow(stringResource(IR.string.infra_location_via_lots), occupancy.viaLotAlive.toString())
                    location.capacity?.let { InfoRow(stringResource(R.string.capacity), it.toString()) }
                    state.locations.firstOrNull { it.id == location.parentId }?.let {
                        InfoRow(stringResource(R.string.location_parent), it.name)
                    }
                    if (occupancy.lots.isNotEmpty()) {
                        InfoRow(stringResource(IR.string.infra_lots_here), occupancy.lots.joinToString(", ") { it.name })
                    }
                    InfoRow(stringResource(IR.string.infra_equipment_count), occupancy.equipmentCount.toString())
                    if (occupancy.plannedTasks > 0) {
                        InfoRow(
                            stringResource(IR.string.infra_planned_tasks),
                            occupancy.plannedTasks.toString() +
                                if (occupancy.overdueTasks > 0) " · " + stringResource(IR.string.infra_overdue) + " : " + occupancy.overdueTasks else "",
                        )
                    }
                    location.notes?.let { InfoRow(stringResource(R.string.notes), it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = location }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = location }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        LocationDialog(editing, state.locations,
            onSave = { id, name, kind, parent, capacity, notes -> viewModel.saveLocation(id, name, kind, parent, capacity, notes) },
            onDismiss = { creating = false; editing = null })
    }
    deleting?.let { location ->
        ConfirmDialog(stringResource(R.string.location_delete), stringResource(R.string.location_delete_message, location.name),
            { viewModel.deleteLocation(location.id) }, { deleting = null })
    }
}

@Composable
private fun LocationDialog(
    location: FarmLocation?,
    locations: List<FarmLocation>,
    onSave: (String?, String, LocationKind, String?, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(location?.name ?: "") }
    var kind by remember { mutableStateOf(location?.kind ?: LocationKind.PEN) }
    var parentId by remember { mutableStateOf(location?.parentId) }
    var capacity by remember { mutableStateOf(location?.capacity?.toString() ?: "") }
    var notes by remember { mutableStateOf(location?.notes ?: "") }
    var parentPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (location == null) R.string.location_add else R.string.location_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.location_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.location_kind), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocationKind.entries.forEach { k ->
                        FilterChip(kind == k, { kind = k }, { Text(stringResource(locationKindLabel(k))) })
                    }
                }
                OutlinedButton(onClick = { parentPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.location_parent) + " : " +
                        (locations.firstOrNull { it.id == parentId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedTextField(
                    capacity, { capacity = it }, label = { Text(stringResource(R.string.capacity)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(location?.id, name, kind, parentId, capacity, notes); onDismiss() }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (parentPicker) {
        SelectorDialog(stringResource(R.string.location_parent),
            locations.filter { it.id != location?.id }.map { it.id to it.name },
            parentId, true, { parentId = it }, { parentPicker = false })
    }
}

// ==================== Équipements ====================

@Composable
private fun EquipmentTab(state: InfrastructureUiState, viewModel: InfrastructureViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Equipment?>(null) }
    var deleting by remember { mutableStateOf<Equipment?>(null) }
    var history by remember { mutableStateOf<Equipment?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedTextField(
                value = state.equipmentQuery, onValueChange = viewModel::setEquipmentQuery,
                label = { Text(stringResource(IR.string.infra_search_equipment)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.equipmentKindFilter == null, { viewModel.setEquipmentKindFilter(null) }, { Text(stringResource(R.string.all)) })
                EquipmentKind.entries.forEach { k ->
                    FilterChip(state.equipmentKindFilter == k, { viewModel.setEquipmentKindFilter(k) }, { Text(stringResource(equipmentKindLabel(k))) })
                }
            }
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.equipment_add)) }
        }
        if (state.equipment.isEmpty()) item { EmptyText(stringResource(R.string.equipment_empty)) }
        items(state.equipment, key = { it.id }) { equipment ->
            val summary = state.equipmentSummaries[equipment.id]
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(equipment.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(equipmentKindLabel(equipment.kind))) })
                    }
                    state.locations.firstOrNull { it.id == equipment.locationId }?.let {
                        InfoRow(stringResource(R.string.location), it.name)
                    }
                    equipment.serialNumber?.let { InfoRow(stringResource(R.string.equipment_serial), it) }
                    equipment.purchaseDate?.let { InfoRow(stringResource(R.string.equipment_purchase_date), Formatters.date(it, locale)) }
                    equipment.purchaseCost?.let {
                        InfoRow(stringResource(R.string.equipment_purchase_cost), Formatters.money(it, state.currencyCode, locale))
                    }
                    summary?.let { s ->
                        InfoRow(stringResource(IR.string.infra_maintenance_cost), Formatters.money(s.maintenanceCost, state.currencyCode, locale))
                        s.totalCost?.let { InfoRow(stringResource(IR.string.infra_total_cost), Formatters.money(it, state.currencyCode, locale)) }
                        s.lastDoneDate?.let { InfoRow(stringResource(IR.string.infra_last_maintenance), Formatters.date(it, locale)) }
                        s.nextDueDate?.let { due ->
                            InfoRow(stringResource(IR.string.infra_next_due), Formatters.date(due, locale))
                            if (due.isBefore(state.today)) {
                                Text(stringResource(IR.string.infra_overdue), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    equipment.notes?.let { InfoRow(stringResource(R.string.notes), it) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { history = equipment }) { Text(stringResource(IR.string.infra_equipment_history)) }
                        TextButton(onClick = { editing = equipment }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = equipment }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        EquipmentDialog(editing, state.locations,
            onSave = { id, name, kind, locationId, serial, date, cost, notes -> viewModel.saveEquipment(id, name, kind, locationId, serial, date, cost, notes) },
            onDismiss = { creating = false; editing = null })
    }
    history?.let { equipment ->
        EquipmentHistoryDialog(equipment, state, onDismiss = { history = null })
    }
    deleting?.let { equipment ->
        ConfirmDialog(stringResource(R.string.equipment_delete), stringResource(R.string.equipment_delete_message, equipment.name),
            { viewModel.deleteEquipment(equipment.id) }, { deleting = null })
    }
}

@Composable
private fun EquipmentDialog(
    equipment: Equipment?,
    locations: List<FarmLocation>,
    onSave: (String?, String, EquipmentKind, String?, String, LocalDate?, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(equipment?.name ?: "") }
    var kind by remember { mutableStateOf(equipment?.kind ?: EquipmentKind.OTHER) }
    var locationId by remember { mutableStateOf(equipment?.locationId) }
    var serial by remember { mutableStateOf(equipment?.serialNumber ?: "") }
    var purchaseDate by remember { mutableStateOf(equipment?.purchaseDate) }
    var cost by remember { mutableStateOf(equipment?.purchaseCost?.toString() ?: "") }
    var notes by remember { mutableStateOf(equipment?.notes ?: "") }
    var locationPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (equipment == null) R.string.equipment_add else R.string.equipment_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.equipment_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.equipment_kind), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EquipmentKind.entries.forEach { k ->
                        FilterChip(kind == k, { kind = k }, { Text(stringResource(equipmentKindLabel(k))) })
                    }
                }
                OutlinedButton(onClick = { locationPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.location) + " : " +
                        (locations.firstOrNull { it.id == locationId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedTextField(serial, { serial = it }, label = { Text(stringResource(R.string.equipment_serial)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DatePickerField(stringResource(R.string.equipment_purchase_date), purchaseDate, { purchaseDate = it }, allowFutureDates = false)
                if (purchaseDate != null) TextButton(onClick = { purchaseDate = null }) { Text(stringResource(R.string.choice_none)) }
                OutlinedTextField(
                    cost, { cost = it }, label = { Text(stringResource(R.string.equipment_purchase_cost)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(equipment?.id, name, kind, locationId, serial, purchaseDate, cost, notes); onDismiss() }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (locationPicker) {
        SelectorDialog(stringResource(R.string.location), locations.map { it.id to it.name }, locationId, true, { locationId = it }, { locationPicker = false })
    }
}

@Composable
private fun EquipmentHistoryDialog(equipment: Equipment, state: InfrastructureUiState, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    val tasks = InfrastructureAnalytics.tasksForEquipment(equipment.id, state.allTasks)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(IR.string.infra_equipment_history) + " · " + equipment.name) },
        text = {
            if (tasks.isEmpty()) {
                EmptyText(stringResource(IR.string.infra_equipment_history_empty))
            } else {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(tasks, key = { it.id }) { task ->
                        val date = task.completedDate ?: task.dueDate
                        InfoRow(
                            Formatters.date(date, locale) + " · " + stringResource(maintenanceStatusLabel(task.status)) + " · " + task.title,
                            task.cost?.let { Formatters.money(it, state.currencyCode, locale) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

// ==================== Maintenance ====================

@Composable
private fun MaintenanceTab(state: InfrastructureUiState, viewModel: InfrastructureViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MaintenanceTask?>(null) }
    var completing by remember { mutableStateOf<MaintenanceTask?>(null) }
    var cancelling by remember { mutableStateOf<MaintenanceTask?>(null) }
    var deleting by remember { mutableStateOf<MaintenanceTask?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SectionTitle(stringResource(R.string.infra_tab_maintenance))
                    InfoRow(stringResource(IR.string.infra_planned_tasks), state.overview.plannedTasks.toString())
                    InfoRow(stringResource(IR.string.infra_overdue), state.overview.overdueTasks.toString())
                    InfoRow(stringResource(IR.string.infra_due_soon), state.overview.dueSoonTasks.toString())
                    InfoRow(stringResource(IR.string.infra_total_maintenance_cost), Formatters.money(state.overview.maintenanceCostTotal, state.currencyCode, locale))
                }
            }
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.task_add)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.statusFilter == null && state.urgencyFilter == null,
                    { viewModel.setStatusFilter(null); viewModel.setUrgencyFilter(null) }, { Text(stringResource(R.string.all)) })
                FilterChip(state.statusFilter == MaintenanceStatus.PLANNED,
                    { viewModel.setStatusFilter(MaintenanceStatus.PLANNED) }, { Text(stringResource(R.string.status_planned)) })
                FilterChip(state.urgencyFilter == MaintenanceUrgency.OVERDUE,
                    { viewModel.setUrgencyFilter(MaintenanceUrgency.OVERDUE) }, { Text(stringResource(IR.string.infra_overdue)) })
                FilterChip(state.urgencyFilter == MaintenanceUrgency.DUE_SOON,
                    { viewModel.setUrgencyFilter(MaintenanceUrgency.DUE_SOON) }, { Text(stringResource(IR.string.infra_due_soon)) })
                FilterChip(state.statusFilter == MaintenanceStatus.DONE,
                    { viewModel.setStatusFilter(MaintenanceStatus.DONE) }, { Text(stringResource(R.string.status_done)) })
                FilterChip(state.statusFilter == MaintenanceStatus.CANCELLED,
                    { viewModel.setStatusFilter(MaintenanceStatus.CANCELLED) }, { Text(stringResource(R.string.status_cancelled)) })
            }
        }
        if (state.tasks.isEmpty()) item { EmptyText(stringResource(R.string.task_empty)) }
        items(state.tasks, key = { it.id }) { task ->
            val taskUrgency = InfrastructureAnalytics.urgencyOf(task, state.today)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(task.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(maintenanceStatusLabel(task.status))) })
                    }
                    InfoRow(stringResource(R.string.task_due), Formatters.date(task.dueDate, locale))
                    when (taskUrgency) {
                        MaintenanceUrgency.OVERDUE -> Text(
                            stringResource(IR.string.infra_days_late, InfrastructureAnalytics.daysLate(task, state.today)),
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        )
                        MaintenanceUrgency.DUE_TODAY -> Text(stringResource(IR.string.infra_due_today), style = MaterialTheme.typography.bodyMedium)
                        MaintenanceUrgency.DUE_SOON -> Text(
                            stringResource(IR.string.infra_days_left, InfrastructureAnalytics.daysLeft(task, state.today)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        else -> {}
                    }
                    state.equipment.firstOrNull { it.id == task.equipmentId }?.let {
                        InfoRow(stringResource(R.string.infra_tab_equipment), it.name)
                    }
                    state.locations.firstOrNull { it.id == task.locationId }?.let {
                        InfoRow(stringResource(R.string.location), it.name)
                    }
                    task.notes?.let { InfoRow(stringResource(R.string.notes), it) }
                    task.completedDate?.let {
                        InfoRow(stringResource(R.string.task_done_on), Formatters.date(it, locale) +
                            (task.cost?.let { c -> " · " + Formatters.money(c, state.currencyCode, locale) } ?: ""))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (task.status == MaintenanceStatus.PLANNED) {
                            TextButton(onClick = { completing = task }) { Text(stringResource(R.string.task_complete)) }
                            TextButton(onClick = { viewModel.postponeTask(task, 7L) }) { Text(stringResource(IR.string.infra_reschedule_7)) }
                            TextButton(onClick = { viewModel.postponeTask(task, 30L) }) { Text(stringResource(IR.string.infra_reschedule_30)) }
                            TextButton(onClick = { editing = task }) { Text(stringResource(R.string.edit)) }
                            TextButton(onClick = { cancelling = task }) { Text(stringResource(IR.string.infra_cancel_task)) }
                        }
                        TextButton(onClick = { deleting = task }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        TaskDialog(editing, state,
            onSave = { id, title, equipmentId, locationId, due, notes -> viewModel.saveTask(id, title, equipmentId, locationId, due, notes) },
            onDismiss = { creating = false; editing = null })
    }
    completing?.let { task ->
        CompleteDialog(
            onSave = { date, cost, expense, nextDue -> viewModel.completeTask(task, date, cost, expense, nextDue) },
            onDismiss = { completing = null },
        )
    }
    cancelling?.let { task ->
        ConfirmDialog(stringResource(IR.string.infra_cancel_task), stringResource(IR.string.infra_cancel_task_message, task.title),
            { viewModel.cancelTask(task) }, { cancelling = null })
    }
    deleting?.let { task ->
        ConfirmDialog(stringResource(R.string.task_delete), stringResource(R.string.task_delete_message, task.title),
            { viewModel.deleteTask(task.id) }, { deleting = null })
    }
}

@Composable
private fun TaskDialog(
    task: MaintenanceTask?,
    state: InfrastructureUiState,
    onSave: (String?, String, String?, String?, LocalDate, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(task?.title ?: "") }
    var equipmentId by remember { mutableStateOf(task?.equipmentId) }
    var locationId by remember { mutableStateOf(task?.locationId) }
    var due by remember { mutableStateOf(task?.dueDate ?: LocalDate.now()) }
    var notes by remember { mutableStateOf(task?.notes ?: "") }
    var picker by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (task == null) R.string.task_add else R.string.task_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.task_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { picker = "equipment" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.infra_tab_equipment) + " : " +
                        (state.equipment.firstOrNull { it.id == equipmentId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "location" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.location) + " : " +
                        (state.locations.firstOrNull { it.id == locationId }?.name ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.task_due), due, { due = it })
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(task?.id, title, equipmentId, locationId, due, notes); onDismiss() }, enabled = title.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "equipment" -> SelectorDialog(stringResource(R.string.infra_tab_equipment), state.equipment.map { it.id to it.name }, equipmentId, true, { equipmentId = it }, { picker = null })
        "location" -> SelectorDialog(stringResource(R.string.location), state.locations.map { it.id to it.name }, locationId, true, { locationId = it }, { picker = null })
    }
}

@Composable
private fun CompleteDialog(
    onSave: (LocalDate, String, Boolean, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var cost by remember { mutableStateOf("") }
    var expense by remember { mutableStateOf(true) }
    var nextDue by remember { mutableStateOf<LocalDate?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.task_complete_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    cost, { cost = it }, label = { Text(stringResource(R.string.task_cost)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.task_record_expense), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = expense, onCheckedChange = { expense = it })
                }
                DatePickerField(stringResource(IR.string.infra_next_maintenance), nextDue, { nextDue = it }, allowFutureDates = true)
                if (nextDue != null) TextButton(onClick = { nextDue = null }) { Text(stringResource(R.string.choice_none)) }
                Text(
                    stringResource(IR.string.infra_next_maintenance_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(date, cost, expense, nextDue); onDismiss() }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}