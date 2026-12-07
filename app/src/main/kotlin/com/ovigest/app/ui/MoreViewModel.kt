package com.ovigest.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Visibilité du module Conseils dans le menu « Plus » : pilotée par le réglage persistant. */
@HiltViewModel
class MoreViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val adviceEnabled: StateFlow<Boolean> = settingsRepository.observePreferences()
        .map { it.adviceEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
}