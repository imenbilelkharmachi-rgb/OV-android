package com.ovigest.feature.decision

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.copilot.CopilotCenter
import com.ovigest.core.copilot.CopilotDigest
import com.ovigest.core.decision.Recommendation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/**
 * LOT COPILOT TRANSVERSAL — ViewModel du copilote, obtenu AU NIVEAU DE LA COQUILLE
 * (OvigestApp, hiltViewModel() → portée activité) : le même instance alimente le bouton
 * de la barre supérieure (badge) et la popup, dans TOUS les modules.
 *
 * Les décisions sont déléguées à CopilotCenter (écriture Assistant sans doublon,
 * historique, séquence). Une erreur métier est surface via [error] (bandeau discret),
 * jamais un crash ni une donnée inventée.
 *
 * CORRECTIF AUDIT A10 : [focusActions] — une popup déclenchée AUTOMATIQUEMENT par de
 * nouvelles actions s'ouvre sur l'onglet Actions (l'éleveur va droit au but) ; une
 * ouverture manuelle conserve l'onglet mémorisé.
 */
@HiltViewModel
class CopilotViewModel @Inject constructor(
    private val center: CopilotCenter,
) : ViewModel() {

    val digest: StateFlow<CopilotDigest> =
        center.digest.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CopilotDigest())

    private val _showPopup = MutableStateFlow(false)
    val showPopup: StateFlow<Boolean> = _showPopup

    private val _focusActions = MutableStateFlow(false)
    val focusActions: StateFlow<Boolean> = _focusActions

    private val _error = MutableStateFlow(false)
    val error: StateFlow<Boolean> = _error

    init {
        viewModelScope.launch {
            center.events.collect {
                _focusActions.value = true
                _showPopup.value = true
            }
        }
    }

    /** Ouverture manuelle (bouton de la barre supérieure, tous modules). */
    fun open() {
        _focusActions.value = false
        _showPopup.value = true
        val keys = digest.value.items.filter { it.isNew && !it.suppressed }.map { it.trackingKey }.toSet()
        viewModelScope.launch { center.markPopupShown(keys) }
    }

    fun dismiss() {
        _showPopup.value = false
        viewModelScope.launch { center.dismissPopup() }
    }

    fun clearError() { _error.value = false }

    fun validate(rec: Recommendation) = launchResult { center.validate(rec) }
    fun postpone(rec: Recommendation, until: LocalDate) = launchResult { center.postpone(rec, until) }
    fun markDone(rec: Recommendation) = launchResult { center.markDone(rec) }
    fun ignore(rec: Recommendation, reason: String?) = launchResult { center.ignore(rec, reason) }
    fun reactivate(trackingKey: String) = launchResult { center.reactivate(trackingKey) }
    fun setAutoPopup(enabled: Boolean) { viewModelScope.launch { center.setAutoPopup(enabled) } }
    fun setReminders(enabled: Boolean, hour: Int) { viewModelScope.launch { center.setReminderSettings(enabled, hour) } }

    private fun launchResult(block: suspend () -> AppResult<Unit>) {
        viewModelScope.launch {
            if (block() is AppResult.Failure) _error.value = true
        }
    }
}