package com.ovigest.feature.flock

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import com.ovigest.core.zootech.AgeClass
import java.time.LocalDate
import java.util.Locale
import com.ovigest.feature.flock.R as FlockR

/**
 * LOT SORTIES Cheptel — onglet « Sorties » : KPI (mortalité / réforme via MortalityMetrics),
 * répartition causes / classes d'âge / tendance mensuelle, registre avec annulation, et
 * dialogue d'enregistrement (animal vivant, nature, cause, date ISO, notes).
 * Autonome : n'utilise que M3 + EmptyText/SelectorDialog (signatures vérifiées) + chaînes neuves.
 */
@Composable
fun FlockExitsTab(viewModel: FlockExitsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showRecord by remember { mutableStateOf(false) }
    var undoTarget by remember { mutableStateOf<FlockExitAnalytics.ExitRow?>(null) }

    LaunchedEffect(state.savedTick) { if (state.savedTick > 0) showRecord = false }

    when {
        state.loading -> androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize(), Alignment.Center,
        ) { CircularProgressIndicator() }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            item {
                Button(onClick = { showRecord = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(FlockR.string.flock_exits_record))
                }
            }
            item { KpiCard(state.summary) }
            item { SectionTitle(stringResource(FlockR.string.flock_exits_section_causes)) }
            item { CausesCard(state.summary) }
            item { SectionTitle(stringResource(FlockR.string.flock_exits_section_age)) }
            item { AgeCard(state.summary) }
            item { SectionTitle(stringResource(FlockR.string.flock_exits_section_monthly)) }
            item { MonthlyCard(state.summary) }
            item { SectionTitle(stringResource(FlockR.string.flock_exits_section_registry)) }
            if (state.rows.isEmpty()) {
                item { EmptyText(stringResource(FlockR.string.flock_exits_empty)) }
            } else {
                items(state.rows, key = { it.exit.id }) { row ->
                    ExitRowCard(row, onUndo = { undoTarget = row })
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showRecord) {
        RecordExitDialog(
            animals = state.aliveAnimals,
            errorKey = state.errorKey,
            onDismiss = { showRecord = false; viewModel.clearError() },
            onConfirm = { animalId, kind, date, cause, notes ->
                viewModel.recordExit(animalId, kind, date, cause, notes)
            },
        )
    }

    undoTarget?.let { row ->
        AlertDialog(
            onDismissRequest = { undoTarget = null },
            title = { Text(stringResource(FlockR.string.flock_exits_undo_title)) },
            text = { Text(stringResource(FlockR.string.flock_exits_undo_message, row.animalCode)) },
            confirmButton = {
                TextButton(onClick = { viewModel.undoExit(row.exit.id); undoTarget = null }) {
                    Text(stringResource(FlockR.string.flock_exits_undo_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { undoTarget = null }) {
                    Text(stringResource(FlockR.string.flock_exits_cancel))
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun KpiCard(summary: FlockExitAnalytics.ExitSummary?) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(FlockR.string.flock_exits_kpi_mortality) + ": " + fmtPct(summary?.mortalityPercent),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(FlockR.string.flock_exits_kpi_culling) + ": " + fmtPct(summary?.cullingPercent),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(FlockR.string.flock_exits_kpi_avg_pop) + ": " + fmtNum(summary?.averagePopulation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(FlockR.string.flock_exits_kpi_total) + ": " + (summary?.total ?: 0) +
                    "  ·  " + stringResource(FlockR.string.flock_exits_deaths) + ": " + (summary?.deaths ?: 0) +
                    "  ·  " + stringResource(FlockR.string.flock_exits_cullings) + ": " + (summary?.cullings ?: 0) +
                    "  ·  " + stringResource(FlockR.string.flock_exits_losses) + ": " + (summary?.losses ?: 0),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CausesCard(summary: FlockExitAnalytics.ExitSummary?) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val causes = summary?.byCause.orEmpty()
            if (causes.isEmpty()) {
                Text("—", style = MaterialTheme.typography.bodySmall)
            } else {
                causes.forEach { cc ->
                    val label = cc.cause?.let { stringResource(causeLabel(it)) }
                        ?: stringResource(FlockR.string.flock_exits_no_cause)
                    Text("$label : ${cc.count}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AgeCard(summary: FlockExitAnalytics.ExitSummary?) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val byAge = summary?.byAgeClass.orEmpty()
            if (byAge.isEmpty() && (summary?.unknownAgeCount ?: 0) == 0) {
                Text("—", style = MaterialTheme.typography.bodySmall)
            } else {
                AgeClass.entries.forEach { ac ->
                    val n = byAge[ac] ?: 0
                    if (n > 0) Text("${stringResource(ageClassLabel(ac))} : $n", style = MaterialTheme.typography.bodySmall)
                }
                val unknown = summary?.unknownAgeCount ?: 0
                if (unknown > 0) {
                    Text(
                        stringResource(FlockR.string.flock_exits_age_unknown) + ": $unknown",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyCard(summary: FlockExitAnalytics.ExitSummary?) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val monthly = summary?.monthly.orEmpty()
            if (monthly.isEmpty()) {
                Text("—", style = MaterialTheme.typography.bodySmall)
            } else {
                monthly.forEach { m ->
                    Text(
                        "${m.month} : ${m.total}  ·  " +
                            stringResource(FlockR.string.flock_exits_deaths) + ": ${m.deaths}  ·  " +
                            stringResource(FlockR.string.flock_exits_cullings) + ": ${m.cullings}  ·  " +
                            stringResource(FlockR.string.flock_exits_losses) + ": ${m.losses}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExitRowCard(row: FlockExitAnalytics.ExitRow, onUndo: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.animalCode,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                AssistChip(onClick = {}, label = { Text(stringResource(kindLabel(row.exit.kind))) })
            }
            Text(
                listOfNotNull(
                    row.exit.exitDate.toString(),
                    row.exit.cause?.let { stringResource(causeLabel(it)) },
                    row.lotName,
                    row.ageAtExitDays?.let { stringResource(FlockR.string.flock_exits_age_days, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.exit.notes?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onUndo) { Text(stringResource(FlockR.string.flock_exits_undo)) }
        }
    }
}

@Composable
private fun RecordExitDialog(
    animals: List<com.ovigest.core.domain.model.Animal>,
    errorKey: String?,
    onDismiss: () -> Unit,
    onConfirm: (String, ExitKind, LocalDate, ExitCause?, String?) -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf(ExitKind.DEATH) }
    var cause by remember { mutableStateOf<ExitCause?>(null) }
    var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
    var notes by remember { mutableStateOf("") }
    var animalPicker by remember { mutableStateOf(false) }
    var kindPicker by remember { mutableStateOf(false) }
    var causePicker by remember { mutableStateOf(false) }

    val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
    val valid = animalId != null && date != null && !date.isAfter(LocalDate.now())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(FlockR.string.flock_exits_record_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { animalPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(FlockR.string.flock_exits_animal) + ": " +
                            (animals.firstOrNull { it.id == animalId }?.internalCode ?: "—"),
                    )
                }
                OutlinedButton(onClick = { kindPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(FlockR.string.flock_exits_kind) + ": " + stringResource(kindLabel(kind)))
                }
                OutlinedButton(onClick = { causePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(FlockR.string.flock_exits_cause) + ": " +
                            (cause?.let { stringResource(causeLabel(it)) } ?: stringResource(FlockR.string.flock_exits_cause_none)),
                    )
                }
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = { Text(stringResource(FlockR.string.flock_exits_date)) },
                    singleLine = true,
                    isError = date == null || date.isAfter(LocalDate.now()),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(FlockR.string.flock_exits_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorKey != null) {
                    Text(
                        stringResource(errorLabel(errorKey)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val id = animalId ?: return@TextButton
                    val d = date ?: return@TextButton
                    onConfirm(id, kind, d, cause, notes.trim().ifBlank { null })
                },
            ) { Text(stringResource(FlockR.string.flock_exits_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(FlockR.string.flock_exits_cancel)) } },
    )

    if (animalPicker) {
        SelectorDialog(
            stringResource(FlockR.string.flock_exits_animal),
            animals.map { it.id to it.internalCode },
            animalId,
            false,
            { id -> animalId = id },
            { animalPicker = false },
        )
    }
    if (kindPicker) {
        SelectorDialog(
            stringResource(FlockR.string.flock_exits_kind),
            ExitKind.entries.map { it.name to stringResource(kindLabel(it)) },
            kind.name,
            false,
            { name -> name?.let { kind = ExitKind.valueOf(it) } },
            { kindPicker = false },
        )
    }
    if (causePicker) {
        SelectorDialog(
            stringResource(FlockR.string.flock_exits_cause),
            ExitCause.entries.map { it.name to stringResource(causeLabel(it)) },
            cause?.name,
            true,
            { name -> cause = name?.let(ExitCause::valueOf) },
            { causePicker = false },
        )
    }
}

@StringRes
private fun kindLabel(kind: ExitKind): Int = when (kind) {
    ExitKind.DEATH -> FlockR.string.flock_exit_kind_death
    ExitKind.CULLING -> FlockR.string.flock_exit_kind_culling
    ExitKind.LOSS -> FlockR.string.flock_exit_kind_loss
}

@StringRes
private fun causeLabel(cause: ExitCause): Int = when (cause) {
    ExitCause.DISEASE -> FlockR.string.flock_exit_cause_disease
    ExitCause.PARASITES -> FlockR.string.flock_exit_cause_parasites
    ExitCause.LAMBING_COMPLICATION -> FlockR.string.flock_exit_cause_lambing
    ExitCause.METABOLIC -> FlockR.string.flock_exit_cause_metabolic
    ExitCause.PREDATION -> FlockR.string.flock_exit_cause_predation
    ExitCause.ACCIDENT -> FlockR.string.flock_exit_cause_accident
    ExitCause.POISONING -> FlockR.string.flock_exit_cause_poisoning
    ExitCause.AGE -> FlockR.string.flock_exit_cause_age
    ExitCause.INFERTILITY -> FlockR.string.flock_exit_cause_infertility
    ExitCause.LOW_PRODUCTION -> FlockR.string.flock_exit_cause_low_production
    ExitCause.MASTITIS -> FlockR.string.flock_exit_cause_mastitis
    ExitCause.LAMENESS -> FlockR.string.flock_exit_cause_lameness
    ExitCause.DENTITION -> FlockR.string.flock_exit_cause_dentition
    ExitCause.OTHER -> FlockR.string.flock_exit_cause_other
    ExitCause.UNKNOWN -> FlockR.string.flock_exit_cause_unknown
}

@StringRes
private fun ageClassLabel(ac: AgeClass): Int = when (ac) {
    AgeClass.SUCKLING -> FlockR.string.flock_exit_age_suckling
    AgeClass.WEANED -> FlockR.string.flock_exit_age_weaned
    AgeClass.HOGGET -> FlockR.string.flock_exit_age_hogget
    AgeClass.YEARLING -> FlockR.string.flock_exit_age_yearling
    AgeClass.ADULT -> FlockR.string.flock_exit_age_adult
    AgeClass.AGED -> FlockR.string.flock_exit_age_aged
}

@StringRes
private fun errorLabel(key: String): Int = when (key) {
    "error_animal_not_found" -> FlockR.string.flock_exits_err_animal
    "error_date_future" -> FlockR.string.flock_exits_err_date
    "error_not_found" -> FlockR.string.flock_exits_err_generic
    else -> FlockR.string.flock_exits_err_generic
}

private fun fmtPct(v: Double?): String =
    v?.let { String.format(Locale.getDefault(), "%.1f %%", it) } ?: "—"

private fun fmtNum(v: Double?): String =
    v?.let { String.format(Locale.getDefault(), "%.1f", it) } ?: "—"