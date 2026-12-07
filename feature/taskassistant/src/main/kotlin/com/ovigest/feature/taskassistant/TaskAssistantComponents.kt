package com.ovigest.feature.taskassistant

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// ==================== Libellés (enums → ressources) ====================

/** TaskDomain ne comporte que 9 valeurs (prouvé) : traitement exhaustif, sans else. */
@StringRes
fun domainLabelRes(domain: TaskDomain): Int = when (domain) {
    TaskDomain.FLOCK -> R.string.ta_domain_flock
    TaskDomain.HEALTH -> R.string.ta_domain_health
    TaskDomain.NUTRITION -> R.string.ta_domain_nutrition
    TaskDomain.REPRODUCTION -> R.string.ta_domain_reproduction
    TaskDomain.GROWTH -> R.string.ta_domain_growth
    TaskDomain.PRODUCTION -> R.string.ta_domain_production
    TaskDomain.ECONOMICS -> R.string.ta_domain_economics
    TaskDomain.INFRASTRUCTURE -> R.string.ta_domain_infrastructure
    TaskDomain.GENERAL -> R.string.ta_domain_general
}

@StringRes
fun priorityLabelRes(priority: TaskPriority): Int = when (priority.name) {
    "LOW" -> R.string.ta_priority_low
    "HIGH" -> R.string.ta_priority_high
    "URGENT" -> R.string.ta_priority_urgent
    else -> R.string.ta_priority_normal
}

@StringRes
fun roleLabelRes(role: WorkerRole): Int = when (role.name) {
    "OWNER" -> R.string.ta_role_owner
    "SHEPHERD" -> R.string.ta_role_shepherd
    "VET", "VETERINARIAN" -> R.string.ta_role_veterinarian
    "TECHNICIAN" -> R.string.ta_role_technician
    "MANAGER" -> R.string.ta_role_manager
    else -> R.string.ta_role_other
}

@StringRes
fun statusLabelRes(status: TaskStatus): Int = when (status.name) {
    "DONE" -> R.string.ta_done
    "SKIPPED" -> R.string.ta_skipped
    else -> R.string.ta_overdue
}

/** errorResOf : mapping messageKey → res (restauré, conforme à l'origine). */
@StringRes
fun errorResOf(messageKey: String?): Int = when (messageKey) {
    "ta_err_source" -> R.string.ta_err_source
    "ta_err_cost" -> R.string.ta_err_cost
    "ta_err_label" -> R.string.ta_err_label
    "ta_err_steps" -> R.string.ta_err_steps
    "ta_err_title" -> R.string.ta_err_title
    "ta_err_notfound" -> R.string.ta_err_notfound
    else -> R.string.ta_err_unexpected
}

@Composable
fun AssistChipLabel(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TaskDomainBadge(domain: TaskDomain, modifier: Modifier = Modifier) {
    AssistChipLabel(text = stringResource(domainLabelRes(domain)), modifier = modifier)
}

@Composable
fun TaskStatusBadge(status: TaskStatus, overdue: Boolean = false, modifier: Modifier = Modifier) {
    val label = stringResource(if (overdue) R.string.ta_overdue else statusLabelRes(status))
    AssistChipLabel(text = label, modifier = modifier)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun dateText(date: LocalDate): String {
    val locale = Locale.getDefault()
    return remember(date, locale) {
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
}

// ==================== Cartes / dialogues partagés ====================

@Composable
fun DeleteConfirmDialog(
    @StringRes titleRes: Int,
    @StringRes messageRes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = { Text(stringResource(messageRes)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.ta_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ta_cancel)) } },
    )
}

@Composable
fun WorkerDialog(
    onConfirm: (name: String, role: WorkerRole, phone: String?, notes: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(WorkerRole.entries.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ta_new_worker)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.ta_name)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.ta_phone)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.ta_notes)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(stringResource(R.string.ta_role), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                WorkerRole.entries.forEach { candidate: WorkerRole ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioButton(selected = role == candidate, onClick = { role = candidate })
                        Text(stringResource(roleLabelRes(candidate)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name, role, TaskInput.phone(phone), TaskInput.notes(notes)) }) {
                Text(stringResource(R.string.ta_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ta_cancel)) } },
    )
}

@Composable
fun WorkerCard(worker: TaskWorker, openCount: Int, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(worker.name, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(roleLabelRes(worker.role)), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.ta_open, openCount), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.ta_delete)) }
        }
    }
}