package com.ovigest.feature.resources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.feature.resources.ResourceSaveViewModel.SaveMode
import com.ovigest.core.designsystem.R as DesignR
import kotlinx.coroutines.delay

/**
 * Écran d'enregistrement d'un partage entrant (YouTube, Gmail, Maps, navigateur, fichiers…).
 * Le type est détecté automatiquement ; l'éleveur ajuste le titre, l'association et la note.
 */
@Composable
fun ResourceSaveScreen(onDone: () -> Unit, viewModel: ResourceSaveViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val errorKey by viewModel.errorKey.collectAsStateWithLifecycle()
    val ownerOptions by viewModel.ownerOptions.collectAsStateWithLifecycle()
    val ownerNames by viewModel.ownerNames.collectAsStateWithLifecycle()
    var showOwnerPicker by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.resources_shared_from),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (state.mode) {
            SaveMode.EMPTY -> {
                EmptyText(stringResource(R.string.resources_nothing))
                Button(onClick = { viewModel.cancel(onDone) }) { Text(stringResource(DesignR.string.close)) }
            }
            SaveMode.FILES -> {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_files_count, state.fileCount)) })
                state.sharedText?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
            }
            SaveMode.PLACE -> AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_detected_place)) })
            SaveMode.VIDEO -> AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_detected_video)) })
            SaveMode.LINK -> AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_detected_link)) })
            SaveMode.NOTE -> AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_detected_note)) })
        }
        if (state.mode != SaveMode.EMPTY && state.mode != SaveMode.FILES) {
            OutlinedTextField(state.title, viewModel::setTitle, label = { Text(stringResource(R.string.resources_field_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (state.mode == SaveMode.LINK || state.mode == SaveMode.VIDEO || state.mode == SaveMode.PLACE) {
            OutlinedTextField(state.url, viewModel::setUrl, label = { Text(stringResource(R.string.resources_field_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (state.mode == SaveMode.PLACE) {
            OutlinedTextField(state.latitude, viewModel::setLatitude, label = { Text(stringResource(R.string.resources_field_latitude)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(state.longitude, viewModel::setLongitude, label = { Text(stringResource(R.string.resources_field_longitude)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (state.mode != SaveMode.EMPTY) {
            if (state.mode != SaveMode.FILES) {
                OutlinedTextField(state.note, viewModel::setNote, label = { Text(stringResource(DesignR.string.notes)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
            OutlinedButton(onClick = { showOwnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                val label = state.ownerType?.let { t -> state.ownerId?.let { i -> ownerNames["$t:$i"] } }
                Text(stringResource(R.string.resources_owner) + " : " + (label ?: stringResource(DesignR.string.none)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.save(onDone) }, enabled = !state.saving) { Text(stringResource(DesignR.string.save)) }
                OutlinedButton(onClick = { viewModel.cancel(onDone) }, enabled = !state.saving) { Text(stringResource(DesignR.string.cancel)) }
            }
            if (state.saving) CircularProgressIndicator()
        }
        ErrorText(errorKey)
        LaunchedEffect(errorKey) {
            if (errorKey != null) {
                delay(4000)
                viewModel.clearError()
            }
        }
    }

    if (showOwnerPicker) {
        SelectorDialog(
            title = stringResource(R.string.resources_owner),
            options = ownerOptions.map { option -> option.key to (stringResource(ownerTypeLabel(option.type)) + " · " + option.label) },
            selectedId = state.ownerType?.let { t -> state.ownerId?.let { i -> "$t:$i" } },
            allowNone = true,
            onSelect = { key ->
                if (key == null) {
                    viewModel.setOwner(null, null)
                } else {
                    val option = ownerOptions.firstOrNull { it.key == key }
                    viewModel.setOwner(option?.type, option?.id)
                }
            },
            onDismiss = { showOwnerPicker = false },
        )
    }
}