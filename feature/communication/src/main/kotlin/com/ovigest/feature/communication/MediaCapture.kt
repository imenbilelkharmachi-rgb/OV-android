package com.ovigest.feature.communication

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.repository.CommunicationRepository
import com.ovigest.core.storage.CommunicationStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Capture/import SANS permission dangereuse : caméra (TakePicture), Photo Picker, SAF, enregistreur.
 * Chaque contenu est COPIÉ dans le stockage privé puis référencé en base (CommMedia).
 */
@HiltViewModel
class MediaCaptureViewModel @Inject constructor(
    private val storage: CommunicationStorage,
    private val repository: CommunicationRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey.asStateFlow()

    fun clearError() { _errorKey.value = null }

    suspend fun prepareCamera(): Pair<String, Uri>? = try {
        storage.newCameraTarget()
    } catch (_: Exception) {
        _errorKey.value = "comm_error_camera"; null
    }

    fun onCameraResult(fileName: String?, success: Boolean) {
        if (fileName == null) return
        viewModelScope.launch {
            if (!success) { storage.deleteMediaFile(fileName); return@launch }
            val file = storage.mediaFile(fileName)
            register(file.name, "image/jpeg", file.length(), CommMediaKind.PHOTO)
        }
    }

    fun importVisual(uri: Uri) = import(uri)
    fun importDocument(uri: Uri) = import(uri)
    fun importAudio(uri: Uri) = import(uri)

    private fun import(uri: Uri) {
        viewModelScope.launch {
            when (val result = storage.import(uri)) {
                is AppResult.Success -> {
                    val imp = result.data
                    val kind = when {
                        imp.mimeType.startsWith("image/") -> CommMediaKind.PHOTO
                        imp.mimeType.startsWith("video/") -> CommMediaKind.VIDEO
                        imp.mimeType.startsWith("audio/") -> CommMediaKind.AUDIO
                        else -> CommMediaKind.DOCUMENT
                    }
                    register(imp.file.name, imp.mimeType, imp.sizeBytes, kind)
                }
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
            }
        }
    }

    private suspend fun register(fileName: String, mime: String, size: Long, kind: CommMediaKind) {
        val result = repository.addMedia(
            CommMedia(id = newUuid(), fileName = fileName, mimeType = mime, kind = kind,
                sizeBytes = size, createdAt = clock.now())
        )
        if (result is AppResult.Failure) _errorKey.value = result.error.messageKey
    }

    fun delete(media: CommMedia) {
        viewModelScope.launch {
            repository.deleteMedia(media.id)
            storage.deleteMediaFile(media.fileName)
        }
    }
}

/** Rangée de capture native : Photo (caméra), Galerie (Photo Picker), Fichier (SAF), Audio (enregistreur). */
@Composable
fun MediaCaptureRow(
    modifier: Modifier = Modifier,
    viewModel: MediaCaptureViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val error by viewModel.errorKey.collectAsStateWithLifecycle()
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var recorderMissing by remember { mutableStateOf(false) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        viewModel.onCameraResult(pendingCamera, ok)
        pendingCamera = null
    }
    val pickVisual = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::importVisual)
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importDocument)
    }
    val recordAudio = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.let(viewModel::importAudio)
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    viewModel.prepareCamera()?.let { (name, uri) ->
                        pendingCamera = name
                        takePicture.launch(uri)
                    }
                }
            }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.comm_capture_photo)) }
            OutlinedButton(onClick = {
                pickVisual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.comm_capture_gallery)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { openDocument.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.comm_capture_file))
            }
            OutlinedButton(onClick = {
                try {
                    recordAudio.launch(Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION))
                } catch (_: ActivityNotFoundException) {
                    recorderMissing = true
                }
            }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.comm_capture_audio)) }
        }
        CommunicationError(error)
        if (recorderMissing) CommunicationError("comm_error_recorder")
    }
}