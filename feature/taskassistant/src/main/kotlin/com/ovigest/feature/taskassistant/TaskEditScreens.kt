package com.ovigest.feature.taskassistant

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPlan
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStep
import com.ovigest.core.domain.model.TaskTemplate
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** Brouillon d'étape — internal. */
internal data class StepDraft(val id: String, val label: String)

// ==================== Édition de plan ====================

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

    if (planId != null && state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (planId != null && existing == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            EmptyText(stringResource(R.string.ta_err_notfound))
            TextButton(onClick = onBack) { Text(stringResource(R.string.ta_cancel)) }
        }
        return
    }

    var pickedCatalogKey by remember { mutableStateOf(catalogKey ?: existing?.catalogKey) }
    var pickedTemplateId by remember { mutableStateOf(templateId ?: existing?.templateId) }
    var showCatalogPicker by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }

    val catalogEntry = TaskCatalog.byKey(pickedCatalogKey)
    val template = state.templates.firstOrNull { it.id == pickedTemplateId }
    val sourceKey = existing?.id ?: (pickedCatalogKey ?: pickedTemplateId ?: "new")

    var startDate by remember(sourceKey) { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var recurrence by remember(sourceKey) {
        val base = existing?.recurrence ?: catalogEntry?.recurrence ?: template?.recurrence
        mutableStateOf(
            when {
                base is TaskRecurrence.Once && base.epochDay == 0L -> TaskRecurrence.Once(startDate.toEpochDay())
                base != null -> base
                else -> TaskRecurrence.Once(startDate.toEpochDay())
            },
        )
    }
    var titleOverride by remember(sourceKey) { mutableStateOf(existing?.titleOverride ?: "") }
    var assigneeId by remember(sourceKey) { mutableStateOf(existing?.assigneeId) }
    var reminderEnabled by remember(sourceKey) { mutableStateOf(existing?.reminderEnabled ?: true) }
    var active by remember(sourceKey) { mutableStateOf(existing?.active ?: true) }
    var grace by remember(sourceKey) { mutableIntStateOf(existing?.graceDays ?: catalogEntry?.graceDays ?: template?.graceDays ?: 0) }
    var notes by remember(sourceKey) { mutableStateOf(existing?.notes ?: "") }
    var showAssignee by remember { mutableStateOf(false) }

    val domain = existing?.domain ?: catalogEntry?.domain ?: template?.domain ?: TaskDomain.GENERAL
    val hasSource = (pickedCatalogKey != null) != (pickedTemplateId != null)
    val assigneeName = state.workers.firstOrNull { it.id == assigneeId }?.name ?: stringResource(R.string.ta_unassigned)

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        SectionTitle(stringResource(R.string.ta_add_plan))

        if (existing == null) {
            Text(stringResource(R.string.ta_plan_source), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showCatalogPicker = true }) { Text(stringResource(R.string.ta_plan_pick_catalog)) }
                OutlinedButton(onClick = { showTemplatePicker = true }) { Text(stringResource(R.string.ta_plan_pick_template)) }
            }
            val sourceLabel = catalogEntry?.let { stringResource(it.titleRes) }
                ?: template?.title
                ?: stringResource(R.string.ta_plan_no_template)
            Text(sourceLabel, style = MaterialTheme.typography.bodySmall)
        } else {
            Text(stringResource(if (existing.catalogKey != null) R.string.ta_plan_catalog_fixed else R.string.ta_plan_template))
        }

        OutlinedTextField(
            titleOverride, { titleOverride = it },
            label = { Text(stringResource(R.string.ta_plan_title_override)) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
        )

        DatePickerField(label = stringResource(R.string.ta_plan_start), date = startDate, onDateSelected = { startDate = it })

        Text(stringResource(R.string.ta_recurrence), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        RecurrenceEditor(value = recurrence, onChange = { recurrence = it })

        OutlinedButton(onClick = { showAssignee = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(stringResource(R.string.ta_plan_assignee) + " : " + assigneeName)
        }

        Text(stringResource(R.string.ta_template_grace) + " : " + grace, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Slider(value = grace.toFloat(), onValueChange = { grace = it.roundToInt().coerceIn(0, 60) }, valueRange = 0f..60f, steps = 59)

        SwitchRow(R.string.ta_plan_reminders, reminderEnabled) { reminderEnabled = it }
        SwitchRow(R.string.ta_plan_enabled, active) { active = it }

        OutlinedTextField(
            notes, { notes = it },
            label = { Text(stringResource(R.string.ta_notes)) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )

        Button(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = hasSource && !state.busy,
            onClick = {
                val now = Instant.now()
                val plan = TaskPlan(
                    id = existing?.id ?: newUuid(),
                    catalogKey = pickedCatalogKey,
                    templateId = if (pickedCatalogKey != null) null else pickedTemplateId,
                    titleOverride = TaskInput.notes(titleOverride),
                    domain = domain,
                    recurrence = recurrence,
                    startDate = startDate,
                    graceDays = grace,
                    reminderEnabled = reminderEnabled,
                    assigneeId = assigneeId,
                    lotId = existing?.lotId,
                    active = active,
                    notes = TaskInput.notes(notes),
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    deletedAt = null,
                )
                viewModel.savePlan(plan)
                onBack()
            },
        ) { Text(stringResource(R.string.ta_save)) }
    }

    if (showCatalogPicker) {
        SelectorDialog(
            title = stringResource(R.string.ta_plan_pick_catalog),
            options = state.catalog.map { it.key to stringResource(it.titleRes) },
            selectedId = pickedCatalogKey,
            allowNone = false,
            onSelect = { id -> pickedCatalogKey = id; pickedTemplateId = null },
            onDismiss = { showCatalogPicker = false },
        )
    }
    if (showTemplatePicker) {
        SelectorDialog(
            title = stringResource(R.string.ta_plan_pick_template),
            options = state.templates.map { it.id to it.title },
            selectedId = pickedTemplateId,
            allowNone = false,
            onSelect = { id -> pickedTemplateId = id; pickedCatalogKey = null },
            onDismiss = { showTemplatePicker = false },
        )
    }
    if (showAssignee) {
        SelectorDialog(
            title = stringResource(R.string.ta_assignee_pick),
            options = state.workers.map { it.id to it.name },
            selectedId = assigneeId,
            allowNone = true,
            onSelect = { assigneeId = it },
            onDismiss = { showAssignee = false },
        )
    }
}

// ==================== Édition de modèle ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTemplateEditScreen(
    templateId: String?,
    onBack: () -> Unit,
    viewModel: TaskAssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val existing = state.templates.firstOrNull { it.id == templateId }

    if (templateId != null && state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (templateId != null && existing == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            EmptyText(stringResource(R.string.ta_err_notfound))
            TextButton(onClick = onBack) { Text(stringResource(R.string.ta_cancel)) }
        }
        return
    }

    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var description by remember(existing?.id) { mutableStateOf(existing?.description ?: "") }
    var domain by remember(existing?.id) { mutableStateOf(existing?.domain ?: TaskDomain.GENERAL) }
    var priority by remember(existing?.id) { mutableStateOf(existing?.priority ?: TaskPriority.NORMAL) }
    var recurrence by remember(existing?.id) { mutableStateOf(existing?.recurrence ?: TaskRecurrence.Once(LocalDate.now().toEpochDay())) }
    var minutes by remember(existing?.id) { mutableStateOf((existing?.estimatedMinutes ?: 30).toString()) }
    var grace by remember(existing?.id) { mutableIntStateOf(existing?.graceDays ?: 0) }

    // CORRECTIF COMPILATION — le type List<StepDraft> est désormais EXPLICITE :
    // `mutableStateOf(… ?: emptyList())` seul laissait le delegate sans type résolu
    // (erreur « Property delegate must have a setValue… » puis cascade forEach/map/plus).
    val initialSteps: List<StepDraft> = existing?.steps?.map { StepDraft(it.id, it.title) } ?: emptyList()
    var steps by remember(existing?.id) { mutableStateOf(initialSteps) }

    var stepLabel by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        SectionTitle(stringResource(R.string.ta_add_template))
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.ta_template_title)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.ta_template_desc)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))

        Text(stringResource(R.string.ta_template_domain), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskDomain.entries.forEach { d ->
                FilterChip(selected = domain == d, onClick = { domain = d }, label = { Text(stringResource(domainLabelRes(d))) })
            }
        }

        Text(stringResource(R.string.ta_template_priority), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskPriority.entries.forEach { p ->
                FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(stringResource(priorityLabelRes(p))) })
            }
        }

        Text(stringResource(R.string.ta_recurrence), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        RecurrenceEditor(value = recurrence, onChange = { recurrence = it })

        OutlinedTextField(minutes, { minutes = it }, label = { Text(stringResource(R.string.ta_template_minutes)) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
        Text(stringResource(R.string.ta_template_grace) + " : " + grace, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Slider(value = grace.toFloat(), onValueChange = { grace = it.roundToInt().coerceIn(0, 60) }, valueRange = 0f..60f, steps = 59)

        Text(stringResource(R.string.ta_template_steps), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        steps.forEach { s ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("• " + s.label, modifier = Modifier.weight(1f))
                IconButton(onClick = { steps = steps.filterNot { it.id == s.id } }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.ta_delete))
                }
            }
        }
        OutlinedTextField(stepLabel, { stepLabel = it }, label = { Text(stringResource(R.string.ta_template_step_hint)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
        Button(onClick = { if (stepLabel.isNotBlank()) { steps = steps + StepDraft(newUuid(), stepLabel.trim()); stepLabel = "" } }) {
            Text(stringResource(R.string.ta_template_add_step))
        }

        if (error != null) Text(stringResource(errorResOf(error)), color = MaterialTheme.colorScheme.error)

        Button(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = !state.busy,
            onClick = {
                val validTitle = TaskInput.templateTitle(title)
                if (validTitle == null) { error = "ta_err_title"; return@Button }
                val validMinutes = TaskInput.minutes(minutes)
                if (validMinutes == null) { error = "ta_err_steps"; return@Button }
                val now = Instant.now()
                val template = TaskTemplate(
                    id = existing?.id ?: newUuid(),
                    title = validTitle,
                    description = TaskInput.notes(description),
                    domain = domain,
                    recurrence = recurrence,
                    steps = steps.map { TaskStep(it.id, it.label) },
                    estimatedMinutes = validMinutes,
                    priority = priority,
                    graceDays = grace,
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

@Composable
private fun SwitchRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(labelRes))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}