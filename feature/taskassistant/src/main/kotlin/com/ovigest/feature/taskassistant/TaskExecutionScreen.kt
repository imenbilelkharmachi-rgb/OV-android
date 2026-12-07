package com.ovigest.feature.taskassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.domain.model.TaskStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskExecutionScreen(
    occurrenceId: String,
    onBack: () -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val occ = state.occurrences.firstOrNull { it.id == occurrenceId }
    val plan = occ?.let { o -> state.plans.firstOrNull { it.id == o.planId } }
    val template = plan?.templateId?.let { id -> state.templates.firstOrNull { it.id == id } }
    val catalogEntry = plan?.catalogKey?.let { key -> state.catalog.firstOrNull { it.key == key } }
    // Normalisation des étapes : TaskStep(title) et TaskCatalog.Step(labelRes) -> StepDraft(id, label).
    val steps: List<StepDraft> = template?.steps?.map { StepDraft(it.id, it.title) }
        ?: catalogEntry?.steps?.map { StepDraft(it.id, stringResource(it.labelRes)) }
        ?: emptyList()
    val taskTitle = plan?.titleOverride
        ?: template?.title
        ?: catalogEntry?.let { stringResource(it.titleRes) }
        ?: stringResource(R.string.ta_title)

    var costText by remember { mutableStateOf("") }
    var recordExpense by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.ta_execute)) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
            if (occ == null) {
                Text(stringResource(R.string.ta_err_notfound), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            AssistChipLabel(text = stringResource(domainLabelRes(plan?.domain ?: com.ovigest.core.domain.model.TaskDomain.GENERAL)))
            if (occ.status == TaskStatus.PLANNED && occ.dueDate.isBefore(state.today)) AssistChipLabel(stringResource(R.string.ta_overdue))
            if (occ.status == TaskStatus.DONE) AssistChipLabel(stringResource(R.string.ta_done))
            if (occ.status == TaskStatus.SKIPPED) AssistChipLabel(stringResource(R.string.ta_skipped))
            Text(stringResource(R.string.ta_assignee) + ": " + (occ.assigneeId ?: stringResource(R.string.ta_unassigned)), modifier = Modifier.padding(top = 8.dp))

            steps.forEach { step ->
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(
                        checked = step.id in occ.doneStepIds,
                        onCheckedChange = { done -> viewModel.setOccurrenceStepDone(occ, step.id, done) },
                    )
                    Text(step.label)
                }
            }

            OutlinedTextField(costText, { costText = it }, label = { Text(stringResource(R.string.ta_cost, state.currencyCode)) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
                Text(stringResource(R.string.ta_record_expense))
                Switch(recordExpense, { recordExpense = it })
            }

            Button(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), onClick = {
                viewModel.completeOccurrence(occ, TaskInput.parseCost(costText), recordExpense, taskTitle)
                onBack()
            }) { Text(stringResource(R.string.ta_complete)) }
            Button(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { viewModel.skipOccurrence(occ); onBack() }) { Text(stringResource(R.string.ta_skip)) }
            if (occ.status != TaskStatus.PLANNED) {
                Button(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { viewModel.reopenOccurrence(occ) }) { Text(stringResource(R.string.ta_reopen)) }
            }
        }
    }
}