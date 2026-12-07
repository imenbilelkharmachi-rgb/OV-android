package com.ovigest.feature.taskassistant.reminder

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CHOIX TECHNIQUE ASSUMÉ : WorkManager périodique quotidien, PAS d'alarmes exactes
 * (pattern BackupScheduler : pas de SCHEDULE_EXACT_ALARM, Doze toléré, sync offline-first).
 *
 * CORRECTIF B6 — garde anti-ré-ancrage PERSISTANTE : la config (heure) est mémorisée ;
 * un cold start avec la même config ne ré-enqueue RIEN (KEEP implicite). UPDATE n'est
 * émis que lorsque l'heure change réellement → l'initiale delay reste stable.
 * Point d'appel UNIQUE : collecteur de OvigestApplication (aucune duplication ViewModel).
 */
@Singleton
class TaskReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun apply(enabled: Boolean, hour: Int) {
        val workManager = WorkManager.getInstance(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!enabled) {
            workManager.cancelUniqueWork(WORK_NAME)
            prefs.edit().remove(KEY_CONFIG).apply()
            return
        }

        val h = hour.coerceIn(0, 23)
        val config = "hour=$h"
        if (prefs.getString(KEY_CONFIG, null) == config) return // déjà planifié à cette heure

        val request = PeriodicWorkRequestBuilder<TaskReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(initialDelay(h))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED) // 100 % hors ligne
                    .build(),
            )
            .build()

        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        prefs.edit().putString(KEY_CONFIG, config).apply()
    }

    private fun initialDelay(hour: Int): Duration {
        val now = LocalDateTime.now()
        var next = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    companion object {
        const val WORK_NAME = "ta_reminder_daily"
        private const val PREFS = "ta_scheduler"
        private const val KEY_CONFIG = "config"
    }
}