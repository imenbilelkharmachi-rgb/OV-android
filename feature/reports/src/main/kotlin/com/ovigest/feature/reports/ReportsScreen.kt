package com.ovigest.feature.reports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import kotlinx.coroutines.delay
import java.io.File

/**
 * Écran Rapports : trois exports CSV (cheptel, transactions, alertes actives).
 * La carte de conseils contextuelle (AdviceModule.REPORTS) est injectée par l'app,
 * comme pour tous les modules — aucune duplication ici. Partage via le sélecteur
 * Android (FileProvider applicatif, dossier reports déjà déclaré dans file_paths.xml).
 */
@Composable
fun ReportsScreen(viewModel: ReportsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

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