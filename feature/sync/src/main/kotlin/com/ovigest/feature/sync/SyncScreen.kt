package com.ovigest.feature.sync

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.sync.SyncConflictInfo
import com.ovigest.core.sync.SyncPhase
import com.ovigest.core.sync.SyncStatus
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SyncScreen(viewModel: SyncViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val locale = Locale.getDefault()
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var resolving by remember { mutableStateOf<SyncConflictInfo?>(null) }

    // Écran maintenu allumé pendant la session (Nearby au premier plan — v1 documentée).
    DisposableEffect(state.status.busy) {
        view.keepScreenOn = state.status.busy
        onDispose { view.keepScreenOn = false }
    }

    val requiredPermissions = remember {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.NEARBY_WIFI_DEVICES,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.isNotEmpty() && grants.values.all { it }) pendingAction?.invoke()
        pendingAction = null
    }
    fun withPermissions(action: () -> Unit) {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) action() else { pendingAction = action; permissionLauncher.launch(missing.toTypedArray()) }
    }

    LaunchedEffect(state.status.errorKey) {
        if (state.status.errorKey != null) { delay(5000); viewModel.clearError() }
    }
    
    LaunchedEffect(state.resolveErrorKey) {
        if (state.resolveErrorKey != null) { delay(5000); viewModel.clearResolveError() }
    }

    Column(Modifier.fillMaxSize()) {
        ErrorText(state.status.errorKey)
        ErrorText(state.resolveErrorKey)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.sync_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.sync_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            stringResource(
                                when (state.status.mode) {
                                    SyncStatus.Mode.IDLE -> R.string.sync_mode_idle
                                    SyncStatus.Mode.ADVERTISING -> R.string.sync_mode_advertising
                                    SyncStatus.Mode.DISCOVERING -> R.string.sync_mode_discovering
                                    SyncStatus.Mode.SYNCING -> R.string.sync_mode_syncing
                                },
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        state.status.phase?.let { phase ->
                            Text(phaseText(phase), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        if (state.status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        state.status.lastReport?.let { report ->
                            Text(
                                stringResource(R.string.sync_report, report.received.applied, report.received.files, report.received.conflicts + report.sent.conflicts),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { withPermissions(viewModel::advertise) }, enabled = !state.status.busy) {
                                Text(stringResource(R.string.sync_advertise))
                            }
                            OutlinedButton(onClick = { withPermissions(viewModel::discover) }, enabled = !state.status.busy) {
                                Text(stringResource(R.string.sync_discover))
                            }
                            if (state.status.mode != SyncStatus.Mode.IDLE) {
                                TextButton(onClick = viewModel::stopAll) { Text(stringResource(R.string.sync_stop)) }
                            }
                        }
                    }
                }
                if (state.status.discovered.isNotEmpty()) SectionTitle(stringResource(R.string.sync_found))
            }
            items(state.status.discovered, key = { it.endpointId }) { device ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp)) {
                        Text(device.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Button(onClick = { viewModel.connect(device.endpointId) }) { Text(stringResource(R.string.sync_connect)) }
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.sync_peers))
                if (state.peers.isEmpty()) EmptyText(stringResource(R.string.sync_peers_empty))
            }
            items(state.peers, key = { it.id }) { peer ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(peer.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.sync_peer_last) + " " + (peer.lastSyncAt?.let {
                                Formatters.date(LocalDate.ofInstant(it, ZoneId.systemDefault()), locale)
                            } ?: stringResource(R.string.backup_never)),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(stringResource(R.string.sync_peer_cursors, peer.sentCursor, peer.receivedCursor), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.sync_conflicts))
                if (state.conflicts.isEmpty()) EmptyText(stringResource(R.string.sync_conflicts_empty))
            }
            items(state.conflicts, key = { it.id }) { conflict ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${conflict.entityType} · ${conflict.entityId.take(8)}…", style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.sync_conflict_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { resolving = conflict }) { Text(stringResource(R.string.sync_conflict_resolve)) }
                    }
                }
            }
        }
    }

    state.status.approval?.let { approval ->
        AlertDialog(
            onDismissRequest = { viewModel.reject(approval.endpointId) },
            title = { Text(stringResource(R.string.sync_approval_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sync_approval_body, approval.name))
                    Text(approval.digits, style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.sync_approval_hint), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.approve(approval.endpointId) }) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = { viewModel.reject(approval.endpointId) }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    resolving?.let { conflict ->
        AlertDialog(
            onDismissRequest = { resolving = null },
            title = { Text(stringResource(R.string.sync_conflict_resolve)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${conflict.entityType} · ${conflict.entityId}")
                    conflict.localUpdatedAtMillis?.let {
                        InfoRow(stringResource(R.string.sync_conflict_local), Formatters.date(LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()), locale))
                    }
                    conflict.remoteUpdatedAtMillis?.let {
                        InfoRow(stringResource(R.string.sync_conflict_remote), Formatters.date(LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()), locale))
                    }
                    Text(stringResource(R.string.sync_conflict_choice), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.resolve(conflict.id, useRemote = false); resolving = null }) {
                    Text(stringResource(R.string.sync_keep_local))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.resolve(conflict.id, useRemote = true); resolving = null }) {
                    Text(stringResource(R.string.sync_use_remote))
                }
            },
        )
    }
}

@Composable
private fun phaseText(phase: SyncPhase): String = when (phase) {
    SyncPhase.Handshake -> stringResource(R.string.sync_phase_handshake)
    is SyncPhase.ReceivingChanges -> stringResource(R.string.sync_phase_receiving, phase.applied)
    is SyncPhase.ReceivingFiles -> stringResource(R.string.sync_phase_files, phase.done, phase.total)
    is SyncPhase.SendingChanges -> stringResource(R.string.sync_phase_sending)
    is SyncPhase.SendingFiles -> stringResource(R.string.sync_phase_sending_files, phase.done)
    SyncPhase.Done -> stringResource(R.string.sync_phase_done)
}