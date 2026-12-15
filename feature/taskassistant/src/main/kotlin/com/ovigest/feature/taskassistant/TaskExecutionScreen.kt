package com.ovigest.feature.taskassistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskStatus
import java.time.ZoneOffset

/**
 * Exécution d'une occurrence. LOT ASSISTANT+ :
 *  - l'occurrence est lue via observeOccurrence(id) : PLUS de "introuvable" hors fenêtre ;
 *  - titre/échéance/assigné résolus ; progression des étapes ; notes et assigné éditables ;
 *  - coût initialisé depuis l'occurrence ; validation explicite avant complétion ;
 *  - démarrage (IN_PROGRESS), complétion, report, réouverture.
 *
 * LOT INTEROP+ — export de l'échéance vers l'agenda système (ACTION_INSERT, sans permission).
 * LOT TA-INTELLIGENCE — contexte factuel du plan (codes, médicament, échéances) affiché sous la date.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskExecutionScreen(
    occurrenceId: String,
    onBack: () -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val occ by viewModel.occurrence(occurrenceId).collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current

    val current = occ
    if (current == null) {
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                EmptyText(stringResource(R.string.ta_err_notfound))
                TextButton(onClick = onBack) { Text(stringResource(R.string.ta_cancel)) }
            }
        }
        return
    }

    val plan = state.plans.firstOrNull { it.id == current.planId }
    val template = plan?.templateId?.let { id -> state.templates.firstOrNull { it.id == id } }
    val catalogEntry = plan?.catalogKey?.let { TaskCatalog.byKey(it) }
    val steps: List<StepDraft> = template?.steps?.map { StepDraft(it.id, it.title) }
        ?: catalogEntry?.steps?.map { StepDraft(it.id, stringResource(it.labelRes)) }
        ?: emptyList()
    val taskTitle = plan?.titleOverride
        ?: template?.title
        ?: catalogEntry?.let { stringResource(it.titleRes) }
        ?: stringResource(R.string.ta_title)
    val assigneeName = state.workers.firstOrNull { it.id == current.assigneeId }?.name ?: stringResource(R.string.ta_unassigned)
    val assigneeLabel = stringResource(R.string.ta_assigned_to, assigneeName)

    var costText by remember(current.id) {
        mutableStateOf(current.costAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "")
    }
    var recordExpense by remember(current.id) { mutableStateOf(current.expenseId != null) }
    var notesText by remember(current.id) { mutableStateOf(current.notes ?: "") }
    var showAssignee by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var calendarError by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text(taskTitle, style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            TaskDomainBadge(plan?.domain ?: TaskDomain.GENERAL)
            TaskStatusBadge(current.status, overdue = current.isOverdue(state.today))
        }
        Text(stringResource(R.string.ta_due_date, dateText(current.dueDate)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))

        // LOT TA-INTELLIGENCE — contexte factuel du plan (codes animaux, médicament, échéances),
        // nettoyé du marqueur interne de déduplication. Affiché pour TOUT plan porteur de notes.
        TaskSuggestionEngine.contextFrom(plan?.notes)?.let { context ->
            Text(
                context,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        // LOT INTEROP+ — export de l'échéance vers l'agenda système (ACTION_INSERT, aucune
        // permission calendrier : l'éleveur valide l'événement « journée entière » pré-rempli).
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            onClick = {
                val start = current.dueDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val end = current.dueDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val description = buildString {
                    append("OVIGEST PRO")
                    append("\n").append(assigneeLabel)
                    current.notes?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
                }
                calendarError = !ExternalApps.insertCalendarEvent(
                    context = context,
                    title = taskTitle,
                    description = description,
                    location = null,
                    startMillis = start,
                    endMillis = end,
                    allDay = true,
                )
            },
        ) { Text(stringResource(R.string.ta_add_to_calendar)) }
        if (calendarError) {
            Text(stringResource(R.string.ta_calendar_no_app), color = MaterialTheme.colorScheme.error)
        }

        OutlinedButton(onClick = { showAssignee = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(R.string.ta_assigned_to, assigneeName))
        }

        if (steps.isNotEmpty()) {
            SectionTitle(stringResource(R.string.ta_template_steps))
            Text(stringResource(R.string.ta_step_progress, current.doneStepIds.size.coerceAtMost(steps.size), steps.size), style = MaterialTheme.typography.bodySmall)
            steps.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = step.id in current.doneStepIds,
                        onCheckedChange = { done -> viewModel.setOccurrenceStepDone(current, step.id, done) },
                    )
                    Text(step.label)
                }
            }
        }

        OutlinedTextField(
            notesText, { notesText = it },
            label = { Text(stringResource(R.string.ta_notes)) },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        TextButton(onClick = { viewModel.setOccurrenceNotes(current, TaskInput.notes(notesText)) }) {
            Text(stringResource(R.string.ta_save))
        }

        OutlinedTextField(
            costText, { costText = it; localError = null },
            label = { Text(stringResource(R.string.ta_cost, state.currencyCode)) },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ta_record_expense))
            Switch(recordExpense, { recordExpense = it; localError = null })
        }
        if (localError != null) Text(stringResource(errorResOf(localError)), color = MaterialTheme.colorScheme.error)

        if (current.status == TaskStatus.PLANNED) {
            OutlinedButton(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), onClick = { viewModel.startOccurrence(current) }) {
                Text(stringResource(R.string.ta_start))
            }
        }
        Button(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !state.busy, onClick = {
            val cost = TaskInput.parseCost(costText)
            if (costText.isNotBlank() && cost == null) { localError = "ta_err_cost"; return@Button }
            if (recordExpense && (cost == null || cost <= 0.0)) { localError = "ta_expense_requires_cost"; return@Button }
            viewModel.completeOccurrence(current, cost, recordExpense, taskTitle)
            onBack()
        }) { Text(stringResource(R.string.ta_complete)) }
        Button(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { viewModel.skipOccurrence(current); onBack() }) {
            Text(stringResource(R.string.ta_skip))
        }
        if (current.status != TaskStatus.PLANNED) {
            OutlinedButton(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { viewModel.reopenOccurrence(current) }) {
                Text(stringResource(R.string.ta_reopen))
            }
        }
    }

    if (showAssignee) {
        SelectorDialog(
            title = stringResource(R.string.ta_assignee_pick),
            options = state.workers.map { it.id to it.name },
            selectedId = current.assigneeId,
            allowNone = true,
            onSelect = { viewModel.setOccurrenceAssignee(current, it) },
            onDismiss = { showAssignee = false },
        )
    }
}