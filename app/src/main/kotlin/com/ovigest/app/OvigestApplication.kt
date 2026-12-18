package com.ovigest.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ovigest.core.backup.BackupScheduler
import com.ovigest.core.common.concurrent.ApplicationScope
import com.ovigest.core.copilot.CopilotPreferences
import com.ovigest.core.datastore.TaskAssistantPreferences
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.feature.decision.reminder.CopilotReminderScheduler
import com.ovigest.feature.taskassistant.reminder.TaskReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Point d'entrée : graphe Hilt, WorkManager configuré pour @HiltWorker (LOT 1),
 * aucune initialisation réseau.
 *
 * CORRECTIF A1 (LOT 1) — la planification de la sauvegarde automatique est
 * désormais RÉACTIVE : le drapeau autoBackupEnabled est observé en continu
 * (et non plus lu une seule fois au démarrage).
 *
 * LOT ASSISTANT — même principe pour les rappels de tâches : le collecteur
 * applicatif est l'UNIQUE point de planification (aucune duplication dans les
 * ViewModels). La garde interne du scheduler empêche tout ré-ancrage du worker
 * à chaque démarrage à froid.
 *
 * LOT COPILOT TRANSVERSAL — même principe pour les rappels du copilot (échéances
 * des actions validées) : collecteur applicatif UNIQUE, scheduler à garde persistante,
 * 100 % hors ligne. Les deux systèmes de rappels sont indépendants (canaux distincts).
 */
@HiltAndroidApp
class OvigestApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var backupScheduler: BackupScheduler
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var taskAssistantPreferences: TaskAssistantPreferences
    @Inject lateinit var taskReminderScheduler: TaskReminderScheduler
    @Inject lateinit var copilotPreferences: CopilotPreferences
    @Inject lateinit var copilotReminderScheduler: CopilotReminderScheduler

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        // --- Sauvegarde automatique (comportement historique inchangé) ---
        applicationScope.launch {
            settingsRepository.observePreferences()
                .map { it.autoBackupEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (enabled) backupScheduler.schedule() else backupScheduler.cancel()
                }
        }

        // --- LOT ASSISTANT : rappels quotidiens de tâches ---
        applicationScope.launch {
            taskAssistantPreferences.settings
                .map { it.enabled to it.hour }
                .distinctUntilChanged()
                .collect { (enabled, hour) ->
                    taskReminderScheduler.apply(enabled, hour)
                }
        }

        // --- LOT COPILOT TRANSVERSAL : rappels quotidiens des échéances d'actions suivies ---
        applicationScope.launch {
            copilotPreferences.reminderSettings
                .map { it.enabled to it.hour }
                .distinctUntilChanged()
                .collect { (enabled, hour) ->
                    copilotReminderScheduler.apply(enabled, hour)
                }
        }
    }
}