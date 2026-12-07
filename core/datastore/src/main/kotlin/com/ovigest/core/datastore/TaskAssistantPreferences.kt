package com.ovigest.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appResultOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** État des rappels de tâches (source de vérité : DataStore settings partagé). */
data class TaskReminderSettings(
    val enabled: Boolean = false,
    val hour: Int = DEFAULT_HOUR,
) {
    companion object {
        const val DEFAULT_HOUR = 7
    }
}

/**
 * CORRECTIF B1 — façade sur le MÊME DataStore que SettingsRepositoryImpl
 * (clés SettingsKeys.TASK_REMINDERS_ENABLED / TASK_REMINDER_HOUR).
 * Avant : deux DataStores distincts → un toggle depuis Réglages n'atteignait
 * jamais le collecteur de OvigestApplication. Désormais : une seule source,
 * deux points d'écriture cohérents (Réglages + Assistant), aucun doublon de flux.
 */
@Singleton
class TaskAssistantPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<TaskReminderSettings> = dataStore.data.map { prefs ->
        TaskReminderSettings(
            enabled = prefs[SettingsKeys.TASK_REMINDERS_ENABLED] ?: false,
            hour = (prefs[SettingsKeys.TASK_REMINDER_HOUR] ?: TaskReminderSettings.DEFAULT_HOUR)
                .coerceIn(0, 23),
        )
    }

    suspend fun setEnabled(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.TASK_REMINDERS_ENABLED] = enabled }
        Unit
    }

    suspend fun setHour(hour: Int): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.TASK_REMINDER_HOUR] = hour.coerceIn(0, 23) }
        Unit
    }
}