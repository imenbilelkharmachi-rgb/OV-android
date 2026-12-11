package com.ovigest.feature.reports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.ovigest.core.designsystem.interop.ShareTarget
import kotlinx.coroutines.delay
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Centre de rapports : onglet Créer (assistant audience → modèle → période → périmètre →
 * options, formats PDF/CSV/JSON) + onglet Bibliothèque (recherche, filtres, aperçu,
 * partage sélecteur/WhatsApp/Gmail, duplication, archivage, épinglage, renommage,
 * suppression). Les exports CSV « rapides » historiques restent disponibles.
 * 100 % hors ligne ; partage via FileProvider applicatif (dossier reports déclaré).
 */
@Composable
fun ReportsScreen(
    onOpenReport: (String) -> Unit = {},
    viewModel: ReportsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAnimalPicker by remember { mutableStateOf(false) }
    var showLotPicker by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ReportStore.Entry?>(null) }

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
    LaunchedEffect(state.pendingOpen) {
        val fileName = state.pendingOpen ?: return@LaunchedEffect
        onOpenReport(fileName)
        viewModel.consumeOpen()
    }

    Column(Modifier.fillMaxSize()) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        TabRow(selectedTabIndex = state.tab) {
            Tab(selected = state.tab == 0, onClick = { viewModel.selectTab(0) }, text = { Text(stringResource(R.string.reports_tab_create)) })
            Tab(selected = state.tab == 1, onClick = { viewModel.selectTab(1) }, text = { Text(stringResource(R.string.reports_tab_library)) })
        }
        if (state.tab == 0) {
            CreateTab(state, viewModel, onPickAnimal = { showAnimalPicker = true }, onPickLot = { showLotPicker = true })
        } else {
            LibraryTab(
                state = state,
                viewModel = viewModel,
                onRename = { renameTarget = it },
                onDelete = { deleteTarget = it },
            )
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
    if (showLotPicker) {
        SelectorDialog(
            title = stringResource(R.string.reports_choose_lot),
            options = state.lotOptions,
            selectedId = state.selectedLotId,
            allowNone = true,
            onSelect = { id -> viewModel.selectLot(id); showLotPicker = false },
            onDismiss = { showLotPicker = false },
        )
    }
    renameTarget?.let { entry ->
        RenameDialog(
            initial = entry.title,
            onConfirm = { viewModel.rename(entry.fileName, it); renameTarget = null },
            onDismiss = { renameTarget = null },
        )
    }
    deleteTarget?.let { name ->
        ConfirmDialog(
            title = stringResource(R.string.reports_delete_title),
            message = stringResource(R.string.reports_delete_message),
            onConfirm = { viewModel.delete(name); deleteTarget = null },
            onDismiss = { deleteTarget = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTab(
    state: ReportsUiState,
    viewModel: ReportsViewModel,
    onPickAnimal: () -> Unit,
    onPickLot: () -> Unit,
) {
    val request = state.request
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
        item(key = "audience") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reports_audience_label), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportAudience.entries.forEach { audience ->
                            FilterChip(
                                selected = state.audience == audience,
                                onClick = { viewModel.selectAudience(audience) },
                                label = { Text(audienceLabel(audience)) },
                            )
                        }
                    }
                    Text(
                        audienceDescription(state.audience),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "composer") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reports_pro_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(DS.string.report_type_label), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.audience.types.forEach { type ->
                            FilterChip(
                                selected = state.reportType == type,
                                onClick = { viewModel.selectType(type) },
                                label = { Text(typeLabel(type)) },
                            )
                        }
                    }
                    if (request.usesPeriod()) {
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
                    }
                    if (request.needsAnimal()) {
                        val selectedCode = state.animalOptions.firstOrNull { it.first == state.selectedAnimalId }?.second
                        OutlinedButton(onClick = onPickAnimal, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedCode ?: stringResource(R.string.reports_choose_animal))
                        }
                    }
                    if (request.supportsLot()) {
                        val selectedLot = state.lotOptions.firstOrNull { it.first == state.selectedLotId }?.second
                        OutlinedButton(onClick = onPickLot, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedLot ?: stringResource(R.string.reports_choose_lot))
                        }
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
                }
            }
        }
        item(key = "options") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.reports_options_title), style = MaterialTheme.typography.titleMedium)
                    OptionSwitch(stringResource(R.string.reports_opt_charts), state.options.includeCharts) { v -> viewModel.setOptions { it.copy(includeCharts = v) } }
                    OptionSwitch(stringResource(R.string.reports_opt_photos), state.options.includePhotos) { v -> viewModel.setOptions { it.copy(includePhotos = v) } }
                    OptionSwitch(stringResource(R.string.reports_opt_insights), state.options.includeInsights) { v -> viewModel.setOptions { it.copy(includeInsights = v) } }
                    OptionSwitch(stringResource(R.string.reports_opt_compare), state.options.includeComparisons) { v -> viewModel.setOptions { it.copy(includeComparisons = v) } }
                    OptionSwitch(stringResource(R.string.reports_opt_confidential), state.options.confidential) { v -> viewModel.setOptions { it.copy(confidential = v) } }
                    OutlinedTextField(
                        value = state.options.recipientName.orEmpty(),
                        onValueChange = { v -> viewModel.setOptions { it.copy(recipientName = v.ifBlank { null }) } },
                        label = { Text(stringResource(R.string.reports_recipient_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.options.signerName.orEmpty(),
                        onValueChange = { v -> viewModel.setOptions { it.copy(signerName = v.ifBlank { null }) } },
                        label = { Text(stringResource(R.string.reports_signer_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = viewModel::generate,
                        enabled = !state.busy && (!request.needsAnimal() || state.selectedAnimalId != null),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(DS.string.generate))
                    }
                }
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
        item(key = "hint") {
            Text(
                stringResource(R.string.reports_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryTab(
    state: ReportsUiState,
    viewModel: ReportsViewModel,
    onRename: (ReportStore.Entry) -> Unit,
    onDelete: (String) -> Unit,
) {
    val context = LocalContext.current
    val entries = state.visibleLibrary
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.libraryQuery,
            onValueChange = viewModel::setLibraryQuery,
            label = { Text(stringResource(R.string.reports_lib_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            FilterChip(
                selected = state.audienceFilter == null,
                onClick = { viewModel.setAudienceFilter(null) },
                label = { Text(stringResource(R.string.reports_lib_filter_all)) },
            )
            ReportAudience.entries.forEach { audience ->
                FilterChip(
                    selected = state.audienceFilter == audience,
                    onClick = { viewModel.setAudienceFilter(if (state.audienceFilter == audience) null else audience) },
                    label = { Text(audienceLabel(audience)) },
                )
            }
            FilterChip(
                selected = state.showArchived,
                onClick = { viewModel.setShowArchived(!state.showArchived) },
                label = { Text(stringResource(R.string.reports_lib_archived_show)) },
            )
        }
        if (entries.isEmpty()) {
            EmptyText(stringResource(R.string.reports_lib_empty))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(entries, key = { it.fileName }) { entry ->
                    LibraryCard(entry, state.busy, viewModel, context, onRename, onDelete)
                }
            }
        }
    }
}

@Composable
private fun LibraryCard(
    entry: ReportStore.Entry,
    busy: Boolean,
    viewModel: ReportsViewModel,
    context: Context,
    onRename: (ReportStore.Entry) -> Unit,
    onDelete: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isPdf = entry.format == ReportFormat.PDF || entry.fileName.endsWith(".pdf", ignoreCase = true)
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val badges = buildList {
                entry.type?.let { add(typeLabel(it)) } ?: add(stringResource(R.string.reports_lib_legacy))
                entry.audience?.let { add(audienceLabel(it)) }
                entry.format?.let { add(it.name) }
                if (entry.archived) add(stringResource(R.string.reports_lib_archived_badge))
                if (entry.pinned) add(stringResource(R.string.reports_lib_pinned_badge))
            }
            Text(
                badges.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            val dateStr = Formatters.date(
                Instant.ofEpochMilli(entry.createdAtEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate(),
                Locale.getDefault(),
            )
            Text(
                dateStr + " · " + Formatter.formatFileSize(context, entry.sizeBytes) +
                    (if (entry.shareCount > 0) " · " + stringResource(R.string.reports_lib_shares, entry.shareCount) else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isPdf) {
                    TextButton(onClick = { viewModel.openReport(entry.fileName) }, enabled = !busy) {
                        Icon(Icons.Filled.Visibility, contentDescription = null)
                        Text(stringResource(R.string.reports_lib_open), Modifier.padding(start = 4.dp))
                    }
                }
                TextButton(onClick = { viewModel.shareEntry(entry.fileName) }, enabled = !busy) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text(stringResource(R.string.reports_history_share), Modifier.padding(start = 4.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.reports_lib_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reports_preview_share_whatsapp)) },
                            onClick = { menuOpen = false; viewModel.shareEntryTo(entry.fileName, ShareTarget.WHATSAPP) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reports_preview_share_gmail)) },
                            onClick = { menuOpen = false; viewModel.shareEntryTo(entry.fileName, ShareTarget.GMAIL) },
                        )
                        if (entry.request != null) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                text = { Text(stringResource(R.string.reports_lib_duplicate)) },
                                onClick = { menuOpen = false; viewModel.duplicate(entry.fileName) },
                            )
                        }
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                            text = { Text(stringResource(if (entry.pinned) R.string.reports_lib_unpin else R.string.reports_lib_pin)) },
                            onClick = { menuOpen = false; viewModel.setPinned(entry.fileName, !entry.pinned) },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(if (entry.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, contentDescription = null) },
                            text = { Text(stringResource(if (entry.archived) R.string.reports_lib_unarchive else R.string.reports_lib_archive)) },
                            onClick = { menuOpen = false; viewModel.setArchived(entry.fileName, !entry.archived) },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            text = { Text(stringResource(R.string.reports_lib_rename)) },
                            onClick = { menuOpen = false; onRename(entry) },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            text = { Text(stringResource(DS.string.delete)) },
                            onClick = { menuOpen = false; onDelete(entry.fileName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RenameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reports_lib_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.reports_lib_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(DS.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DS.string.cancel)) } },
    )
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
    ReportType.STAFF_ACTIVITY -> stringResource(R.string.reports_type_staff)
    ReportType.BUYER_SHEET -> stringResource(R.string.reports_type_buyer_sheet)
    ReportType.SUPPLIER_REVIEW -> stringResource(R.string.reports_type_supplier)
    ReportType.FARM_CATALOG -> stringResource(R.string.reports_type_catalog)
    ReportType.FARM_OVERVIEW -> stringResource(R.string.reports_type_overview)
    ReportType.NUTRITION -> stringResource(R.string.reports_type_nutrition)
}

@Composable
private fun audienceLabel(audience: ReportAudience): String = when (audience) {
    ReportAudience.MANAGER -> stringResource(R.string.reports_aud_manager)
    ReportAudience.VETERINARIAN -> stringResource(R.string.reports_aud_vet)
    ReportAudience.STAFF -> stringResource(R.string.reports_aud_staff)
    ReportAudience.BUYER -> stringResource(R.string.reports_aud_buyer)
    ReportAudience.SUPPLIER -> stringResource(R.string.reports_aud_supplier)
    ReportAudience.PUBLIC -> stringResource(R.string.reports_aud_public)
}

@Composable
private fun audienceDescription(audience: ReportAudience): String = when (audience) {
    ReportAudience.MANAGER -> stringResource(R.string.reports_aud_manager_desc)
    ReportAudience.VETERINARIAN -> stringResource(R.string.reports_aud_vet_desc)
    ReportAudience.STAFF -> stringResource(R.string.reports_aud_staff_desc)
    ReportAudience.BUYER -> stringResource(R.string.reports_aud_buyer_desc)
    ReportAudience.SUPPLIER -> stringResource(R.string.reports_aud_supplier_desc)
    ReportAudience.PUBLIC -> stringResource(R.string.reports_aud_public_desc)
}

@Composable
private fun periodLabel(period: ReportPeriod): String = when (period) {
    ReportPeriod.MONTH -> stringResource(DS.string.period_month)
    ReportPeriod.LAST_30 -> stringResource(DS.string.period_30d)
    ReportPeriod.QUARTER -> stringResource(R.string.reports_period_quarter)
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