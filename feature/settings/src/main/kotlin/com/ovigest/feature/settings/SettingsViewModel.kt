package com.ovigest.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.ThemeMode
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * État du module Réglages. [preferences] null = chargement initial (spinner).
 * [messageKey]/[messageArgs] : succès localisés (pattern Production/Growth) ;
 * [errorKey] : clé stable traduite par ErrorText (jamais de donnée sensible).
 */
data class SettingsUiState(
    val preferences: AppPreferences? = null,
    val busy: Boolean = false,
    val errorKey: String? = null,
    val messageKey: String? = null,
    val messageArgs: List<Any> = emptyList(),
)

/**
 * CORRECTIFS (audit du module) :
 * - F1 : chaque mutation TRAITE le AppResult du repository — un échec DataStore
 *   devient visible (errorKey), jamais silencieux.
 * - F6 : garde anti-écriture-redondante (valeur déjà active → aucune écriture,
 *   aucune émission de flux). Lecture défensive : préférences non encore chargées
 *   → l'écriture passe (le repository reste la source de vérité).
 * - F7 : mutations SÉRIALISÉES (Mutex) — l'ordre des taps est préservé, les retours
 *   (erreur/succès) ne s'entrelacent pas ; busyIndicator pour la sauvegarde du profil.
 * - F4 : édition du profil via createOrUpdateFarm (createdAt et devise existante
 *   préservés par le repository — aucune conversion inventée).
 * - F5 : sauvegarde automatique pilotable ici ; la planification WorkManager réagit
 *   via le collecteur applicatif existant (OvigestApplication, correctif A1) —
 *   AUCUNE duplication de scheduling dans ce module.
 *
 * LOT ASSISTANT+ — les rappels quotidiens de tâches sont pilotables ici via les
 * MÊMES clés DataStore que TaskAssistantPreferences (source unique) : le collecteur
 * de OvigestApplication reste l'UNIQUE point de planification WorkManager. Aucune
 * duplication de flux, aucun second DataStore, aucune planification dans ce ViewModel.
 *
 * Les signatures publiques des setters historiques sont conservées (compatibilité).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private data class LocalState(
        val busy: Boolean = false,
        val errorKey: String? = null,
        val messageKey: String? = null,
        val messageArgs: List<Any> = emptyList(),
    )

    private val local = MutableStateFlow(LocalState())

    /** Sérialise les écritures : ordre des taps préservé, retours non entrelacés. */
    private val writes = Mutex()

    val state: StateFlow<SettingsUiState> = combine(
        settingsRepository.observePreferences(),
        local,
    ) { prefs, l ->
        SettingsUiState(
            preferences = prefs,
            busy = l.busy,
            errorKey = l.errorKey,
            messageKey = l.messageKey,
            messageArgs = l.messageArgs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun clearError() {
        local.update { it.copy(errorKey = null) }
    }

    fun clearMessage() {
        local.update { it.copy(messageKey = null, messageArgs = emptyList()) }
    }

    /**
     * Exécute une mutation sérialisée. Le repository encapsule déjà ses exceptions
     * (appResultOf) ; toute annulation coroutine se propage normalement.
     */
    private fun mutate(
        busyIndicator: Boolean = false,
        successKey: String? = null,
        successArgs: List<Any> = emptyList(),
        block: suspend () -> AppResult<*>,
    ) {
        viewModelScope.launch {
            writes.withLock {
                local.update {
                    it.copy(
                        busy = it.busy || busyIndicator,
                        errorKey = null,
                        messageKey = null,
                        messageArgs = emptyList(),
                    )
                }
                val result = try {
                    block()
                } finally {
                    if (busyIndicator) local.update { it.copy(busy = false) }
                }
                when (result) {
                    is AppResult.Success ->
                        if (successKey != null) {
                            local.update { it.copy(messageKey = successKey, messageArgs = successArgs) }
                        }
                    is AppResult.Failure ->
                        local.update { it.copy(errorKey = result.error.messageKey) }
                }
            }
        }
    }

    /** Interrupteur : valeur identique → aucune écriture (F6). */
    private fun toggle(
        current: Boolean?,
        target: Boolean,
        write: suspend (Boolean) -> AppResult<Unit>,
    ) {
        if (current == target) return
        mutate { write(target) }
    }

    // ==================== Langue (RTL immédiat via LocaleController applicatif) ====================

    fun setLanguage(language: AppLanguage?) {
        val prefs = state.value.preferences
        if (prefs != null && prefs.language == language) return
        mutate { settingsRepository.setLanguage(language) }
    }

    // ==================== Devise (confirmation UI avant appel — F3) ====================

    fun setCurrency(code: String) {
        val prefs = state.value.preferences
        if (prefs != null && !SettingsLogic.isCurrencyChange(prefs.currencyCode, code)) return
        mutate(
            successKey = "settings_currency_changed",
            successArgs = listOf(code),
        ) { settingsRepository.setCurrency(code) }
    }

    // ==================== Affichage & options ====================

    fun setHighContrast(enabled: Boolean) =
        toggle(state.value.preferences?.highContrast, enabled) { settingsRepository.setHighContrast(it) }

    /**
     * Thème clair/sombre/automatique. Garde F6 : mode déjà actif → aucune écriture.
     * L'application visuelle est immédiate : OvigestApp observe les préférences et
     * résout le mode sombre effectif (SYSTEM = isSystemInDarkTheme()).
     */
    fun setThemeMode(mode: ThemeMode) {
        val prefs = state.value.preferences
        if (prefs != null && prefs.themeMode == mode) return
        mutate { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) =
        toggle(state.value.preferences?.dynamicColor, enabled) { settingsRepository.setDynamicColor(it) }

    fun setMilkRecording(enabled: Boolean) =
        toggle(state.value.preferences?.milkRecordingEnabled, enabled) { settingsRepository.setMilkRecordingEnabled(it) }

    fun setAdviceEnabled(enabled: Boolean) =
        toggle(state.value.preferences?.adviceEnabled, enabled) { settingsRepository.setAdviceEnabled(it) }

    /** F5 — le scheduling WorkManager réagit via OvigestApplication (aucun doublon ici). */
    fun setAutoBackupEnabled(enabled: Boolean) =
        toggle(state.value.preferences?.autoBackupEnabled, enabled) { settingsRepository.setAutoBackupEnabled(it) }

    // ==================== Rappels de tâches (LOT ASSISTANT+ — source DataStore unique) ====================

    /**
     * Active/coupe le rappel quotidien. La planification WorkManager est effectuée par
     * le collecteur de OvigestApplication (TaskReminderScheduler.apply) — JAMAIS ici.
     * La permission POST_NOTIFICATIONS est demandée par l'écran avant l'activation.
     */
    fun setTaskRemindersEnabled(enabled: Boolean) =
        toggle(state.value.preferences?.taskRemindersEnabled, enabled) { settingsRepository.setTaskRemindersEnabled(it) }

    /**
     * Heure indicative du rappel (0–23). Bornée ici ET dans le repository ;
     * aucune écriture si la valeur est déjà active (F6). L'UI n'écrit qu'en fin
     * de glissement (onValueChangeFinished) : pas de rafale d'écritures DataStore.
     */
    fun setTaskReminderHour(hour: Int) {
        val clamped = hour.coerceIn(0, 23)
        val prefs = state.value.preferences
        if (prefs != null && prefs.taskReminderHour == clamped) return
        mutate { settingsRepository.setTaskReminderHour(clamped) }
    }

    // ==================== Profil d'exploitation (F4) ====================

    /**
     * Création/édition : nom obligatoire (validation immédiate), responsable optionnel.
     * Le repository préserve createdAt et la devise choisie ; la devise par défaut
     * du pays ne s'applique qu'à la PREMIÈRE création (comportement existant, inchangé).
     */
    fun saveFarm(name: String, ownerName: String, country: FarmCountry) {
        if (local.value.busy) return
        SettingsLogic.farmNameErrorKey(name)?.let { key ->
            local.update { it.copy(errorKey = key) }
            return
        }
        val trimmed = SettingsLogic.normalizeFarmName(name)
        val owner = SettingsLogic.ownerOrNull(ownerName)
        mutate(busyIndicator = true, successKey = "settings_farm_saved") {
            settingsRepository.createOrUpdateFarm(trimmed, owner, country)
        }
    }
}