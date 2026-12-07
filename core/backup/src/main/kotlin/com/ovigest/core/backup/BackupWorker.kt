package com.ovigest.core.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ovigest.core.common.result.AppResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Sauvegarde automatique quotidienne : archive COMPLÈTE chiffrée (clé d'appareil),
 * indépendante et restaurable seule (pas de chaîne incrémentale à gérer en arrière-plan).
 * Les incrémentales restent disponibles manuellement (curseur de version exact).
 */
@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val manager: BackupManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result =
        when (manager.createAutomaticBackup()) {
            is AppResult.Success -> Result.success()
            is AppResult.Failure -> if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
}