package com.ovigest.feature.taskassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStep
import com.ovigest.core.domain.model.TaskTemplate
import java.time.Instant
import java.time.LocalDate

/** Brouillon d'étape — internal (correctif : n'expose plus un type private-in-file). */
internal data class StepDraft(val id: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskPlanEditScreen(
    planId: String?,
    catalogKey: String?,
    templateId: String?,
    onBack: () -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val existing = state.plans.firstOrNull { it.id == planId }
    val template = state.templates.firstOrNull { it.id == (templateId ?: existing?.templateId) }
    val domain = existing?.domain ?: template?.domain ?: TaskDomain.GENERAL
    val recurrence = existing?.recurrence ?: template?.recurrence ?: TaskRecurrence.Once(LocalDate.now().toEpochDay())

    var startDate by remember { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var assigneeId by remember { mutableStateOf(existing?.assigneeId) }
    var reminderEnabled by remember { mutableStateOf(existing?.reminderEnabled ?: true) }
    var active by remember { mutableStateOf(existing?.active ?: true) }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.ta_add_plan)) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(if (catalogKey != null) R.string.ta_plan_catalog_fixed else R.string.ta_plan_template))
            Text(stringResource(R.string.ta_plan_start) + ": " + startDate)
            Text(stringResource(R.string.ta_plan_assignee) + ": " + (assigneeId ?: stringResource(R.string.ta_unassigned)))
            SwitchRow(R.string.ta_plan_reminders, reminderEnabled) { reminderEnabled = it }
            SwitchRow(R.string.ta_plan_enabled, active) { active = it }
            Button(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                onClick = {
                    val now = Instant.now()
                    val plan = TaskPlan(
                        id = existing?.id ?: newUuid(),
                        catalogKey = catalogKey ?: existing?.catalogKey,
                        templateId = if (catalogKey != null) null else (templateId ?: existing?.templateId),
                        titleOverride = existing?.titleOverride,
                        domain = domain,
                        recurrence = recurrence,
                        startDate = startDate,
                        graceDays = existing?.graceDays ?: 0,
                        reminderEnabled = reminderEnabled,
                        assigneeId = assigneeId,
                        lotId = existing?.lotId,
                        active = active,
                        notes = existing?.notes,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        deletedAt = null,
                    )
                    viewModel.savePlan(plan)
                    onBack()
                },
            ) { Text(stringResource(R.string.ta_save)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTemplateEditScreen(
    templateId: String?,
    onBack: () -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val existing = state.templates.firstOrNull { it.id == templateId }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var minutes by remember { mutableStateOf((existing?.estimatedMinutes ?: 30).toString()) }
    var grace by remember { mutableStateOf((existing?.graceDays ?: 0).toString()) }
    var steps by remember { mutableStateOf<List<StepDraft>>(existing?.steps?.map { StepDraft(it.id, it.title) }.orEmpty()) }
    var stepLabel by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.ta_add_template)) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.ta_template_title)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.ta_template_desc)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(minutes, { minutes = it }, label = { Text(stringResource(R.string.ta_template_minutes)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(grace, { grace = it }, label = { Text(stringResource(R.string.ta_template_grace)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Text(stringResource(R.string.ta_template_steps), modifier = Modifier.padding(top = 12.dp))
            steps.forEach { Text("• " + it.label) }
            OutlinedTextField(stepLabel, { stepLabel = it }, label = { Text(stringResource(R.string.ta_template_step_hint)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Button(onClick = { if (stepLabel.isNotBlank()) { steps = steps + StepDraft(newUuid(), stepLabel.trim()); stepLabel = "" } }) {
                Text(stringResource(R.string.ta_template_add_step))
            }
            if (error != null) Text(stringResource(errorResOf(error)), color = MaterialTheme.colorScheme.error)
            Button(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                onClick = {
                    if (title.isBlank()) { error = "ta_err_title"; return@Button }
                    val now = Instant.now()
                    val template = TaskTemplate(
                        id = existing?.id ?: newUuid(),
                        title = title.trim(),
                        description = description.trim(),
                        domain = existing?.domain ?: TaskDomain.GENERAL,
                        priority = existing?.priority ?: TaskPriority.NORMAL,
                        recurrence = existing?.recurrence ?: TaskRecurrence.Once(LocalDate.now().toEpochDay()),
                        estimatedMinutes = minutes.toIntOrNull() ?: 30,
                        graceDays = grace.toIntOrNull() ?: 0,
                        steps = steps.map { TaskStep(it.id, it.label) },
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        deletedAt = null,
                    )
                    viewModel.saveTemplate(template)
                    onBack()
                },
            ) { Text(stringResource(R.string.ta_save)) }
        }
    }
}

@Composable
private fun SwitchRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(stringResource(labelRes))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}