package com.ovigest.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.backup.BackupDomain
import com.ovigest.core.backup.BackupKind
import com.ovigest.core.backup.BackupRecord
import com.ovigest.core.backup.RestoreSelection
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** LOT 1 — Sauvegarde & restauration : création, import, vérification, restauration, automatisation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locale = Locale.getDefault()
    var creatingIncremental by remember { mutableStateOf<Boolean?>(null) }
    var passwordTarget by remember { mutableStateOf<Pair<BackupRecord, Boolean>?>(null) } // record to verifyMode
    var deleting by remember { mutableStateOf<BackupRecord?>(null) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::setPendingExternal)
    }
    LaunchedEffect(state.share) {
        state.share?.let { record ->
            context.startActivity(viewModel.shareIntent(record))
            viewModel.clearShare()
        }
    }
    LaunchedEffect(state.messageKey) {
        if (state.messageKey != null) { delay(4000); viewModel.clearMessage() }
    }
    LaunchedEffect(state.errorKey) {
        if (state.errorKey != null) { delay(5000); viewModel.clearError() }
    }
    Column(Modifier.fillMaxSize()) {
        ErrorText(state.errorKey)
        state.messageKey?.let { key ->
            Text(
                text = messageText(key, state.messageArgs),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.backup_auto_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(checked = state.autoEnabled, onCheckedChange = viewModel::setAuto)
                        }
                        Text(stringResource(R.string.backup_auto_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            stringResource(
                                R.string.backup_last_auto,
                                state.lastAutoAtEpochMillis?.let {
                                    Formatters.date(LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()), locale)
                                } ?: stringResource(R.string.backup_never),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { creatingIncremental = false }, enabled = !state.busy) { Text(stringResource(R.string.backup_create_full)) }
                    OutlinedButton(onClick = { creatingIncremental = true }, enabled = !state.busy) { Text(stringResource(R.string.backup_create_incremental)) }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, enabled = !state.busy) { Text(stringResource(R.string.backup_import)) }
                }
                SectionTitle(stringResource(R.string.backup_history))
                if (state.history.isEmpty()) EmptyText(stringResource(R.string.backup_empty))
            }
            items(state.history, key = { it.id }) { record ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Text(record.fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                            AssistChip(onClick = {}, label = { Text(stringResource(kindLabel(record.kind))) })
                        }
                        Text(
                            Formatters.date(LocalDate.ofInstant(record.createdAt, ZoneId.systemDefault()), locale) +
                                " · ${record.sizeBytes / 1024} Ko · SHA-256 ${record.sha256.take(8)}…",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { passwordTarget = record to false }, enabled = !state.busy) { Text(stringResource(R.string.backup_restore)) }
                            TextButton(onClick = { passwordTarget = record to true }, enabled = !state.busy) { Text(stringResource(R.string.backup_verify)) }
                            TextButton(onClick = { viewModel.share(record) }) { Text(stringResource(R.string.backup_share)) }
                            TextButton(onClick = { deleting = record }) { Text(stringResource(R.string.backup_delete)) }
                        }
                    }
                }
            }
        }
    }
    creatingIncremental?.let { incremental ->
        PasswordDialog(
            title = stringResource(R.string.backup_password_title),
            hint = stringResource(R.string.backup_password_label),
            allowEmpty = false,
            onConfirm = { password -> viewModel.createBackup(password, incremental); creatingIncremental = null },
            onDismiss = { creatingIncremental = null },
        )
    }
    passwordTarget?.let { (record, verifyMode) ->
        PasswordDialog(
            title = stringResource(R.string.backup_password_restore_title),
            hint = stringResource(R.string.backup_password_restore_hint),
            allowEmpty = true,
            onConfirm = { password ->
                if (verifyMode) viewModel.verifyLocal(record, password) else viewModel.inspectLocal(record, password)
                passwordTarget = null
            },
            onDismiss = { passwordTarget = null },
        )
    }
    // CORRECTIF — Import d'une archive EXTERNE (SAF) : l'Uri sélectionnée est portée par
    // l'état du ViewModel (pendingExternalUri). On demande le mot de passe (vide autorisé =
    // archive liée à l'appareil), puis on inspecte l'archive via le flux commun. Le dialogue
    // se ferme au confirm (même pattern que les archives locales) : une erreur éventuelle
    // devient visible dans l'écran ; en cas de succès, state.pending alimente le
    // RestoreDialog partagé (source locale ou externe). L'annulation purge l'Uri en attente.
    state.pendingExternalUri?.let { uri ->
        PasswordDialog(
            title = stringResource(R.string.backup_password_restore_title),
            hint = stringResource(R.string.backup_password_restore_hint),
            allowEmpty = true,
            onConfirm = { password ->
                viewModel.inspectExternal(uri, password)
                viewModel.clearPendingExternal()
            },
            onDismiss = viewModel::clearPendingExternal,
        )
    }
    state.pending?.let { pending ->
        RestoreDialog(
            pending = pending,
            busy = state.busy,
            onConfirm = { selection -> viewModel.confirmRestore(selection) },
            onDismiss = viewModel::cancelPending,
        )
    }
    deleting?.let { record ->
        ConfirmDialog(
            stringResource(R.string.backup_delete),
            stringResource(R.string.backup_delete_message, record.fileName),
            { viewModel.delete(record) },
            { deleting = null },
        )
    }
}

@Composable
private fun messageText(key: String, args: List<Any>): String = when (key) {
    "backup_created" -> stringResource(R.string.backup_created)
    "backup_created_incremental" -> stringResource(R.string.backup_created_incremental)
    "backup_verified" -> stringResource(R.string.backup_verified, args.getOrElse(0) { 0 })
    "backup_restore_done" -> stringResource(R.string.backup_restore_done, args.getOrElse(0) { 0 }, args.getOrElse(1) { 0 })
    "backup_deleted" -> stringResource(R.string.backup_deleted)
    else -> key
}

private fun kindLabel(kind: BackupKind): Int = when (kind) {
    BackupKind.FULL -> R.string.backup_kind_full
    BackupKind.INCREMENTAL -> R.string.backup_kind_incremental
    BackupKind.AUTO -> R.string.backup_kind_auto
    BackupKind.PRE_RESTORE -> R.string.backup_kind_pre_restore
}

@Composable
private fun PasswordDialog(
    title: String,
    hint: String,
    allowEmpty: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(hint) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password); password = "" },
                enabled = allowEmpty || password.length >= 8,
            ) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RestoreDialog(
    pending: PendingRestore,
    busy: Boolean,
    onConfirm: (RestoreSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val header = pending.inspection.header
    val manifest = pending.inspection.manifest
    val incremental = header.kind == BackupKind.INCREMENTAL
    var full by remember { mutableStateOf(true) }
    val domains = remember { mutableStateListOf<BackupDomain>() }
    val locale = Locale.getDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_inspection_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InfoRow(stringResource(R.string.backup_inspection_kind), stringResource(kindLabel(header.kind)))
                InfoRow(
                    stringResource(R.string.backup_inspection_date),
                    Formatters.date(LocalDate.ofInstant(Instant.ofEpochMilli(header.createdAtEpochMillis), ZoneId.systemDefault()), locale),
                )
                InfoRow(stringResource(R.string.backup_inspection_schema), header.schemaVersion.toString())
                InfoRow(stringResource(R.string.backup_inspection_rows), manifest.tableRowCounts.values.sum().toString())
                InfoRow(stringResource(R.string.backup_inspection_files), manifest.fileCount.toString())
                SectionTitle(stringResource(R.string.backup_restore_mode))
                if (incremental) {
                    Text(stringResource(R.string.backup_restore_apply), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        RadioButton(selected = full, onClick = { full = true })
                        Text(stringResource(R.string.backup_restore_full), modifier = Modifier.padding(top = 12.dp))
                    }
                    if (full) {
                        Text(
                            stringResource(R.string.backup_restore_full_warning),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(Modifier.fillMaxWidth()) {
                        RadioButton(selected = !full, onClick = { full = false })
                        Text(stringResource(R.string.backup_restore_selective), modifier = Modifier.padding(top = 12.dp))
                    }
                    if (!full) {
                        Text(stringResource(R.string.backup_restore_selective_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BackupDomain.entries.forEach { domain ->
                                FilterChip(
                                    selected = domain in domains,
                                    onClick = { if (domain in domains) domains.remove(domain) else domains.add(domain) },
                                    label = { Text(stringResource(domainLabel(domain))) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (incremental || full || domains.isNotEmpty()),
                onClick = {
                    onConfirm(
                        when {
                            incremental -> RestoreSelection.ApplyIncremental
                            full -> RestoreSelection.Full
                            else -> RestoreSelection.Selective(domains.toSet())
                        },
                    )
                },
            ) { Text(stringResource(R.string.backup_restore_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun domainLabel(domain: BackupDomain): Int = when (domain) {
    BackupDomain.FLOCK -> R.string.backup_domain_flock
    BackupDomain.REPRODUCTION -> R.string.backup_domain_reproduction
    BackupDomain.GROWTH -> R.string.backup_domain_growth
    BackupDomain.HEALTH -> R.string.backup_domain_health
    BackupDomain.NUTRITION -> R.string.backup_domain_nutrition
    BackupDomain.PRODUCTION -> R.string.backup_domain_production
    BackupDomain.ECONOMICS -> R.string.backup_domain_economics
    BackupDomain.INFRASTRUCTURE -> R.string.backup_domain_infrastructure
    BackupDomain.SUPPORT -> R.string.backup_domain_support
    BackupDomain.SETTINGS -> R.string.backup_domain_settings
    BackupDomain.SYNC_HISTORY -> R.string.backup_domain_sync_history
}