package com.ovigest.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val language: AppLanguage? = null,
    val farmName: String = "",
    val ownerName: String = "",
    val country: FarmCountry = FarmCountry.TUNISIA,
    val saving: Boolean = false,
    val errorKey: String? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state

    /**
     * CORRECTIF A4 (LOT 1) — lecture INITIALE unique (first()) au lieu d'une
     * collecte continue : la langue persistée est restaurée à l'ouverture
     * (recréation d'activité, changement de langue via LocaleManager), mais une
     * émission DataStore antérieure ne peut plus écraser un choix de chip fait
     * entre-temps (course tap ↔ émission en vol). Les Réglages étant
     * inaccessibles pendant l'onboarding, aucune mise à jour externe n'est
     * possible pendant la saisie : la collecte continue était superflue.
     */
    init {
        viewModelScope.launch {
            val prefs = settingsRepository.observePreferences().first()
            _state.update { it.copy(language = prefs.language) }
        }
    }

    fun setLanguage(language: AppLanguage?) {
        viewModelScope.launch { settingsRepository.setLanguage(language) }
    }

    fun setFarmName(value: String) = _state.update { it.copy(farmName = value, errorKey = null) }
    fun setOwnerName(value: String) = _state.update { it.copy(ownerName = value) }
    fun setCountry(value: FarmCountry) = _state.update { it.copy(country = value) }

    /**
     * CORRECTIF A2 — le résultat de completeOnboarding() est désormais traité :
     * un échec DataStore était ignoré (saving=false mais onboarding non complété),
     * laissant l'utilisateur bloqué sans message. Garde anti-double-soumission
     * alignée sur l'état désactivé du bouton.
     */
    fun submit() {
        val current = _state.value
        if (current.saving) return
        if (current.farmName.isBlank()) {
            _state.update { it.copy(errorKey = "error_farm_name_required") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorKey = null) }
            when (val farm = settingsRepository.createOrUpdateFarm(current.farmName, current.ownerName.ifBlank { null }, current.country)) {
                is AppResult.Success -> {
                    when (val completed = settingsRepository.completeOnboarding()) {
                        is AppResult.Success -> _state.update { it.copy(saving = false) }
                        is AppResult.Failure -> _state.update { it.copy(saving = false, errorKey = completed.error.messageKey) }
                    }
                }
                is AppResult.Failure -> _state.update { it.copy(saving = false, errorKey = farm.error.messageKey) }
            }
        }
    }
}