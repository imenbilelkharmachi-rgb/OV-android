package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/** Préférences applicatives (DataStore). Les données métier restent dans Room. */
interface SettingsRepository {
    fun observePreferences(): Flow<AppPreferences>
    suspend fun setLanguage(language: AppLanguage?): AppResult<Unit>
    suspend fun setCurrency(code: String): AppResult<Unit>
    /** Première création : aligne la devise sur le pays ; mises à jour suivantes : conserve la devise choisie. */
    suspend fun createOrUpdateFarm(name: String, ownerName: String?, country: FarmCountry): AppResult<FarmProfile>
    suspend fun completeOnboarding(): AppResult<Unit>
    suspend fun setHighContrast(enabled: Boolean): AppResult<Unit>
    /** Thème clair/sombre/automatique : choix persistant, appliqué à toute l'application. */
    suspend fun setThemeMode(mode: ThemeMode): AppResult<Unit>
    suspend fun setDynamicColor(enabled: Boolean): AppResult<Unit>
    suspend fun setMilkRecordingEnabled(enabled: Boolean): AppResult<Unit>
    suspend fun setAutoBackupEnabled(enabled: Boolean): AppResult<Unit>
    /** MODULE CONSEILS : activation/désactivation persistante, sans suppression des données du module. */
    suspend fun setAdviceEnabled(enabled: Boolean): AppResult<Unit>
    suspend fun setTaskRemindersEnabled(enabled: Boolean): AppResult<Unit>
    suspend fun setTaskReminderHour(hour: Int): AppResult<Unit>
}