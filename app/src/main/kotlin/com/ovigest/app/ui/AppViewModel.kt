package com.ovigest.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.datastore.LocaleController
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Préférences racine : applique la langue (RTL inclus) puis expose l'état à l'UI. */
@HiltViewModel
class AppViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    localeController: LocaleController,
) : ViewModel() {
    val preferences: StateFlow<AppPreferences?> = settingsRepository.observePreferences()
        .onEach { localeController.apply(it.language) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}