package com.ovigest.feature.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.sync.SyncConflictInfo
import com.ovigest.core.sync.SyncManager
import com.ovigest.core.sync.SyncPeerInfo
import com.ovigest.core.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SyncUiState(
    val status: SyncStatus = SyncStatus(),
    val peers: List<SyncPeerInfo> = emptyList(),
    val conflicts: List<SyncConflictInfo> = emptyList(),
    val localName: String = "OVIGEST",
    /** CORRECTIF C4 : échec de résolution de conflit — jamais silencieux. */
    val resolveErrorKey: String? = null,
)

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val manager: SyncManager,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _resolveError = MutableStateFlow<String?>(null)

    val state: StateFlow<SyncUiState> = combine(
        manager.status,
        manager.peers,
        manager.conflicts,
        settingsRepository.observePreferences(),
        _resolveError,
    ) { status, peers, conflicts, prefs, resolveError ->
        SyncUiState(status, peers, conflicts, prefs.farm?.name ?: "OVIGEST", resolveError)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncUiState())

    fun advertise() = manager.advertise(state.value.localName)
    fun discover() = manager.discover(state.value.localName)
    fun connect(endpointId: String) = manager.connect(endpointId)
    fun approve(endpointId: String) = manager.approve(endpointId)
    fun reject(endpointId: String) = manager.reject(endpointId)
    fun stopAll() = manager.stopAll()
    fun clearError() = manager.clearError()
    fun clearResolveError() { _resolveError.value = null }


    fun resolve(conflictId: String, useRemote: Boolean) {
        viewModelScope.launch {
            _resolveError.value = null
            val result = manager.resolveConflict(conflictId, useRemote)
            if (result is AppResult.Failure) _resolveError.value = result.error.messageKey
        }
    }
}