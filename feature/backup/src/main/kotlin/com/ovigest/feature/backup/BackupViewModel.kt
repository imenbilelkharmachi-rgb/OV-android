package com.ovigest.feature.backup

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.backup.BackupDomain
import com.ovigest.core.backup.BackupInspection
import com.ovigest.core.backup.BackupKind
import com.ovigest.core.backup.BackupManager
import com.ovigest.core.backup.BackupRecord
import com.ovigest.core.backup.BackupScheduler
import com.ovigest.core.backup.BackupSource
import com.ovigest.core.backup.RestoreReport
import com.ovigest.core.backup.RestoreSelection
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Restauration en attente de confirmation (aperçu vérifié). */
data class PendingRestore(val source: BackupSource, val inspection: BackupInspection)

data class BackupUiState(
    val history: List<BackupRecord> = emptyList(),
    val autoEnabled: Boolean = true,
    val lastAutoAtEpochMillis: Long? = null,
    val busy: Boolean = false,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
    val errorKey: String? = null,
    val share: BackupRecord? = null,
    val pending: PendingRestore? = null,
    val lastReport: RestoreReport? = null,
    /** A3 : Uri SAF en attente de mot de passe — portée ViewModel, plus de var top-level. */
    val pendingExternalUri: Uri? = null,
)

/**
 * LOT 1 — UI sauvegarde/restauration. Toutes les opérations passent par BackupManager
 * (chiffrement, intégrité, transaction, sécurité). Le mot de passe de la restauration
 * en cours est conservé hors état Compose et effacé après usage.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val manager: BackupManager,
    private val scheduler: BackupScheduler,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val local = MutableStateFlow(BackupUiState())
    private var pendingPassword: CharArray? = null

    val state: StateFlow<BackupUiState> = combine(
        manager.observeHistory(),
        settingsRepository.observePreferences(),
        local,
    ) { history, prefs, current ->
        current.copy(
            history = history,
            autoEnabled = prefs.autoBackupEnabled,
            lastAutoAtEpochMillis = prefs.lastAutoBackupAtEpochMillis,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    fun clearMessage() { local.value = local.value.copy(messageKey = null, messageArgs = emptyList()) }
    fun clearError() { local.value = local.value.copy(errorKey = null) }
    fun clearShare() { local.value = local.value.copy(share = null) }
    fun shareIntent(record: BackupRecord): Intent = manager.shareIntent(record)

    fun cancelPending() {
        // CORRECTIF : CharArray.fill attend un Char — effacement avec le caractère nul.
        pendingPassword?.fill('\u0000')
        pendingPassword = null
        local.value = local.value.copy(pending = null)
    }

    private fun runOperation(block: suspend () -> Unit) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.value = local.value.copy(busy = true, errorKey = null, messageKey = null)
            try {
                block()
            } finally {
                local.value = local.value.copy(busy = false)
            }
        }
    }

    private fun fail(result: AppResult.Failure) {
        local.value = local.value.copy(errorKey = result.error.messageKey)
    }

    // ---- Création ----
    fun createBackup(password: String, incremental: Boolean) = runOperation {
        when (val result = manager.createManualBackup(password.toCharArray(), incremental)) {
            is AppResult.Success -> local.value = local.value.copy(
                messageKey = if (incremental) "backup_created_incremental" else "backup_created",
            )
            is AppResult.Failure -> fail(result)
        }
    }

    // ---- Inspection (source locale ou fichier importé) ----
    fun inspectLocal(record: BackupRecord, password: String) = inspect(
        BackupSource.Local(record.relativePath), password,
    )

    fun inspectExternal(uri: Uri, password: String) = inspect(BackupSource.External(uri), password)

    private fun inspect(source: BackupSource, password: String) = runOperation {
        val chars = password.toCharArray() // vide autorisé : mode DEVICE
        val provided = if (chars.isEmpty()) null else chars
        when (val result = manager.inspect(source, provided)) {
            is AppResult.Success -> {
                // inspect() efface le tableau fourni ; on re-dérive une copie pour la restauration.
                pendingPassword = if (password.isEmpty()) null else password.toCharArray()
                local.value = local.value.copy(pending = PendingRestore(source, result.data))
            }
            is AppResult.Failure -> fail(result)
        }
    }

    // ---- Vérification ----
    fun verifyLocal(record: BackupRecord, password: String) = runOperation {
        val chars = password.toCharArray()
        when (val result = manager.verify(BackupSource.Local(record.relativePath), if (chars.isEmpty()) null else chars)) {
            is AppResult.Success -> local.value = local.value.copy(
                messageKey = "backup_verified",
                messageArgs = listOf(result.data.manifest.entries.size),
            )
            is AppResult.Failure -> fail(result)
        }
    }

    // ---- Restauration ----
    fun confirmRestore(selection: RestoreSelection) = runOperation {
        val pending = local.value.pending ?: return@runOperation
        val password = pendingPassword?.copyOf()
        when (val result = manager.restore(pending.source, password, selection)) {
            is AppResult.Success -> {
                pendingPassword?.fill('\u0000')
                pendingPassword = null
                local.value = local.value.copy(
                    pending = null,
                    lastReport = result.data,
                    messageKey = "backup_restore_done",
                    messageArgs = listOf(result.data.rowsRestored, result.data.filesRestored),
                )
            }
            is AppResult.Failure -> {
                password?.fill('\u0000')
                fail(result)
            }
        }
    }

    // ---- Gestion ----
    fun delete(record: BackupRecord) = runOperation {
        when (val result = manager.deleteBackup(record.id)) {
            is AppResult.Success -> local.value = local.value.copy(messageKey = "backup_deleted")
            is AppResult.Failure -> fail(result)
        }
    }

    fun share(record: BackupRecord) { local.value = local.value.copy(share = record) }

    fun setAuto(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoBackupEnabled(enabled)
            if (enabled) scheduler.schedule() else scheduler.cancel()
        }
    }

    override fun onCleared() {
        pendingPassword?.fill('\u0000')
        pendingPassword = null
    }

    fun setPendingExternal(uri: Uri) { local.value = local.value.copy(pendingExternalUri = uri) }
    fun clearPendingExternal() { local.value = local.value.copy(pendingExternalUri = null) }
}