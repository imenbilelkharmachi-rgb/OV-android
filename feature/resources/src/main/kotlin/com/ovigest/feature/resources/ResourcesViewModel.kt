package com.ovigest.feature.resources

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import com.ovigest.core.domain.repository.AttachmentRepository
import com.ovigest.core.domain.repository.ResourceRepository
import com.ovigest.core.storage.ImportedFileCopier
import com.ovigest.core.storage.PrivateStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Bibliothèque de ressources : liens/vidéos/lieux/notes (table resources) + fichiers
 * (table attachments, pipeline existant). Le filtre propriétaire vient de la route.
 */
@HiltViewModel
class ResourcesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val resourceRepository: ResourceRepository,
    private val attachmentRepository: AttachmentRepository,
    directory: ResourceOwnerDirectory,
    private val fileCopier: ImportedFileCopier,
    private val storage: PrivateStorage,
    private val clock: AppClock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ResourcesRoute>()
    val ownerType: String? = route.ownerType?.ifBlank { null }
    val ownerId: String? = route.ownerId?.ifBlank { null }
    private val ownerScoped: Boolean = ownerType != null && ownerId != null

    val filterKind = MutableStateFlow(ResourceFilterKind.ALL)
    val query = MutableStateFlow("")

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey
    fun clearError() { _errorKey.value = null }
    fun setErrorNoApp() { _errorKey.value = "resources_error_no_app" }

    val resources: StateFlow<List<Resource>> = (
        if (ownerScoped) resourceRepository.observeForOwner(ownerType!!, ownerId!!)
        else resourceRepository.observeAll()
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val visibleResources: StateFlow<List<Resource>> =
        combine(resources, filterKind, query) { list, kind, q ->
            list.filter { ResourceFilters.matches(it, kind, q) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val attachments: StateFlow<List<Attachment>> =
        attachmentRepository.observeForOwner(ownerType ?: EntityTypes.FARM, ownerId ?: EntityTypes.FARM)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ownerNames: StateFlow<Map<String, String>> =
        directory.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val ownerOptions: StateFlow<List<ResourceOwnerDirectory.OwnerOption>> =
        directory.options.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun attachmentFile(attachment: Attachment): File? =
        runCatching { storage.resolve(attachment.relativePath) }.getOrNull()?.takeIf { it.isFile }

    fun saveResource(
        existingId: String?,
        kind: ResourceKind,
        title: String,
        url: String?,
        latitude: Double?,
        longitude: Double?,
        note: String?,
        ownerType: String?,
        ownerId: String?,
    ) {
        viewModelScope.launch {
            val now = clock.now()
            val normalizedUrl = url?.let { ExternalLinks.normalizeUrl(it) ?: it }
            val resource = Resource(
                id = existingId ?: newUuid(),
                kind = kind,
                title = title,
                url = normalizedUrl,
                latitude = latitude,
                longitude = longitude,
                note = note,
                ownerType = ownerType,
                ownerId = ownerId,
                createdAt = now,
                updatedAt = now,
            )
            when (val result = resourceRepository.saveResource(resource)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> Unit
            }
        }
    }

    fun deleteResource(id: String) {
        viewModelScope.launch {
            when (val result = resourceRepository.deleteResource(id)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> Unit
            }
        }
    }

    fun deleteAttachment(id: String) {
        viewModelScope.launch { attachmentRepository.deleteAttachment(id) }
    }

    /** Import d'un fichier vers le stockage privé + table attachments (copie bornée + SHA-256 + sync). */
    fun importFile(uri: Uri, ownerType: String?, ownerId: String?, onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            val targetOwnerType = ownerType ?: EntityTypes.FARM
            val targetOwnerId = ownerId ?: EntityTypes.FARM
            when (val copied = fileCopier.import(uri)) {
                is AppResult.Success -> {
                    val file = copied.data
                    val kind = if (file.mimeType?.startsWith("image/") == true) AttachmentKind.PHOTO else AttachmentKind.DOCUMENT
                    val now = clock.now()
                    val result = attachmentRepository.saveAttachment(
                        Attachment(
                            id = newUuid(), ownerType = targetOwnerType, ownerId = targetOwnerId,
                            kind = kind, fileName = file.fileName, relativePath = file.relativePath,
                            mimeType = file.mimeType, sizeBytes = file.sizeBytes, sha256 = file.sha256,
                            createdAt = now, updatedAt = now,
                        ),
                    )
                    if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
                }
                is AppResult.Failure -> _errorKey.value = copied.error.messageKey
            }
            onFinished()
        }
    }
}