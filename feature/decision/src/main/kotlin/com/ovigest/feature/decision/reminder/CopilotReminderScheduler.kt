package com.ovigest.feature.decision.reminder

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
 * LOT COPILOT TRANSVERSAL — planification quotidienne des rappels du copilot.
 * MIROIR STRICT du pattern TaskReminderScheduler : WorkManager périodique (pas
 * d'alarme exacte, Doze toléré, 100 % hors ligne), garde anti-ré-ancrage persistante
 * (UPDATE uniquement quand l'heure change), point d'appel UNIQUE : OvigestApplication.
 */
@Singleton
class CopilotReminderScheduler @Inject constructor(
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
        if (prefs.getString(KEY_CONFIG, null) == config) return

        val request = PeriodicWorkRequestBuilder<CopilotReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(initialDelay(h))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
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
        const val WORK_NAME = "copilot_reminder_daily"
        private const val PREFS = "copilot_scheduler"
        private const val KEY_CONFIG = "config"
    }
}