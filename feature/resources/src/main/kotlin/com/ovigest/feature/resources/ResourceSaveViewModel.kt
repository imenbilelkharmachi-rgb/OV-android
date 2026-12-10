package com.ovigest.feature.resources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.interop.ExternalLinkKind
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.common.interop.GeoLinks
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import com.ovigest.core.domain.repository.AttachmentRepository
import com.ovigest.core.domain.repository.ResourceRepository
import com.ovigest.core.storage.ImportedFileCopier
import com.ovigest.core.storage.SharedDraft
import com.ovigest.core.storage.SharedInbox
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Enregistrement d'un partage entrant : détecte le type (lien / vidéo YouTube / lieu GPS /
 * note / fichiers), pré-remplit les champs, puis enregistre la ressource et/ou importe les
 * fichiers via le pipeline attachments existant. Le brouillon n'est vidé qu'après succès.
 */
@HiltViewModel
class ResourceSaveViewModel @Inject constructor(
    private val inbox: SharedInbox,
    private val resourceRepository: ResourceRepository,
    private val attachmentRepository: AttachmentRepository,
    directory: ResourceOwnerDirectory,
    private val fileCopier: ImportedFileCopier,
    private val clock: AppClock,
) : ViewModel() {

    enum class SaveMode { LINK, VIDEO, PLACE, NOTE, FILES, EMPTY }

    data class SaveUiState(
        val mode: SaveMode = SaveMode.EMPTY,
        val title: String = "",
        val url: String = "",
        val latitude: String = "",
        val longitude: String = "",
        val note: String = "",
        val ownerType: String? = null,
        val ownerId: String? = null,
        val fileCount: Int = 0,
        val sharedText: String? = null,
        val saving: Boolean = false,
    )

    private val draft: SharedDraft? = inbox.draft.value
    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<SaveUiState> = _state

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey
    fun clearError() { _errorKey.value = null }

    val ownerOptions = directory.options.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val ownerNames = directory.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private fun initialState(): SaveUiState {
        val d = draft ?: return SaveUiState()
        val text = d.text?.trim()?.ifBlank { null }
        val urls = text?.let(ExternalLinks::extractUrls).orEmpty()
        val firstUrl = urls.firstOrNull { ExternalLinks.normalizeUrl(it) != null }
        val geo = text?.let(GeoLinks::parse)
        val mode = when {
            d.uris.isNotEmpty() -> SaveMode.FILES
            geo != null -> SaveMode.PLACE
            firstUrl != null && ExternalLinks.classify(firstUrl) == ExternalLinkKind.YOUTUBE -> SaveMode.VIDEO
            firstUrl != null -> SaveMode.LINK
            text != null -> SaveMode.NOTE
            else -> SaveMode.EMPTY
        }
        val defaultTitle = d.subject?.trim()?.ifBlank { null }
            ?: geo?.label
            ?: firstUrl?.let { ExternalLinks.hostOf(it) }
            ?: text?.take(40)
            ?: ""
        return SaveUiState(
            mode = mode,
            title = defaultTitle,
            url = firstUrl ?: "",
            latitude = geo?.let { String.format(Locale.ROOT, "%.6f", it.latitude) } ?: "",
            longitude = geo?.let { String.format(Locale.ROOT, "%.6f", it.longitude) } ?: "",
            note = if (mode == SaveMode.NOTE) text ?: "" else "",
            fileCount = d.uris.size,
            sharedText = text,
        )
    }

    fun setTitle(value: String) { _state.value = _state.value.copy(title = value) }
    fun setUrl(value: String) { _state.value = _state.value.copy(url = value) }
    fun setLatitude(value: String) { _state.value = _state.value.copy(latitude = value) }
    fun setLongitude(value: String) { _state.value = _state.value.copy(longitude = value) }
    fun setNote(value: String) { _state.value = _state.value.copy(note = value) }
    fun setOwner(type: String?, id: String?) { _state.value = _state.value.copy(ownerType = type, ownerId = id) }

    fun save(onDone: () -> Unit) {
        val current = _state.value
        if (current.saving || current.mode == SaveMode.EMPTY) return
        _state.value = current.copy(saving = true)
        viewModelScope.launch {
            var ok = true
            val ownerType = current.ownerType
            val ownerId = current.ownerId
            val text = draft?.text?.trim()?.ifBlank { null }

            // 1) Ressource texte (lien / vidéo / lieu / note) — en mode fichiers, seulement si du texte accompagne.
            val kind: ResourceKind? = when (current.mode) {
                SaveMode.LINK -> ResourceKind.LINK
                SaveMode.VIDEO -> ResourceKind.VIDEO
                SaveMode.PLACE -> ResourceKind.PLACE
                SaveMode.NOTE -> ResourceKind.NOTE
                SaveMode.FILES -> if (text != null) ResourceKind.NOTE else null
                SaveMode.EMPTY -> null
            }
            if (kind != null) {
                val now = clock.now()
                val title = current.title.ifBlank { text?.take(40) ?: "" }
                val normalizedUrl = current.url.trim().ifBlank { null }?.let { ExternalLinks.normalizeUrl(it) ?: it }
                val resource = Resource(
                    id = newUuid(), kind = kind, title = title,
                    url = normalizedUrl,
                    latitude = current.latitude.trim().replace(',', '.').toDoubleOrNull(),
                    longitude = current.longitude.trim().replace(',', '.').toDoubleOrNull(),
                    note = current.note.trim().ifBlank { if (kind == ResourceKind.NOTE) text else null },
                    ownerType = ownerType, ownerId = ownerId,
                    createdAt = now, updatedAt = now,
                )
                when (val result = resourceRepository.saveResource(resource)) {
                    is AppResult.Failure -> { _errorKey.value = result.error.messageKey; ok = false }
                    is AppResult.Success -> Unit
                }
            }

            // 2) Fichiers joints (pipeline attachments existant : copie privée + SHA-256 + sync).
            val uris = draft?.uris.orEmpty()
            if (uris.isNotEmpty()) {
                val targetType = ownerType ?: EntityTypes.FARM
                val targetId = ownerId ?: EntityTypes.FARM
                for (uri in uris.take(SharedInbox.MAX_FILES)) {
                    when (val copied = fileCopier.import(uri)) {
                        is AppResult.Success -> {
                            val file = copied.data
                            val attKind = if (file.mimeType?.startsWith("image/") == true) AttachmentKind.PHOTO else AttachmentKind.DOCUMENT
                            val now = clock.now()
                            val result = attachmentRepository.saveAttachment(
                                Attachment(newUuid(), targetType, targetId, attKind, file.fileName, file.relativePath, file.mimeType, file.sizeBytes, file.sha256, now, now),
                            )
                            if (result is AppResult.Failure) { _errorKey.value = result.error.messageKey; ok = false }
                        }
                        is AppResult.Failure -> { _errorKey.value = copied.error.messageKey; ok = false }
                    }
                }
            }

            if (ok) {
                inbox.clear()
                onDone()
            } else {
                if (_errorKey.value == null) _errorKey.value = "resources_error_nothing_to_save"
                _state.value = _state.value.copy(saving = false)
            }
        }
    }

    fun cancel(onDone: () -> Unit) {
        inbox.clear()
        onDone()
    }
}