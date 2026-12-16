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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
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
 * LOT INTEROP+ — ouverture des vidéos dans l'app YouTube et itinéraire vers les lieux.
 *
 * LOT RESSOURCES+ —
 * - recherche unifiée et tolérante (fichiers inclus, diacritiques fr/ar) ;
 * - tri persistant + favoris épinglés + filtre favoris + filtre par association ;
 * - aperçu de la bibliothèque (compteurs, stockage, doublons, orphelins) repliable ;
 * - badges doublon / association supprimée ; puce d'association cliquable vers la fiche
 *   animal (onOpenOwner câblé par l'app — features découplées, pattern onOpenAnimal) ;
 * - édition des métadonnées d'un fichier (nom + association) ;
 * - messages de succès/information localisés (pattern BackupScreen).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResourcesScreen(
    onOpenOwner: (String, String) -> Unit = { _, _ -> },
    viewModel: ResourcesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources by viewModel.visibleResources.collectAsStateWithLifecycle()
    val attachments by viewModel.visibleAttachments.collectAsStateWithLifecycle()
    val filter by viewModel.filterKind.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val ownerNames by viewModel.ownerNames.collectAsStateWithLifecycle()
    val ownerOptions by viewModel.ownerOptions.collectAsStateWithLifecycle()
    val errorKey by viewModel.errorKey.collectAsStateWithLifecycle()
    val messageKey by viewModel.messageKey.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val ownerFilter by viewModel.ownerFilter.collectAsStateWithLifecycle()
    val overviewExpanded by viewModel.overviewExpanded.collectAsStateWithLifecycle()
    val insights by viewModel.insights.collectAsStateWithLifecycle()

    var showAdd by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<Resource?>(null) }
    var deleteTarget by remember { mutableStateOf<Resource?>(null) }
    var deleteAttachmentTarget by remember { mutableStateOf<Attachment?>(null) }
    var editAttachmentTarget by remember { mutableStateOf<Attachment?>(null) }
    var showSortPicker by remember { mutableStateOf(false) }
    var showOwnerFilterPicker by remember { mutableStateOf(false) }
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

    val scoped = viewModel.ownerType != null && viewModel.ownerId != null
    val showFiles = ResourceFilters.showFiles(filter)
    val scopedOwnerLabel = viewModel.ownerType?.let { type ->
        viewModel.ownerId?.let { id -> ownerNames["$type:$id"] }
    }
    val filtersActive = query.isNotBlank() || filter != ResourceFilterKind.ALL || favoritesOnly || ownerFilter != null

    fun ownerLabelOf(type: String?, id: String?): String? {
        if (scoped) return null
        if (type == null || id == null) return null
        if (type == EntityTypes.FARM) return null
        return ownerNames["$type:$id"]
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(
                    onClick = { showSortPicker = true },
                    label = { Text(stringResource(R.string.resources_sort_label) + " : " + stringResource(sortLabel(sort))) },
                )
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { viewModel.favoritesOnly.value = !favoritesOnly },
                    label = { Text(stringResource(R.string.resources_favorites_filter)) },
                )
                if (!scoped) {
                    val ownerFilterLabel = when {
                        ownerFilter == null -> stringResource(R.string.resources_owner_filter_all)
                        ownerFilter == ResourceFilters.FARM_KEY -> stringResource(R.string.resources_owner_farm)
                        else -> ownerNames[ownerFilter] ?: ownerFilter!!
                    }
                    AssistChip(
                        onClick = { showOwnerFilterPicker = true },
                        label = { Text(stringResource(R.string.resources_owner_filter) + " : " + ownerFilterLabel) },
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
            messageKey?.let { key ->
                Text(
                    text = messageText(key),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            ErrorText(errorKey)
            LaunchedEffect(errorKey) {
                if (errorKey != null) {
                    delay(4000)
                    viewModel.clearError()
                }
            }
            LaunchedEffect(messageKey) {
                if (messageKey != null) {
                    delay(4000)
                    viewModel.clearMessage()
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            insights?.let { current ->
                item(key = "overview") {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.resources_overview_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { viewModel.setOverviewExpanded(!overviewExpanded) }) {
                                    Icon(
                                        if (overviewExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.resources_overview_toggle),
                                    )
                                }
                            }
                            if (overviewExpanded) {
                                val overview = current.overview
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_resources, overview.resourceCount)) })
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_files, overview.fileCount)) })
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_favorites, overview.favoriteCount)) })
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_recent, overview.recentCount)) })
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_linked, overview.linkedCount)) })
                                    if (overview.duplicateUrlCount + overview.duplicateFileCount > 0) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(stringResource(R.string.resources_overview_duplicates, overview.duplicateUrlCount + overview.duplicateFileCount)) },
                                        )
                                    }
                                    if (overview.orphanCount > 0) {
                                        AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_overview_orphans, overview.orphanCount)) })
                                    }
                                }
                                InfoRow(
                                    stringResource(R.string.resources_overview_storage_label),
                                    storageSizeText(overview.fileBytes),
                                )
                            }
                        }
                    }
                }
            }
            items(resources, key = { it.id }) { resource ->
                val ownerType = resource.ownerType
                val ownerId = resource.ownerId
                ResourceCard(
                    resource = resource,
                    ownerLabel = ownerLabelOf(ownerType, ownerId),
                    onOpen = { if (!ResourceInterop.openResource(context, resource)) viewModel.setErrorNoApp() },
                    onNavigate = { if (!ResourceInterop.openDirections(context, resource)) viewModel.setErrorNoApp() },
                    onShare = { ResourceInterop.shareText(context, ResourceInterop.resourceShareText(resource)) },
                    onEdit = { editTarget = resource },
                    onDelete = { deleteTarget = resource },
                    isFavorite = resource.id in favorites,
                    onToggleFavorite = { viewModel.toggleFavorite(resource.id) },
                    isDuplicate = resource.id in currentDuplicateResourceIds(insights),
                    isOrphan = resource.id in currentOrphanResourceIds(insights),
                    onOpenOwner = if (!scoped && ownerType == EntityTypes.ANIMAL && ownerId != null) {
                        { onOpenOwner(EntityTypes.ANIMAL, ownerId) }
                    } else null,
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
                        ownerLabel = ownerLabelOf(attachment.ownerType, attachment.ownerId),
                        isFavorite = attachment.id in favorites,
                        onToggleFavorite = { viewModel.toggleFavorite(attachment.id) },
                        isDuplicate = attachment.id in currentDuplicateAttachmentIds(insights),
                        isOrphan = attachment.id in currentOrphanAttachmentIds(insights),
                        onOpenOwner = if (!scoped && attachment.ownerType == EntityTypes.ANIMAL) {
                            { onOpenOwner(EntityTypes.ANIMAL, attachment.ownerId) }
                        } else null,
                        onEdit = { editAttachmentTarget = attachment },
                    )
                }
            }
            if (resources.isEmpty() && (!showFiles || attachments.isEmpty())) {
                item(key = "empty") {
                    EmptyText(
                        stringResource(
                            when {
                                filtersActive -> R.string.resources_no_results
                                scoped -> R.string.resources_empty_owner
                                else -> R.string.resources_empty
                            },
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
    editAttachmentTarget?.let { attachment ->
        AttachmentEditDialog(
            initial = attachment,
            ownerOptions = ownerOptions,
            ownerNames = ownerNames,
            onSave = { fileName, ot, oid -> viewModel.updateAttachment(attachment.id, fileName, ot, oid) },
            onDismiss = { editAttachmentTarget = null },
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
    if (showSortPicker) {
        SelectorDialog(
            title = stringResource(R.string.resources_sort_label),
            options = ResourceSort.entries.map { it.name to stringResource(sortLabel(it)) },
            selectedId = sort.name,
            allowNone = false,
            onSelect = { key -> key?.let { viewModel.setSort(ResourceSort.fromName(it)) } },
            onDismiss = { showSortPicker = false },
        )
    }
    if (showOwnerFilterPicker) {
        SelectorDialog(
            title = stringResource(R.string.resources_owner_filter),
            options = listOf(ResourceFilters.FARM_KEY to stringResource(R.string.resources_owner_farm)) +
                ownerOptions.map { option -> option.key to (stringResource(ownerTypeLabel(option.type)) + " · " + option.label) },
            selectedId = ownerFilter,
            allowNone = true,
            onSelect = { key -> viewModel.ownerFilter.value = key },
            onDismiss = { showOwnerFilterPicker = false },
        )
    }
}

private fun currentDuplicateResourceIds(insights: LibraryInsights?): Set<String> =
    insights?.duplicateResourceIds ?: emptySet()

private fun currentDuplicateAttachmentIds(insights: LibraryInsights?): Set<String> =
    insights?.duplicateAttachmentIds ?: emptySet()

private fun currentOrphanResourceIds(insights: LibraryInsights?): Set<String> =
    insights?.orphanResourceIds ?: emptySet()

private fun currentOrphanAttachmentIds(insights: LibraryInsights?): Set<String> =
    insights?.orphanAttachmentIds ?: emptySet()

@Composable
private fun messageText(key: String): String = when (key) {
    "resources_saved" -> stringResource(R.string.resources_saved)
    "resources_deleted" -> stringResource(R.string.resources_deleted)
    "resources_file_updated" -> stringResource(R.string.resources_file_updated)
    "resources_file_imported" -> stringResource(R.string.resources_file_imported)
    "resources_file_duplicate" -> stringResource(R.string.resources_file_duplicate)
    else -> key
}