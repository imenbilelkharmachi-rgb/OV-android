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
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStatus
import com.ovigest.core.domain.model.TaskWorker
import com.ovigest.core.domain.model.WorkerRole
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

// ==================== Libellés EXHAUSTIFS sur le domaine réel ====================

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
fun priorityLabelRes(priority: TaskPriority): Int = when (priority) {
    TaskPriority.LOW -> R.string.ta_priority_low
    TaskPriority.NORMAL -> R.string.ta_priority_normal
    TaskPriority.HIGH -> R.string.ta_priority_high
    TaskPriority.CRITICAL -> R.string.ta_priority_critical
}

@StringRes
fun roleLabelRes(role: WorkerRole): Int = when (role) {
    WorkerRole.SHEPHERD -> R.string.ta_role_shepherd
    WorkerRole.FEEDING -> R.string.ta_role_feeding
    WorkerRole.HEALTH -> R.string.ta_role_health
    WorkerRole.MAINTENANCE -> R.string.ta_role_maintenance
    WorkerRole.VERSATILE -> R.string.ta_role_versatile
    WorkerRole.OTHER -> R.string.ta_role_other
}

@StringRes
fun statusLabelRes(status: TaskStatus): Int = when (status) {
    TaskStatus.PLANNED -> R.string.ta_planned
    TaskStatus.IN_PROGRESS -> R.string.ta_in_progress
    TaskStatus.DONE -> R.string.ta_done
    TaskStatus.SKIPPED -> R.string.ta_skipped
}

@StringRes
fun anchorLabelRes(anchor: SeasonAnchor): Int = when (anchor) {
    SeasonAnchor.WINTER -> R.string.ta_anchor_winter
    SeasonAnchor.SPRING -> R.string.ta_anchor_spring
    SeasonAnchor.SUMMER -> R.string.ta_anchor_summer
    SeasonAnchor.AUTUMN -> R.string.ta_anchor_autumn
    SeasonAnchor.MATING_START -> R.string.ta_anchor_mating_start
    SeasonAnchor.MATING_END -> R.string.ta_anchor_mating_end
    SeasonAnchor.LAMBING_START -> R.string.ta_anchor_lambing_start
    SeasonAnchor.EID_AL_ADHA -> R.string.ta_anchor_eid_al_adha
}

/** Couvre les clés du repository assistant ET du port financier et du socle commun. */
@StringRes
fun errorResOf(messageKey: String?): Int = when (messageKey) {
    "ta_err_source" -> R.string.ta_err_source
    "ta_err_cost" -> R.string.ta_err_cost
    "ta_err_label" -> R.string.ta_err_label
    "ta_err_steps" -> R.string.ta_err_steps
    "ta_err_title" -> R.string.ta_err_title
    "ta_err_name" -> R.string.ta_err_name
    "ta_err_notfound" -> R.string.ta_err_notfound
    "error_amount_positive" -> R.string.ta_err_cost
    "error_label_required" -> R.string.ta_err_label
    "error_date_future" -> R.string.ta_err_date_future
    else -> R.string.ta_err_unexpected
}

@StringRes
fun messageResOf(messageKey: String?): Int = when (messageKey) {
    "ta_msg_done" -> R.string.ta_msg_done
    "ta_msg_skipped" -> R.string.ta_msg_skipped
    "ta_msg_reopened" -> R.string.ta_msg_reopened
    else -> R.string.ta_saved
}

// ==================== Petits composants ====================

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
fun dateText(date: LocalDate): String = Formatters.date(date, Locale.getDefault())

/** Résumé localisé d'une récurrence (les 8 formes du contrat de domaine). */
@Composable
fun recurrenceText(recurrence: TaskRecurrence): String {
    val locale = Locale.getDefault()
    return when (recurrence) {
        TaskRecurrence.Daily -> stringResource(R.string.ta_freq_daily)
        is TaskRecurrence.Once -> stringResource(
            R.string.ta_rec_summary_once,
            Formatters.date(LocalDate.ofEpochDay(recurrence.epochDay), locale),
        )
        is TaskRecurrence.Weekly -> {
            val days = recurrence.days.filter { it in 1..7 }.sorted().joinToString(", ") {
                DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale)
            }
            stringResource(R.string.ta_rec_summary_weekly, days)
        }
        is TaskRecurrence.Monthly -> stringResource(R.string.ta_rec_summary_monthly, recurrence.day)
        is TaskRecurrence.EveryNMonths -> stringResource(
            R.string.ta_rec_summary_nmonths,
            recurrence.months,
            Month.of(recurrence.anchorMonth.coerceIn(1, 12)).getDisplayName(TextStyle.SHORT, locale),
            recurrence.day,
        )
        is TaskRecurrence.Yearly -> stringResource(
            R.string.ta_rec_summary_yearly,
            Month.of(recurrence.month.coerceIn(1, 12)).getDisplayName(TextStyle.SHORT, locale),
            recurrence.day,
        )
        is TaskRecurrence.Seasonal -> stringResource(
            R.string.ta_rec_summary_seasonal,
            stringResource(anchorLabelRes(recurrence.anchor)),
            recurrence.offsetDays,
        )
    }
}

/** Args de suggestion formatés (nombres localisés, jamais de "30.0" brut). */
@Composable
fun suggestionArgs(args: List<Any>): Array<Any> {
    val locale = Locale.getDefault()
    return args.map { arg ->
        when (arg) {
            is Double -> Formatters.number(arg, locale, 1)
            is Float -> Formatters.number(arg.toDouble(), locale, 1)
            else -> arg
        }
    }.toTypedArray()
}

// ==================== Personnel ====================

@Composable
fun WorkerDialog(
    onConfirm: (name: String, role: WorkerRole, phone: String?, notes: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(WorkerRole.SHEPHERD) }
    val validName = TaskInput.workerName(name) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ta_new_worker)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.ta_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.ta_phone)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.ta_notes)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(stringResource(R.string.ta_role), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                WorkerRole.entries.forEach { candidate ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioButton(selected = role == candidate, onClick = { role = candidate })
                        Text(stringResource(roleLabelRes(candidate)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = validName, onClick = { onConfirm(name.trim(), role, TaskInput.phone(phone), TaskInput.notes(notes)) }) {
                Text(stringResource(R.string.ta_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ta_cancel)) } },
    )
}

@Composable
fun WorkerCard(worker: TaskWorker, openCount: Int, overdueCount: Int, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(worker.name, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(roleLabelRes(worker.role)), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.ta_workload_line, worker.name, openCount, overdueCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                worker.phone?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.ta_delete)) }
        }
    }
}