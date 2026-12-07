package com.ovigest.feature.taskassistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.domain.model.TaskOccurrence
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskTemplate

/**
 * Écran principal multi-onglets. Callbacks de navigation RESTAURÉS (onExecution,
 * onNewPlan, onEditPlan, onNewTemplate, onEditTemplate) pour TaskAssistantNavigation.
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
    var showWorker by remember { mutableStateOf(false) }

    val err = state.errorKey?.let { stringResource(errorResOf(it)) }
    val msg = state.messageKey?.let { stringResource(R.string.ta_saved) }
    LaunchedEffect(err) { if (err != null) { snackbar.showSnackbar(err); viewModel.consumeError() } }
    LaunchedEffect(msg) { if (msg != null) { snackbar.showSnackbar(msg); viewModel.consumeMessage() } }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.ta_title)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val tabs = listOf(R.string.ta_tab_agenda, R.string.ta_tab_planning, R.string.ta_tab_templates, R.string.ta_tab_catalog, R.string.ta_tab_staff, R.string.ta_tab_suggestions)
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, res -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) }) }
            }
            when (tab) {
                0 -> AgendaTab(state.occurrences, state.today, onExecution)
                1 -> PlansTab(state.plans, state.templates, state.catalog, { onNewPlan(null, null) }, onEditPlan, { deletePlan = it })
                2 -> TemplatesTab(state.templates, onNewTemplate, onEditTemplate, { deleteTemplate = it })
                3 -> CatalogTab(state.catalog) { entry -> onNewPlan(entry.key, null) }
                4 -> StaffTab(state, { showWorker = true }, viewModel::deleteWorker)
                else -> SuggestionsTab(state.suggestions, viewModel::planFromSuggestion)
            }
        }
    }

    deletePlan?.let { id -> DeleteConfirmDialog(R.string.ta_delete_plan_title, R.string.ta_delete_plan_message, { viewModel.deletePlan(id); deletePlan = null }, { deletePlan = null }) }
    deleteTemplate?.let { id -> DeleteConfirmDialog(R.string.ta_delete_template_title, R.string.ta_delete_template_message, { viewModel.deleteTemplate(id); deleteTemplate = null }, { deleteTemplate = null }) }
    if (showWorker) WorkerDialog({ n, r, p, no -> viewModel.saveWorker(n, r, p, no); showWorker = false }, { showWorker = false })
}

@Composable
private fun AgendaTab(occ: List<TaskOccurrence>, today: java.time.LocalDate, onExecution: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (occ.isEmpty()) item { Text(stringResource(R.string.ta_empty_agenda)) }
        items(occ, key = { it.id }) { o ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(o.planId, style = MaterialTheme.typography.titleSmall)
                    TaskStatusBadge(o.status, overdue = o.status == TaskStatus.PLANNED && o.dueDate.isBefore(today))
                    TextButton(onClick = { onExecution(o.id) }) { Text(stringResource(R.string.ta_execute)) }
                }
            }
        }
    }
}

@Composable
private fun PlansTab(plans: List<TaskPlan>, templates: List<TaskTemplate>, catalog: List<TaskCatalog.Entry>, onNew: () -> Unit, onEdit: (String) -> Unit, onDelete: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_planning_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_plan)) } }
        if (plans.isEmpty()) item { Text(stringResource(R.string.ta_empty_planning)) }
        items(plans, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.titleOverride ?: p.catalogKey ?: p.templateId ?: "", style = MaterialTheme.typography.titleSmall)
                    TaskDomainBadge(p.domain)
                    TextButton(onClick = { onEdit(p.id) }) { Text(stringResource(R.string.ta_save)) }
                    TextButton(onClick = { onDelete(p.id) }) { Text(stringResource(R.string.ta_delete)) }
                }
            }
        }
    }
}

@Composable
private fun TemplatesTab(templates: List<TaskTemplate>, onNew: () -> Unit, onEdit: (String) -> Unit, onDelete: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_templates_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_template)) } }
        if (templates.isEmpty()) item { Text(stringResource(R.string.ta_empty_templates)) }
        items(templates, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleSmall)
                    TaskDomainBadge(t.domain)
                    Text(stringResource(R.string.ta_steps_count, t.steps.size))
                    TextButton(onClick = { onEdit(t.id) }) { Text(stringResource(R.string.ta_save)) }
                    TextButton(onClick = { onDelete(t.id) }) { Text(stringResource(R.string.ta_delete)) }
                }
            }
        }
    }
}

@Composable
private fun CatalogTab(catalog: List<TaskCatalog.Entry>, onPlan: (TaskCatalog.Entry) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_catalog_header)) }
        items(catalog, key = { it.key }) { e ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(e.titleRes), style = MaterialTheme.typography.titleSmall)
                    TaskDomainBadge(e.domain)
                    TextButton(onClick = { onPlan(e) }) { Text(stringResource(R.string.ta_plan_it)) }
                }
            }
        }
    }
}

@Composable
private fun StaffTab(state: TaskAssistantViewModel.UiState, onNew: () -> Unit, onDelete: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_staff_header)); TextButton(onClick = onNew) { Text(stringResource(R.string.ta_new_worker)) } }
        if (state.workers.isEmpty()) item { Text(stringResource(R.string.ta_empty_staff)) }
        items(state.workers, key = { it.id }) { w ->
            val open = state.occurrences.count { it.assigneeId == w.id && it.status == TaskStatus.PLANNED }
            WorkerCard(w, open) { onDelete(w.id) }
        }
    }
}

@Composable
private fun SuggestionsTab(suggestions: List<TaskSuggestion>, onPlan: (TaskSuggestion) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionTitle(stringResource(R.string.ta_suggestions_header)) }
        if (suggestions.isEmpty()) item { Text(stringResource(R.string.ta_empty_suggestions)) }
        items(suggestions, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(s.titleRes), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(s.bodyRes, *s.args.toTypedArray()), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onPlan(s) }) { Text(stringResource(R.string.ta_plan_it)) }
                }
            }
        }
    }
}