package com.ovigest.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
  * LOT 1 — Instantané sérialisable des réglages pour la sauvegarde complète.
  * N'inclut JAMAIS l'identité d'appareil (fichier séparé, exigence sync) ni le
  * curseur de sauvegarde (état local recalculé après restauration).
  * LOT ASSISTANT+ : les rappels de tâches voyagent désormais avec les réglages.
  */
@Serializable
data class SettingsSnapshot(
    val language: String? = null,
    val currency: String = "TND",
    val farmName: String? = null,
    val farmOwner: String? = null,
    val farmCountry: String? = null,
    val farmCreatedAtEpochMillis: Long? = null,
    val onboardingCompleted: Boolean = false,
    val highContrast: Boolean = false,
    val dynamicColor: Boolean = false,
    /** Thème clair/sombre/automatique : le choix voyage avec la sauvegarde des réglages. */
    val themeMode: String = "system",
    val milkRecordingEnabled: Boolean = false,
    val autoBackupEnabled: Boolean = true,
    /** MODULE CONSEILS : le choix d'activation voyage avec la sauvegarde des réglages. */
    val adviceEnabled: Boolean = true,
    val taskRemindersEnabled: Boolean = false,
    val taskReminderHour: Int = 7,
)

@Singleton
class SettingsSnapshotStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private suspend fun prefs(): Preferences = dataStore.data
        .catch { t -> if (t is IOException) emit(emptyPreferences()) else throw t }
        .first()
    suspend fun export(): String {
        val p = prefs()
        return json.encodeToString(
            SettingsSnapshot.serializer(),
            SettingsSnapshot(
                language = p[SettingsKeys.LANGUAGE],
                currency = p[SettingsKeys.CURRENCY] ?: "TND",
                farmName = p[SettingsKeys.FARM_NAME],
                farmOwner = p[SettingsKeys.FARM_OWNER],
                farmCountry = p[SettingsKeys.FARM_COUNTRY],
                farmCreatedAtEpochMillis = p[SettingsKeys.FARM_CREATED_AT],
                onboardingCompleted = p[SettingsKeys.ONBOARDING] ?: false,
                highContrast = p[SettingsKeys.HIGH_CONTRAST] ?: false,
                dynamicColor = p[SettingsKeys.DYNAMIC_COLOR] ?: false,
                themeMode = p[SettingsKeys.THEME_MODE] ?: "system",
                milkRecordingEnabled = p[SettingsKeys.MILK] ?: false,
                autoBackupEnabled = p[SettingsKeys.AUTO_BACKUP] ?: true,
                adviceEnabled = p[SettingsKeys.ADVICE_ENABLED] ?: true,
                taskRemindersEnabled = p[SettingsKeys.TASK_REMINDERS_ENABLED] ?: false,
                taskReminderHour = (p[SettingsKeys.TASK_REMINDER_HOUR] ?: 7).coerceIn(0, 23),
            ),
        )
    }
    /** Restauration : remplacement intégral des réglages (procédure contrôlée). */
    suspend fun import(snapshotJson: String) {
        val s = json.decodeFromString(SettingsSnapshot.serializer(), snapshotJson)
        dataStore.edit { p ->
            p.clear()
            s.language?.let { p[SettingsKeys.LANGUAGE] = it }
            p[SettingsKeys.CURRENCY] = s.currency
            s.farmName?.let { p[SettingsKeys.FARM_NAME] = it }
            s.farmOwner?.let { p[SettingsKeys.FARM_OWNER] = it }
            s.farmCountry?.let { p[SettingsKeys.FARM_COUNTRY] = it }
            s.farmCreatedAtEpochMillis?.let { p[SettingsKeys.FARM_CREATED_AT] = it }
            p[SettingsKeys.ONBOARDING] = s.onboardingCompleted
            p[SettingsKeys.HIGH_CONTRAST] = s.highContrast
            p[SettingsKeys.DYNAMIC_COLOR] = s.dynamicColor
            p[SettingsKeys.THEME_MODE] = s.themeMode
            p[SettingsKeys.MILK] = s.milkRecordingEnabled
            p[SettingsKeys.AUTO_BACKUP] = s.autoBackupEnabled
            p[SettingsKeys.ADVICE_ENABLED] = s.adviceEnabled
            p[SettingsKeys.TASK_REMINDERS_ENABLED] = s.taskRemindersEnabled
            p[SettingsKeys.TASK_REMINDER_HOUR] = s.taskReminderHour.coerceIn(0, 23)
        }
    }
    // ---- État local de sauvegarde (non exporté) ----
    suspend fun backupCursor(): Long = prefs()[SettingsKeys.BACKUP_CURSOR] ?: 0L
    suspend fun setBackupCursor(version: Long) { dataStore.edit { it[SettingsKeys.BACKUP_CURSOR] = version } }
    suspend fun autoBackupEnabled(): Boolean = prefs()[SettingsKeys.AUTO_BACKUP] ?: true
    suspend fun setLastAutoBackupAt(epochMillis: Long) { dataStore.edit { it[SettingsKeys.LAST_AUTO_BACKUP] = epochMillis } }
}