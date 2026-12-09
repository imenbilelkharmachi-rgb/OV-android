@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.screenstreaming.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.feature.screenstreaming.ControlMode
import com.ovigest.feature.screenstreaming.FrameRate
import com.ovigest.feature.screenstreaming.R
import com.ovigest.feature.screenstreaming.StreamPhase
import com.ovigest.feature.screenstreaming.StreamingErrors
import com.ovigest.feature.screenstreaming.StreamingMessages
import com.ovigest.feature.screenstreaming.VideoResolution
import kotlinx.coroutines.launch
import com.ovigest.core.designsystem.component.QrImage

/**
 * Tableau de bord de diffusion : consentement système, qualité, QR, récepteur, contrôle, stats.
 * RTL : alignements relatifs uniquement (miroir automatique en arabe).
 */
@Composable
fun ScreenStreamingScreen(viewModel: ScreenStreamingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val discovered by viewModel.discovered.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> viewModel.onConsent(result.resultCode, result.data) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            scope.launch { snackbar.showSnackbar(context.getString(R.string.screen_streaming_notif_denied)) }
        }
        consentLauncher.launch(viewModel.consentIntent())
    }

    // Activity liée faiblement pour le mode APP ; jamais de fuite.
    val activity = context as? Activity
    DisposableEffect(activity) {
        viewModel.bindActivity(activity)
        onDispose { viewModel.bindActivity(null) }
    }

    // Écran maintenu allumé pendant la session (la capture l'exige de toute façon).
    val active = state.isActive
    DisposableEffect(active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }

    // L'état d'accessibilité peut changer dans les réglages système → re-vérifié à chaque retour.
    var accessibilityEnabled by remember { mutableStateOf(viewModel.accessibilityEnabled()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) accessibilityEnabled = viewModel.accessibilityEnabled()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.errorKey) {
        state.errorKey?.let {
            snackbar.showSnackbar(context.getString(errorRes(it)))
            viewModel.clearError()
        }
    }
    LaunchedEffect(state.messageKey) {
        state.messageKey?.let {
            snackbar.showSnackbar(context.getString(messageRes(it)))
            viewModel.clearMessage()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- État + action principale ----
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(phaseLabel(state.phase)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.screen_streaming_dashboard),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.phase == StreamPhase.PAUSED) {
                        Text(
                            stringResource(R.string.screen_streaming_pause_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.phase == StreamPhase.IDLE) {
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    consentLauncher.launch(viewModel.consentIntent())
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text(stringResource(R.string.screen_streaming_start)) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (state.phase == StreamPhase.STREAMING) {
                                FilledTonalButton(onClick = viewModel::pause, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.screen_streaming_pause))
                                }
                            }
                            if (state.phase == StreamPhase.PAUSED) {
                                FilledTonalButton(onClick = viewModel::resume, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.screen_streaming_resume))
                                }
                            }
                            Button(
                                onClick = viewModel::stop,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                ),
                            ) { Text(stringResource(R.string.screen_streaming_stop)) }
                        }
                    }
                }
            }

            // ---- Qualité (réglable hors session uniquement) ----
            if (state.phase == StreamPhase.IDLE) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.screen_streaming_quality_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoResolution.entries.forEach { res ->
                                FilterChip(
                                    selected = state.resolution == res,
                                    onClick = { viewModel.setResolution(res) },
                                    label = { Text(stringResource(resolutionLabel(res))) },
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.screen_streaming_fps_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FrameRate.entries.forEach { fps ->
                                FilterChip(
                                    selected = state.frameRate == fps,
                                    onClick = { viewModel.setFrameRate(fps) },
                                    label = { Text(stringResource(R.string.screen_streaming_fps_value, fps.fps)) },
                                )
                            }
                        }
                    }
                }
            }

            // ---- Lien + QR ----
            state.shareUrl?.let { url ->
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.screen_streaming_link_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        QrImage(url)
                        Text(url, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(url))
                                scope.launch {
                                    snackbar.showSnackbar(context.getString(R.string.screen_streaming_link_copied))
                                }
                            }) { Text(stringResource(R.string.screen_streaming_copy_link)) }
                            TextButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, url)
                                context.startActivity(Intent.createChooser(send, null))
                            }) { Text(stringResource(R.string.screen_streaming_share_link)) }
                        }
                    }
                }
            }

            // ---- Récepteur + statistiques ----
            if (active) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.screen_streaming_receiver_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (state.receiverConnected && state.phase != StreamPhase.WAITING) {
                            Text(
                                stringResource(
                                    R.string.screen_streaming_receiver_connected_name,
                                    state.receiverName ?: "—",
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(
                                    stringResource(R.string.screen_streaming_receiver_waiting),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        val stats = state.stats
                        val chips = listOfNotNull(
                            stats.kbps?.let { stringResource(R.string.screen_streaming_stat_kbps, it) },
                            stats.rttMs?.let { stringResource(R.string.screen_streaming_stat_rtt, it) },
                            stats.fps?.let { stringResource(R.string.screen_streaming_stat_fps, it) },
                            if (stats.widthPx != null && stats.heightPx != null) {
                                stringResource(R.string.screen_streaming_stat_res, stats.widthPx, stats.heightPx)
                            } else null,
                        )
                        if (chips.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                chips.forEach { label ->
                                    Surface(shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp) {
                                        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- Contrôle distant ----
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.screen_streaming_control_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    ControlMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            RadioButton(
                                selected = state.controlMode == mode,
                                onClick = { viewModel.setControlMode(mode) },
                            )
                            Text(stringResource(controlLabel(mode)))
                        }
                    }
                    Text(
                        stringResource(R.string.screen_streaming_control_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.controlMode == ControlMode.GLOBAL) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(
                                if (accessibilityEnabled) R.string.screen_streaming_accessibility_enabled
                                else R.string.screen_streaming_accessibility_disabled,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (accessibilityEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        )
                        if (!accessibilityEnabled) {
                            OutlinedButton(onClick = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }) { Text(stringResource(R.string.screen_streaming_enable_accessibility)) }
                        }
                    }
                }
            }

            // ---- Autres diffusions LAN (informationnel) ----
            if (state.phase == StreamPhase.IDLE && discovered.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.screen_streaming_discovered_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            stringResource(R.string.screen_streaming_discovered_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        discovered.forEach { device ->
                            Text("${device.name} · ${device.host}:${device.port}")
                        }
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data -> Snackbar(data) }
    }
}

private fun phaseLabel(phase: StreamPhase): Int = when (phase) {
    StreamPhase.IDLE -> R.string.screen_streaming_status_idle
    StreamPhase.STARTING -> R.string.screen_streaming_status_starting
    StreamPhase.WAITING -> R.string.screen_streaming_status_waiting
    StreamPhase.STREAMING -> R.string.screen_streaming_status_streaming
    StreamPhase.PAUSED -> R.string.screen_streaming_status_paused
    StreamPhase.STOPPING -> R.string.screen_streaming_status_starting
}

private fun resolutionLabel(resolution: VideoResolution): Int = when (resolution) {
    VideoResolution.SD -> R.string.screen_streaming_res_sd
    VideoResolution.HD -> R.string.screen_streaming_res_hd
    VideoResolution.FHD -> R.string.screen_streaming_res_fhd
}

private fun controlLabel(mode: ControlMode): Int = when (mode) {
    ControlMode.OFF -> R.string.screen_streaming_control_off
    ControlMode.APP -> R.string.screen_streaming_control_app
    ControlMode.GLOBAL -> R.string.screen_streaming_control_global
}

private fun errorRes(key: String): Int = when (key) {
    StreamingErrors.RECEIVER_FULL -> R.string.screen_streaming_error_receiver_full
    StreamingErrors.ACCESSIBILITY_REQUIRED -> R.string.screen_streaming_error_accessibility
    StreamingErrors.NO_ACTIVITY -> R.string.screen_streaming_error_no_activity
    StreamingErrors.UNSUPPORTED_IN_APP -> R.string.screen_streaming_error_unsupported_app
    StreamingErrors.GESTURE_FAILED -> R.string.screen_streaming_error_gesture
    StreamingErrors.SESSION_ACTIVE -> R.string.screen_streaming_error_session_active
    StreamingErrors.NO_NETWORK -> R.string.screen_streaming_error_no_network
    StreamingErrors.SERVER_FAILED -> R.string.screen_streaming_error_server
    StreamingErrors.STREAM_FAILED -> R.string.screen_streaming_error_stream
    else -> R.string.screen_streaming_error_capture
}

private fun messageRes(key: String): Int = when (key) {
    StreamingMessages.RECEIVER_LEFT -> R.string.screen_streaming_msg_receiver_left
    StreamingMessages.PROJECTION_REVOKED -> R.string.screen_streaming_msg_projection_revoked
    else -> R.string.screen_streaming_msg_receiver_connected
}