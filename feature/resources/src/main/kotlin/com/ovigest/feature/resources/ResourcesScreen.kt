package com.ovigest.feature.resources

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.designsystem.R as DesignR
import kotlinx.coroutines.delay
import java.io.File

/**
 * Bibliothèque de ressources externes : liens, vidéos YouTube, lieux GPS, notes (table resources)
 * et fichiers importés (table attachments). Filtres par type + recherche, association métier,
 * ouverture / partage / édition / suppression. Capture photo, galerie et fichier réutilisent
 * les contrats Activity Result sans permission dangereuse (pattern module Cheptel).
 *
 * LOT INTEROP+ — ouverture des vidéos dans l'app YouTube (via ResourceInterop/ExternalApps)
 * et itinéraire vers les lieux enregistrés (bouton « Itinéraire » des cartes PLACE).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResourcesScreen(viewModel: ResourcesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val resources by viewModel.visibleResources.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val filter by viewModel.filterKind.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val ownerNames by viewModel.ownerNames.collectAsStateWithLifecycle()
    val ownerOptions by viewModel.ownerOptions.collectAsStateWithLifecycle()
    val errorKey by viewModel.errorKey.collectAsStateWithLifecycle()

    var showAdd by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<Resource?>(null) }
    var deleteTarget by remember { mutableStateOf<Resource?>(null) }
    var deleteAttachmentTarget by remember { mutableStateOf<Attachment?>(null) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    val pickVisual = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.importFile(it, viewModel.ownerType, viewModel.ownerId) }
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importFile(it, viewModel.ownerType, viewModel.ownerId) }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraFile
        val uri = cameraUri
        cameraFile = null
        cameraUri = null
        if (success && uri != null) {
            viewModel.importFile(uri, viewModel.ownerType, viewModel.ownerId) { file?.delete() }
        } else {
            file?.delete()
        }
    }

    val showFiles = ResourceFilters.showFiles(filter)
    val scopedOwnerLabel = viewModel.ownerType?.let { type ->
        viewModel.ownerId?.let { id -> ownerNames["$type:$id"] }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (scopedOwnerLabel != null) {
                SectionTitle(stringResource(R.string.resources_owner_label, scopedOwnerLabel))
            }
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.query.value = it },
                label = { Text(stringResource(R.string.resources_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ResourceFilterKind.entries.forEach { kind ->
                    FilterChip(
                        selected = filter == kind,
                        onClick = { viewModel.filterKind.value = kind },
                        label = { Text(stringResource(filterLabel(kind))) },
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showAdd = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.resources_add))
                }
                if (showFiles) {
                    OutlinedButton(onClick = {
                        val file = File(context.cacheDir, "tmp/resource-camera-${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                        cameraFile = file
                        cameraUri = uri
                        takePicture.launch(uri)
                    }) { Text(stringResource(DesignR.string.take_photo)) }
                    OutlinedButton(onClick = {
                        pickVisual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }) { Text(stringResource(DesignR.string.pick_photo)) }
                    OutlinedButton(onClick = { openDocument.launch(arrayOf("*/*")) }) {
                        Text(stringResource(DesignR.string.pick_document))
                    }
                }
            }
            ErrorText(errorKey)
            LaunchedEffect(errorKey) {
                if (errorKey != null) {
                    delay(4000)
                    viewModel.clearError()
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(resources, key = { it.id }) { resource ->
                ResourceCard(
                    resource = resource,
                    ownerLabel = resource.ownerType?.let { t -> resource.ownerId?.let { i -> ownerNames["$t:$i"] } },
                    onOpen = { if (!ResourceInterop.openResource(context, resource)) viewModel.setErrorNoApp() },
                    onNavigate = { if (!ResourceInterop.openDirections(context, resource)) viewModel.setErrorNoApp() },
                    onShare = { ResourceInterop.shareText(context, ResourceInterop.resourceShareText(resource)) },
                    onEdit = { editTarget = resource },
                    onDelete = { deleteTarget = resource },
                )
            }
            if (showFiles) {
                items(attachments, key = { it.id }) { attachment ->
                    AttachmentCard(
                        attachment = attachment,
                        file = viewModel.attachmentFile(attachment),
                        onOpen = { file -> if (!ResourceInterop.openFile(context, file, attachment.mimeType)) viewModel.setErrorNoApp() },
                        onShare = { file -> ResourceInterop.shareFile(context, file, attachment.mimeType) },
                        onDelete = { deleteAttachmentTarget = attachment },
                    )
                }
            }
            if (resources.isEmpty() && (!showFiles || attachments.isEmpty())) {
                item {
                    EmptyText(
                        stringResource(
                            if (viewModel.ownerType != null) R.string.resources_empty_owner else R.string.resources_empty,
                        ),
                    )
                }
            }
        }
    }

    if (showAdd) {
        ResourceEditDialog(
            initial = null,
            ownerOptions = ownerOptions,
            ownerNames = ownerNames,
            onSave = { kind, title, url, lat, lng, note, ot, oid ->
                viewModel.saveResource(null, kind, title, url, lat, lng, note, ot, oid)
            },
            onDismiss = { showAdd = false },
        )
    }
    editTarget?.let { resource ->
        ResourceEditDialog(
            initial = resource,
            ownerOptions = ownerOptions,
            ownerNames = ownerNames,
            onSave = { kind, title, url, lat, lng, note, ot, oid ->
                viewModel.saveResource(resource.id, kind, title, url, lat, lng, note, ot, oid)
            },
            onDismiss = { editTarget = null },
        )
    }
    deleteTarget?.let { resource ->
        ConfirmDialog(
            stringResource(R.string.resources_delete_confirm_title),
            stringResource(R.string.resources_delete_confirm_message),
            { viewModel.deleteResource(resource.id) },
            { deleteTarget = null },
        )
    }
    deleteAttachmentTarget?.let { attachment ->
        ConfirmDialog(
            stringResource(R.string.resources_delete_file_title),
            stringResource(R.string.resources_delete_confirm_message),
            { viewModel.deleteAttachment(attachment.id) },
            { deleteAttachmentTarget = null },
        )
    }
}