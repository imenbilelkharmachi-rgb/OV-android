package com.ovigest.feature.taskassistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate
import com.ovigest.core.domain.task.TaskRecurrenceEngine
import kotlin.math.roundToInt

/**
 * Écran principal multi-onglets. LOT ASSISTANT+ :
 *  - PAS de TopAppBar propre (l'app fournit la barre supérieure, pattern du projet) ;
 *  - agenda avec retards + navigation par jour ; titres/échéances/assignés résolus ;
 *  - carte Rappels (activation + heure + permission POST_NOTIFICATIONS à l'exécution) ;
 *  - charge de travail du personnel ; suggestions formatées ; confirmations partagées.
 *
 * LOT TA-INTELLIGENCE : chaque suggestion affiche sa priorité dérivée (badge) en plus du domaine.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskAssistantScreen(
    onExecution: (String) -> Unit,
    onNewPlan: (String?, String?) -> Unit,
    onEditPlan: (String) -> Unit,
    onNewTemplate: () -> Unit,
    onEditTemplate: (String) -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by remember { mutableIntStateOf(0) }
    var deletePlan by remember { mutableStateOf<String?>(null) }
    var deleteTemplate by remember { mutableStateOf<String?>(null) }
    var deleteWorker by remember { mutableStateOf<String?>(null) }
    var showWorker by remember { mutableStateOf(false) }

    val err = state.errorKey?.let { stringResource(errorResOf(it)) }
    val msg = state.messageKey?.let { stringResource(messageResOf(it)) }
    LaunchedEffect(err) { if (err != null) { snackbar.showSnackbar(err); viewModel.consumeError() } }
    LaunchedEffect(msg) { if (msg != null) { snackbar.showSnackbar(msg); viewModel.consumeMessage() } }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val tabs = listOf(
                R.string.ta_tab_agenda, R.string.ta_tab_planning, R.string.ta_tab_templates,
                R.string.ta_tab_catalog, R.string.ta_tab_staff, R.string.ta_tab_suggestions,
            )
            ScrollableTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, res ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) })
                }
            }
            when (tab) {
                0 -> AgendaTab(state, onExecution, viewModel)
                1 -> PlansTab(state, { onNewPlan(null, null) }, onEditPlan, { deletePlan = it })
                2 -> TemplatesTab(state.templates, onNewTemplate, onEditTemplate, { deleteTemplate = it })
                3 -> CatalogTab(state.catalog) { entry -> onNewPlan(entry.key, null) }
                4 -> StaffTab(state, { showWorker = true }, { deleteWorker = it })
                else -> SuggestionsTab(state.suggestions, viewModel::planFromSuggestion)
            }
        }
    }

    deletePlan?.let { id ->
        ConfirmDialog(stringResource(R.string.ta_delete_plan_title), stringResource(R.string.ta_delete_plan_message), { viewModel.deletePlan(id); deletePlan = null }, { deletePlan = null })
    }
    deleteTemplate?.let { id ->
        ConfirmDialog(stringResource(R.string.ta_delete_template_title), stringResource(R.string.ta_delete_template_message), { viewModel.deleteTemplate(id); deleteTemplate = null }, { deleteTemplate = null })
    }
    deleteWorker?.let { id ->
        ConfirmDialog(stringResource(R.string.ta_delete), stringResource(R.string.ta_delete_plan_message), { viewModel.deleteWorker(id); deleteWorker = null }, { deleteWorker = null })
    }
    if (showWorker) WorkerDialog({ n, r, p, no -> viewModel.saveWorker(n, r, p, no); showWorker = false }, { showWorker = false })
}

// ==================== Agenda ====================

@Composable
private fun AgendaTab(
    state: TaskAssistantViewModel.UiState,
    onExecution: (String) -> Unit,
    viewModel: TaskAssistantViewModel,
) {
    val overdue = state.occurrences.filter { it.isOpen && it.dueDate.isBefore(state.selectedDay) }
    val day = state.occurrences.filter { it.dueDate == state.selectedDay }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { RemindersCard(state, viewModel) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { viewModel.selectDay(state.selectedDay.minusDays(1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.ta_prev_day))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dateText(state.selectedDay), style = MaterialTheme.typography.titleMedium)
                    if (state.selectedDay != state.today) {
                        TextButton(onClick = { viewModel.selectDay(state.today) }) { Text(stringResource(R.string.ta_agenda_today)) }
                    }
                }
                IconButton(onClick = { viewModel.selectDay(state.selectedDay.plusDays(1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.ta_next_day))
                }
            }
        }
        if (overdue.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.ta_agenda_overdue_header)) }
            items(overdue, key = { "od_" + it.id }) { o -> OccurrenceCard(o, state, onExecution) }
        }
        item { SectionTitle(stringResource(R.string.ta_agenda_day)) }
        if (day.isEmpty()) item { EmptyText(stringResource(R.string.ta_empty_agenda)) }
        items(day, key = { it.id }) { o -> OccurrenceCard(o, state, onExecution) }
    }
}

@Composable
private fun OccurrenceCard(o: TaskOccurrence, state: TaskAssistantViewModel.UiState, onExecution: (String) -> Unit) {
    val plan = state.plans.firstOrNull { it.id == o.planId }
    val title = planTitle(plan, state.templates)
    val assignee = state.workers.firstOrNull { it.id == o.assigneeId }?.name ?: stringResource(R.string.ta_unassigned)
    val total = stepCount(plan, state.templates)
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (plan != null) TaskDomainBadge(plan.domain)
                TaskStatusBadge(o.status, overdue = o.isOverdue(state.today))
            }
            Text(stringResource(R.string.ta_due_date, dateText(o.dueDate)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.ta_assigned_to, assignee), style = MaterialTheme.typography.bodySmall)
            if (total > 0) {
                Text(stringResource(R.string.ta_step_progress, o.doneStepIds.size.coerceAtMost(total), total), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { onExecution(o.id) }) { Text(stringResource(R.string.ta_execute)) }
        }
    }
}

@Composable
private fun RemindersCard(state: TaskAssistantViewModel.UiState, viewModel: TaskAssistantViewModel) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) viewModel.setRemindersEnabled(true)
    }
    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ta_reminders_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.ta_reminders_desc), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = state.reminders.enabled,
                    onCheckedChange = { enable ->
                        if (enable && !granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else viewModel.setRemindersEnabled(enable)
                    },
                )
            }
            if (!granted) {
                Text(stringResource(R.string.ta_reminders_permission), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.ta_reminders_allow)) }
            }
            if (state.reminders.enabled) {
                Text(stringResource(R.string.ta_reminders_hour, state.reminders.hour), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = state.reminders.hour.toFloat(),
                    onValueChange = { viewModel.setReminderHour(it.roundToInt().coerceIn(0, 23)) },
                    valueRange = 0f..23f,
                    steps = 22,
                )
            }
        }
    }
}

// ==================== Planification ====================

@Composable
private fun PlansTab(
    state: TaskAssistantViewModel.UiState,
    onNew: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_planning_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_plan)) } }
        if (state.plans.isEmpty()) item { EmptyText(stringResource(R.string.ta_empty_planning)) }
        items(state.plans, key = { it.id }) { p ->
            val next = TaskRecurrenceEngine.nextAfter(p.recurrence, state.today, state.anchors)
            val assignee = state.workers.firstOrNull { it.id == p.assigneeId }?.name ?: stringResource(R.string.ta_unassigned)
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(planTitle(p, state.templates), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TaskDomainBadge(p.domain)
                        AssistChipLabel(stringResource(if (p.active) R.string.ta_active else R.string.ta_inactive))
                        AssistChipLabel(stringResource(if (p.reminderEnabled) R.string.ta_reminders_on else R.string.ta_reminders_off))
                    }
                    Text(recurrenceText(p.recurrence), style = MaterialTheme.typography.bodySmall)
                    if (next != null) Text(stringResource(R.string.ta_next_due, dateText(next)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.ta_assigned_to, assignee), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { onEdit(p.id) }) { Text(stringResource(R.string.ta_edit)) }
                        TextButton(onClick = { onDelete(p.id) }) { Text(stringResource(R.string.ta_delete)) }
                    }
                }
            }
        }
    }
}

// ==================== Modèles ====================

@Composable
private fun TemplatesTab(templates: List<TaskTemplate>, onNew: () -> Unit, onEdit: (String) -> Unit, onDelete: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_templates_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_template)) } }
        if (templates.isEmpty()) item { EmptyText(stringResource(R.string.ta_empty_templates)) }
        items(templates, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TaskDomainBadge(t.domain)
                        AssistChipLabel(stringResource(priorityLabelRes(t.priority)))
                    }
                    Text(recurrenceText(t.recurrence), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.ta_steps_count, t.steps.size), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { onEdit(t.id) }) { Text(stringResource(R.string.ta_edit)) }
                        TextButton(onClick = { onDelete(t.id) }) { Text(stringResource(R.string.ta_delete)) }
                    }
                }
            }
        }
    }
}

// ==================== Catalogue ====================

@Composable
private fun CatalogTab(catalog: List<TaskCatalog.Entry>, onPlan: (TaskCatalog.Entry) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_catalog_header)) }
        items(catalog, key = { it.key }) { e ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(e.titleRes), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TaskDomainBadge(e.domain)
                        AssistChipLabel(stringResource(priorityLabelRes(e.priority)))
                        AssistChipLabel(stringResource(R.string.ta_minutes, e.estimatedMinutes))
                    }
                    Text(recurrenceText(e.recurrence), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onPlan(e) }) { Text(stringResource(R.string.ta_plan_it)) }
                }
            }
        }
    }
}

// ==================== Personnel ====================

@Composable
private fun StaffTab(state: TaskAssistantViewModel.UiState, onNew: () -> Unit, onDelete: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_staff_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_worker)) } }
        if (state.workers.isEmpty()) item { EmptyText(stringResource(R.string.ta_empty_staff)) }
        items(state.workers, key = { it.id }) { w ->
            val open = state.occurrences.count { it.assigneeId == w.id && it.isOpen }
            val overdue = state.occurrences.count { it.assigneeId == w.id && it.isOverdue(state.today) }
            WorkerCard(w, open, overdue) { onDelete(w.id) }
        }
    }
}

// ==================== Suggestions ====================

@Composable
private fun SuggestionsTab(suggestions: List<TaskSuggestion>, onPlan: (TaskSuggestion) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_suggestions_header)) }
        if (suggestions.isEmpty()) item { EmptyText(stringResource(R.string.ta_empty_suggestions)) }
        items(suggestions, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(s.titleRes), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TaskDomainBadge(s.domain)
                        AssistChipLabel(stringResource(priorityLabelRes(s.priority)))
                    }
                    Text(stringResource(s.bodyRes, *suggestionArgs(s.args)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.ta_suggested_due, dateText(s.date)), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onPlan(s) }) { Text(stringResource(R.string.ta_plan_it)) }
                }
            }
        }
    }
}

// ==================== Helpers ====================

@Composable
private fun planTitle(plan: TaskPlan?, templates: List<TaskTemplate>): String {
    if (plan == null) return stringResource(R.string.ta_title)
    plan.titleOverride?.let { return it }
    TaskCatalog.byKey(plan.catalogKey)?.let { return stringResource(it.titleRes) }
    templates.firstOrNull { it.id == plan.templateId }?.let { return it.title }
    return stringResource(R.string.ta_title)
}

private fun stepCount(plan: TaskPlan?, templates: List<TaskTemplate>): Int {
    if (plan == null) return 0
    templates.firstOrNull { it.id == plan.templateId }?.let { return it.steps.size }
    return TaskCatalog.byKey(plan.catalogKey)?.steps?.size ?: 0
}