package com.ovigest.feature.reports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DS
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import kotlinx.coroutines.delay
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Écran Rapports : exports CSV « rapides » (cheptel, transactions, alertes) + compositeur
 * professionnel (7 types × CSV/JSON/PDF, période, historique re-partageable).
 * La carte de conseils contextuelle (AdviceModule.REPORTS) est injectée par l'app — aucune
 * duplication ici. Partage via le sélecteur Android (FileProvider applicatif, dossier reports
 * déjà déclaré dans file_paths.xml). 100 % hors ligne.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(viewModel: ReportsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAnimalPicker by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.errorKey) {
        if (state.errorKey != null) { delay(4000); viewModel.clearError() }
    }
    LaunchedEffect(state.messageKey) {
        if (state.messageKey != null) { delay(4000); viewModel.clearMessage() }
    }
    LaunchedEffect(state.pendingShare) {
        val file = state.pendingShare ?: return@LaunchedEffect
        if (!shareCsv(context, file)) viewModel.shareFailed()
        viewModel.consumeShare()
    }
    LaunchedEffect(state.pendingExport) {
        val exported = state.pendingExport ?: return@LaunchedEffect
        val ok = try {
            context.startActivity(viewModel.shareIntent(exported)); true
        } catch (_: ActivityNotFoundException) {
            false
        }
        if (!ok) viewModel.shareFailed()
        viewModel.consumeExport()
    }

    Column(Modifier.fillMaxSize()) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "subtitle") {
                Text(
                    stringResource(R.string.reports_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "feedback") {
                ErrorText(state.errorKey)
                state.messageKey?.let { key ->
                    val text = if (key == "reports_exported") {
                        stringResource(R.string.reports_exported, state.messageArgs.getOrElse(0) { "" })
                    } else {
                        key
                    }
                    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
            }

            item(key = "quick_title") { SectionTitle(stringResource(R.string.reports_quick_title)) }
            item(key = "animals") {
                ExportCard(
                    title = stringResource(R.string.reports_animals_title),
                    description = stringResource(R.string.reports_animals_desc),
                    count = state.animalCount,
                    busy = state.busy,
                    onExport = viewModel::exportAnimals,
                )
            }
            item(key = "transactions") {
                ExportCard(
                    title = stringResource(R.string.reports_transactions_title),
                    description = stringResource(R.string.reports_transactions_desc),
                    count = state.transactionCount,
                    busy = state.busy,
                    onExport = viewModel::exportTransactions,
                )
            }
            item(key = "alerts") {
                ExportCard(
                    title = stringResource(R.string.reports_alerts_title),
                    description = stringResource(R.string.reports_alerts_desc),
                    count = state.alertCount,
                    busy = state.busy,
                    onExport = viewModel::exportAlerts,
                )
            }

            item(key = "pro") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.reports_pro_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.reports_pro_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(stringResource(DS.string.report_type_label), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportType.entries.forEach { type ->
                                FilterChip(
                                    selected = state.reportType == type,
                                    onClick = { viewModel.selectType(type) },
                                    label = { Text(typeLabel(type)) },
                                )
                            }
                        }
                        Text(stringResource(DS.string.period), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportPeriod.entries.forEach { period ->
                                FilterChip(
                                    selected = state.period == period,
                                    onClick = { viewModel.selectPeriod(period) },
                                    label = { Text(periodLabel(period)) },
                                )
                            }
                        }
                        if (state.period == ReportPeriod.CUSTOM) {
                            DatePickerField(stringResource(DS.string.label_from), state.customFrom, viewModel::setCustomFrom)
                            DatePickerField(stringResource(DS.string.label_to), state.customTo, viewModel::setCustomTo)
                        }
                        Text(stringResource(R.string.reports_format_label), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportFormat.entries.forEach { format ->
                                FilterChip(
                                    selected = state.reportFormat == format,
                                    onClick = { viewModel.selectFormat(format) },
                                    label = { Text(format.name) },
                                )
                            }
                        }
                        if (state.reportType == ReportType.ANIMAL_DOSSIER) {
                            val selectedCode = state.animalOptions.firstOrNull { it.first == state.selectedAnimalId }?.second
                            OutlinedButton(onClick = { showAnimalPicker = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(selectedCode ?: stringResource(R.string.reports_choose_animal))
                            }
                        }
                        Button(onClick = viewModel::exportReport, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(DS.string.generate))
                        }
                    }
                }
            }

            item(key = "history_title") { SectionTitle(stringResource(R.string.reports_history_title)) }
            if (state.history.isEmpty()) {
                item(key = "history_empty") { EmptyText(stringResource(R.string.reports_history_empty)) }
            }
            items(state.history, key = { it.fileName }) { info ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(info.fileName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                Formatters.date(
                                    Instant.ofEpochMilli(info.lastModifiedEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate(),
                                    Locale.getDefault(),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { viewModel.shareHistory(info.fileName) }, enabled = !state.busy) {
                            Text(stringResource(R.string.reports_history_share))
                        }
                        TextButton(onClick = { deleteTarget = info.fileName }) {
                            Text(stringResource(DS.string.delete))
                        }
                    }
                }
            }

            item(key = "hint") {
                Text(
                    stringResource(R.string.reports_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAnimalPicker) {
        SelectorDialog(
            title = stringResource(R.string.reports_choose_animal),
            options = state.animalOptions,
            selectedId = state.selectedAnimalId,
            allowNone = false,
            onSelect = { id -> viewModel.selectAnimal(id); showAnimalPicker = false },
            onDismiss = { showAnimalPicker = false },
        )
    }
    deleteTarget?.let { name ->
        ConfirmDialog(
            title = stringResource(R.string.reports_delete_title),
            message = stringResource(R.string.reports_delete_message),
            onConfirm = { viewModel.deleteHistory(name); deleteTarget = null },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun typeLabel(type: ReportType): String = when (type) {
    ReportType.ZOOTECH -> stringResource(DS.string.report_zootech)
    ReportType.HEALTH -> stringResource(DS.string.report_health)
    ReportType.ECONOMICS -> stringResource(DS.string.report_economics)
    ReportType.PRODUCTION -> stringResource(DS.string.report_production)
    ReportType.ANIMAL_DOSSIER -> stringResource(R.string.reports_type_dossier)
    ReportType.SANITARY_REGISTER -> stringResource(R.string.reports_type_register)
    ReportType.FLOCK_INVENTORY -> stringResource(R.string.reports_type_inventory)
}

@Composable
private fun periodLabel(period: ReportPeriod): String = when (period) {
    ReportPeriod.MONTH -> stringResource(DS.string.period_month)
    ReportPeriod.LAST_30 -> stringResource(DS.string.period_30d)
    ReportPeriod.YEAR -> stringResource(DS.string.period_year)
    ReportPeriod.CUSTOM -> stringResource(R.string.reports_period_custom)
}

@Composable
private fun ExportCard(title: String, description: String, count: Int, busy: Boolean, onExport: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (count == 0) {
                EmptyText(stringResource(R.string.reports_empty))
            } else {
                Text(stringResource(R.string.reports_count, count), style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = onExport, enabled = !busy && count > 0) {
                Text(stringResource(R.string.reports_export_share))
            }
        }
    }
}

/** Partage ACTION_SEND via FileProvider applicatif (grant lecture temporaire, aucun envoi réseau). */
private fun shareCsv(context: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, file.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (_: IllegalArgumentException) {
    false
} catch (_: ActivityNotFoundException) {
    false
}