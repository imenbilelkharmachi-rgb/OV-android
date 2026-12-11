package com.ovigest.core.datastore

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.ThemeMode
import java.time.Instant

internal object SettingsKeys {

    val TASK_REMINDERS_ENABLED = booleanPreferencesKey("task_reminders_enabled")
    val TASK_REMINDER_HOUR = intPreferencesKey("task_reminder_hour")

    val LANGUAGE = stringPreferencesKey("language")
    val CURRENCY = stringPreferencesKey("currency")
    val FARM_NAME = stringPreferencesKey("farm_name")
    val FARM_OWNER = stringPreferencesKey("farm_owner")
    val FARM_COUNTRY = stringPreferencesKey("farm_country")
    val FARM_CREATED_AT = longPreferencesKey("farm_created_at")
    val ONBOARDING = booleanPreferencesKey("onboarding_completed")
    val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    /** Thème clair/sombre/automatique (storageKey stable de ThemeMode). */
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val MILK = booleanPreferencesKey("milk_enabled")
    // LOT 1 — sauvegarde
    val AUTO_BACKUP = booleanPreferencesKey("auto_backup_enabled")
    val LAST_AUTO_BACKUP = longPreferencesKey("last_auto_backup_at")
    /** Curseur de sauvegarde incrémentale : dernière version locale sauvegardée (incluse). */
    val BACKUP_CURSOR = longPreferencesKey("backup_cursor")
    // MODULE CONSEILS — activation persistante de l'assistant pédagogique.
    val ADVICE_ENABLED = booleanPreferencesKey("advice_enabled")
}

internal fun Preferences.toAppPreferences(): AppPreferences {
    val farmName = this[SettingsKeys.FARM_NAME]
    val farm = if (farmName.isNullOrBlank()) null else FarmProfile(
        name = farmName,
        ownerName = this[SettingsKeys.FARM_OWNER]?.takeIf { it.isNotBlank() },
        country = FarmCountry.fromCode(this[SettingsKeys.FARM_COUNTRY]),
        createdAt = Instant.ofEpochMilli(this[SettingsKeys.FARM_CREATED_AT] ?: 0L),
    )
    return AppPreferences(
        language = this[SettingsKeys.LANGUAGE]?.let(AppLanguage::fromTag),
        currencyCode = this[SettingsKeys.CURRENCY] ?: "TND",
        farm = farm,
        onboardingCompleted = this[SettingsKeys.ONBOARDING] ?: false,
        highContrast = this[SettingsKeys.HIGH_CONTRAST] ?: false,
        dynamicColor = this[SettingsKeys.DYNAMIC_COLOR] ?: false,
        themeMode = ThemeMode.fromStorage(this[SettingsKeys.THEME_MODE]),
        milkRecordingEnabled = this[SettingsKeys.MILK] ?: false,
        autoBackupEnabled = this[SettingsKeys.AUTO_BACKUP] ?: true,
        lastAutoBackupAtEpochMillis = this[SettingsKeys.LAST_AUTO_BACKUP],
        adviceEnabled = this[SettingsKeys.ADVICE_ENABLED] ?: true,
        // LOT ASSISTANT+ : les clés étaient écrites mais JAMAIS relues ici (toujours false/7).
        taskRemindersEnabled = this[SettingsKeys.TASK_REMINDERS_ENABLED] ?: false,
        taskReminderHour = (this[SettingsKeys.TASK_REMINDER_HOUR] ?: 7).coerceIn(0, 23),
    )
}