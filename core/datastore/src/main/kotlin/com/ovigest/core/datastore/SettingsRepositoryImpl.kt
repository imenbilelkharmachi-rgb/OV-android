package com.ovigest.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val clock: AppClock,
) : SettingsRepository {
    
    /**
      * LOT 1 (A10) : DataStore peut lever IOException (lecture disque/corruption).
      * On repart de préférences vides plutôt que de crasher (local-first robuste) ;
      * toute autre exception est propagée (ne pas masquer un bug).
      */
    override fun observePreferences(): Flow<AppPreferences> = dataStore.data
        .catch { t ->
            if (t is IOException) emit(emptyPreferences()) else throw t
        }
        .map { it.toAppPreferences() }
    override suspend fun setLanguage(language: AppLanguage?): AppResult<Unit> = appResultOf {
        dataStore.edit { prefs ->
            if (language == null) prefs.remove(SettingsKeys.LANGUAGE) else prefs[SettingsKeys.LANGUAGE] = language.tag
        }
    }
    override suspend fun setCurrency(code: String): AppResult<Unit> = appResultOf {
        if (!CurrencyCatalog.isSupported(code)) throw AppException(appError("currency_unsupported", "error_currency_unsupported"))
        dataStore.edit { it[SettingsKeys.CURRENCY] = code }
    }
    override suspend fun createOrUpdateFarm(name: String, ownerName: String?, country: FarmCountry): AppResult<FarmProfile> = appResultOf {
        val trimmed = name.trim()
        if (trimmed.isBlank()) throw AppException(appError("farm_name_required", "error_farm_name_required"))
        val existing = dataStore.data.first()
        val createdAt = existing[SettingsKeys.FARM_CREATED_AT]?.let(Instant::ofEpochMilli) ?: clock.now()
        val firstCreation = existing[SettingsKeys.FARM_NAME].isNullOrBlank()
        dataStore.edit { prefs ->
            prefs[SettingsKeys.FARM_NAME] = trimmed
            val owner = ownerName?.trim().orEmpty()
            if (owner.isBlank()) prefs.remove(SettingsKeys.FARM_OWNER) else prefs[SettingsKeys.FARM_OWNER] = owner
            prefs[SettingsKeys.FARM_COUNTRY] = country.code
            prefs[SettingsKeys.FARM_CREATED_AT] = createdAt.toEpochMilli()
            if (firstCreation) prefs[SettingsKeys.CURRENCY] = country.defaultCurrency
        }
        FarmProfile(trimmed, ownerName?.trim()?.takeIf { it.isNotBlank() }, country, createdAt)
    }
    override suspend fun completeOnboarding(): AppResult<Unit> = appResultOf {
        val prefs = dataStore.data.first()
        if (prefs[SettingsKeys.FARM_NAME].isNullOrBlank()) throw AppException(appError("farm_name_required", "error_farm_name_required"))
        dataStore.edit { it[SettingsKeys.ONBOARDING] = true }
    }
    override suspend fun setHighContrast(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.HIGH_CONTRAST] = enabled }
    }
    override suspend fun setDynamicColor(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.DYNAMIC_COLOR] = enabled }
    }
    /** Thème : le choix survit au redémarrage ; SYSTEM = suivre le mode de l'appareil. */
    override suspend fun setThemeMode(mode: ThemeMode): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.THEME_MODE] = mode.storageKey }
    }
    override suspend fun setMilkRecordingEnabled(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.MILK] = enabled }
    }
    override suspend fun setAutoBackupEnabled(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.AUTO_BACKUP] = enabled }
    }
    /** MODULE CONSEILS : le choix survit au redémarrage ; aucune donnée du module n'est effacée. */
    override suspend fun setAdviceEnabled(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.ADVICE_ENABLED] = enabled }
    }

    override suspend fun setTaskRemindersEnabled(enabled: Boolean): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.TASK_REMINDERS_ENABLED] = enabled }
        Unit
    }

    override suspend fun setTaskReminderHour(hour: Int): AppResult<Unit> = appResultOf {
        dataStore.edit { it[SettingsKeys.TASK_REMINDER_HOUR] = hour.coerceIn(0, 23) }
        Unit
    }
}