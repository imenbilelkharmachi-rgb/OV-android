package com.ovigest.feature.communication

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import kotlinx.coroutines.launch
import java.io.File

/**
 * Onglet « Dossiers & partage » du module Communication.
 *
 * Branché sur l'API RÉELLE des ViewModels :
 *  - [DossierViewModel]      : state (DossierUiState : selection, generating, errorKey, payload, shareLogged),
 *                              animals / media / contacts, updateSelection { … }, generate(), dismissPayload(),
 *                              logShare(subject), clearError(), fileFor(media), authority.
 *  - [MediaCaptureViewModel] : prepareCamera(), onCameraResult(name, ok), importVisual/Document/Audio(uri),
 *                              delete(media), errorKey, clearError().
 * Le partage réutilise [ShareLauncher] (FileProvider + ACTION_SEND / SEND_MULTIPLE) et [ShareComposer]
 * (sujet / corps / MIME) : un seul chemin de partage natif pour tout le module.
 * Partage 100 % natif, aucune permission dangereuse, rien n'est transmis sans confirmation explicite.
 *
 * LOT INTEROP+ — deux cibles supplémentaires : e-mail Gmail avec le dossier PDF en pièce jointe
 * (destinataire repris du contact sélectionné) et résumé textuel via Messenger.
 */
@Composable
fun DossierTab(
    modifier: Modifier = Modifier,
    viewModel: DossierViewModel = hiltViewModel(),
    captureViewModel: MediaCaptureViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val selection = uiState.selection
    val payload = uiState.payload
    val animals by viewModel.animals.collectAsStateWithLifecycle()
    val media by viewModel.media.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val captureError by captureViewModel.errorKey.collectAsStateWithLifecycle()

    var animalQuery by rememberSaveable { mutableStateOf("") }
    var pendingCameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    var showRecipientDialog by rememberSaveable { mutableStateOf(false) }
    var shareTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var launchErrorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var mediaToDelete by remember { mutableStateOf<CommMedia?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        captureViewModel.onCameraResult(pendingCameraFile, success)
        pendingCameraFile = null
    }
    val visualPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) captureViewModel.importVisual(uri)
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) captureViewModel.importDocument(uri)
    }
    val audioRecorder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (uri != null) captureViewModel.importAudio(uri)
    }

    val filteredAnimals = remember(animals, animalQuery) {
        val q = animalQuery.trim()
        if (q.isBlank()) animals
        else animals.filter { a ->
            a.internalCode.contains(q, ignoreCase = true) || a.earTag?.contains(q, ignoreCase = true) == true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1 — Animaux à inclure
        DossierSection(
            title = stringResource(R.string.comm_dossier_animals),
            badge = stringResource(R.string.comm_selected_count, selection.animalIds.size),
        ) {
            OutlinedTextField(
                value = animalQuery,
                onValueChange = { animalQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.comm_search_animal)) },
            )
            if (filteredAnimals.isEmpty()) {
                Text(stringResource(R.string.comm_animals_empty), style = MaterialTheme.typography.bodySmall)
            } else {
                filteredAnimals.forEach { animal ->
                    val categoryText = stringResource(categoryLabel(animal.category))
                    val subtitle = animal.earTag?.takeIf { it.isNotBlank() }?.let { "$it · $categoryText" } ?: categoryText
                    DossierCheckRow(
                        checked = animal.id in selection.animalIds,
                        onToggle = { viewModel.updateSelection { it.toggleAnimal(animal.id) } },
                        title = animal.internalCode,
                        subtitle = subtitle,
                    )
                }
            }
        }

        // 2 — Contenu du dossier
        DossierSection(title = stringResource(R.string.comm_dossier_content)) {
            val content = selection.content
            DossierCheckRow(content.identity, { viewModel.updateSelection { it.copy(content = it.content.copy(identity = !it.content.identity)) } }, stringResource(R.string.comm_content_identity))
            DossierCheckRow(content.treatments, { viewModel.updateSelection { it.copy(content = it.content.copy(treatments = !it.content.treatments)) } }, stringResource(R.string.comm_content_treatments))
            DossierCheckRow(content.vaccinations, { viewModel.updateSelection { it.copy(content = it.content.copy(vaccinations = !it.content.vaccinations)) } }, stringResource(R.string.comm_content_vaccinations))
            DossierCheckRow(content.observations, { viewModel.updateSelection { it.copy(content = it.content.copy(observations = !it.content.observations)) } }, stringResource(R.string.comm_content_observations))
            DossierCheckRow(content.photos, { viewModel.updateSelection { it.copy(content = it.content.copy(photos = !it.content.photos)) } }, stringResource(R.string.comm_content_photos))
            DossierCheckRow(content.notes, { viewModel.updateSelection { it.copy(content = it.content.copy(notes = !it.content.notes)) } }, stringResource(R.string.comm_content_notes))
        }

        // 3 — Photos & fichiers
        DossierSection(
            title = stringResource(R.string.comm_dossier_media),
            badge = stringResource(R.string.comm_selected_count, selection.mediaIds.size),
        ) {
            CaptureButtons(
                onPhoto = {
                    scope.launch {
                        val target = captureViewModel.prepareCamera()
                        if (target != null) {
                            pendingCameraFile = target.first
                            cameraLauncher.launch(target.second)
                        }
                    }
                },
                onGallery = {
                    visualPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onDocument = { documentPicker.launch(arrayOf("*/*")) },
                onAudio = {
                    try {
                        audioRecorder.launch(Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION))
                    } catch (_: ActivityNotFoundException) {
                        launchErrorKey = "comm_error_recorder"
                    }
                },
            )
            if (media.isEmpty()) {
                Text(stringResource(R.string.comm_media_empty), style = MaterialTheme.typography.bodySmall)
            } else {
                media.forEach { item ->
                    MediaRow(
                        media = item,
                        file = viewModel.fileFor(item),
                        checked = item.id in selection.mediaIds,
                        onToggle = { viewModel.updateSelection { it.toggleMedia(item.id) } },
                        onDelete = { mediaToDelete = item },
                    )
                }
            }
        }

        // 4 — Destinataire (optionnel)
        DossierSection(title = stringResource(R.string.comm_recipient)) {
            val recipient = contacts.firstOrNull { it.id == selection.contactId }
            OutlinedButton(onClick = { showRecipientDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text(recipient?.name ?: stringResource(R.string.comm_none))
            }
        }

        // 5 — Confidentialité
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Text(
                text = stringResource(R.string.comm_privacy_note),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // 6 — Génération / partage
        if (payload == null) {
            Button(
                onClick = viewModel::generate,
                enabled = selection.isValid() && !uiState.generating,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.comm_generate))
            }
            if (uiState.generating) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.comm_generating), style = MaterialTheme.typography.bodySmall)
            } else if (!selection.isValid()) {
                Text(
                    stringResource(R.string.comm_dossier_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.comm_ready_title, payload.pdf.name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            R.string.comm_ready_details,
                            payload.pages,
                            Formatter.formatFileSize(context, payload.pdf.length()),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { shareTarget = SHARE_ANDROID }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.comm_share_android))
                    }
                    OutlinedButton(onClick = { shareTarget = SHARE_WHATSAPP }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.comm_share_whatsapp))
                    }
                    OutlinedButton(onClick = { shareTarget = SHARE_EMAIL }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.comm_share_email))
                    }
                    OutlinedButton(onClick = { shareTarget = SHARE_MESSENGER }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.comm_share_messenger))
                    }
                    TextButton(onClick = viewModel::dismissPayload, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    if (uiState.shareLogged) {
                        Text(
                            stringResource(R.string.comm_share_logged),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Erreurs (dossier, capture/import, lancement du partage) — traducteur partagé du module.
        val errorKey = uiState.errorKey ?: captureError ?: launchErrorKey
        if (errorKey != null) {
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { CommunicationError(errorKey) }
                    TextButton(onClick = {
                        viewModel.clearError()
                        captureViewModel.clearError()
                        launchErrorKey = null
                    }) { Text(stringResource(android.R.string.ok)) }
                }
            }
        }
    }

    // Dialogues
    if (showRecipientDialog) {
        RecipientDialog(
            contacts = contacts,
            selectedId = selection.contactId,
            onSelect = { id ->
                viewModel.updateSelection { it.copy(contactId = id) }
                showRecipientDialog = false
            },
            onDismiss = { showRecipientDialog = false },
        )
    }

    val target = shareTarget
    if (target != null && payload != null) {
        val shareFiles = listOf(payload.pdf) + payload.extraFiles
        val shareSubject = ShareComposer.subject(stringResource(R.string.pdf_title), payload.animalCodes)
        val shareBody = ShareComposer.body(
            listOf(stringResource(R.string.pdf_title), stringResource(R.string.pdf_footer)),
        )
        val shareMime = ShareComposer.mimeFor(payload.mimes)
        // LOT INTEROP+ — destinataire e-mail repris du contact sélectionné (sinon composeur libre) ;
        // corps poli pré-rempli ; Messenger reçoit le résumé textuel (objet + codes).
        val recipientEmail = contacts.firstOrNull { it.id == selection.contactId }?.email
        val emailBody = shareBody + "\n\n" + stringResource(R.string.comm_email_dossier_body)
        val messengerText = shareSubject + "\n" + shareBody
        ConfirmDialog(
            stringResource(R.string.comm_share_confirm_title),
            stringResource(R.string.comm_share_confirm_msg, selection.animalIds.size, shareFiles.size),
            {
                val ok = when (target) {
                    SHARE_EMAIL -> ShareLauncher.emailFiles(
                        context = context,
                        authority = viewModel.authority,
                        files = shareFiles,
                        mime = shareMime,
                        subject = shareSubject,
                        body = emailBody,
                        address = recipientEmail,
                    )
                    SHARE_MESSENGER -> ShareLauncher.messenger(context, messengerText)
                    else -> ShareLauncher.shareFiles(
                        context = context,
                        authority = viewModel.authority,
                        files = shareFiles,
                        mime = shareMime,
                        subject = shareSubject,
                        text = shareBody,
                        whatsappOnly = target == SHARE_WHATSAPP,
                    )
                }
                if (ok) viewModel.logShare(shareSubject) else launchErrorKey = "comm_error_no_app"
                shareTarget = null
            },
            { shareTarget = null },
        )
    }

    mediaToDelete?.let { item ->
        ConfirmDialog(
            stringResource(R.string.comm_media_delete),
            stringResource(R.string.comm_media_delete_msg, item.fileName),
            {
                captureViewModel.delete(item)
                mediaToDelete = null
            },
            { mediaToDelete = null },
        )
    }
}

// ─────────────────────────────── Helpers UI privés ───────────────────────────────

@Composable
private fun DossierSection(
    title: String,
    badge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (badge != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun DossierCheckRow(
    checked: Boolean,
    onToggle: () -> Unit,
    title: String,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureButtons(
    onPhoto: () -> Unit,
    onGallery: () -> Unit,
    onDocument: () -> Unit,
    onAudio: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = onPhoto) { Text(stringResource(R.string.comm_capture_photo)) }
        OutlinedButton(onClick = onGallery) { Text(stringResource(R.string.comm_capture_gallery)) }
        OutlinedButton(onClick = onDocument) { Text(stringResource(R.string.comm_capture_file)) }
        OutlinedButton(onClick = onAudio) { Text(stringResource(R.string.comm_capture_audio)) }
    }
}

@Composable
private fun MediaRow(
    media: CommMedia,
    file: File,
    checked: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        if (media.kind == CommMediaKind.PHOTO) {
            AsyncImage(
                model = file,
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop,
            )
        } else {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(kindLabelRes(media.kind)),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(media.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Formatter.formatFileSize(context, media.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.comm_media_delete))
        }
    }
}

@Composable
private fun RecipientDialog(
    contacts: List<Contact>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comm_recipient)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onSelect(null) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selectedId == null, onClick = { onSelect(null) })
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.comm_none))
                }
                contacts.forEach { contact ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(contact.id) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selectedId == contact.id, onClick = { onSelect(contact.id) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(contact.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(contactCategoryLabelRes(contact.category)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
    )
}

private fun contactCategoryLabelRes(category: ContactCategory): Int = when (category) {
    ContactCategory.VETERINARIAN -> R.string.comm_cat_vet
    ContactCategory.ADVISOR -> R.string.comm_cat_advisor
    ContactCategory.SUPPLIER -> R.string.comm_cat_supplier
    ContactCategory.BUYER -> R.string.comm_cat_buyer
    ContactCategory.LABORATORY -> R.string.comm_cat_lab
    ContactCategory.COOPERATIVE -> R.string.comm_cat_coop
    ContactCategory.OTHER -> R.string.comm_cat_other
}

private fun kindLabelRes(kind: CommMediaKind): Int = when (kind) {
    CommMediaKind.PHOTO -> R.string.comm_kind_photo
    CommMediaKind.VIDEO -> R.string.comm_kind_video
    CommMediaKind.AUDIO -> R.string.comm_kind_audio
    CommMediaKind.DOCUMENT -> R.string.comm_kind_document
}

private const val SHARE_ANDROID = "android"
private const val SHARE_WHATSAPP = "whatsapp"
private const val SHARE_EMAIL = "email"
private const val SHARE_MESSENGER = "messenger"