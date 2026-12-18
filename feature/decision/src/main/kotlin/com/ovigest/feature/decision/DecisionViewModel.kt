package com.ovigest.feature.decision

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.copilot.DecisionReportSource
import com.ovigest.core.decision.AnimalClass
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class DecisionUiState(
    val report: com.ovigest.core.decision.DecisionReport? = null,
    val classFilter: AnimalClass? = null,
    val search: String = "",
    val loading: Boolean = true,
)

/**
 * LOT COPILOT TRANSVERSAL — l'assemblage des données de TOUS les modules vit désormais
 * dans DecisionFeed (core:copilot, singleton partagé) : cet écran et la popup copilot
 * consomment la MÊME analyse DecisionEngine (mêmes flux, mêmes fenêtres qu'historiquement,
 * aucun doublon de calcul). Les filtres de classement et la recherche restent LOCAUX à
 * l'écran : DecisionUiState est strictement identique, aucun changement de comportement.
 */
@HiltViewModel
class DecisionViewModel @Inject constructor(
    source: DecisionReportSource,
) : ViewModel() {

    private val classFilter = MutableStateFlow<AnimalClass?>(null)
    private val search = MutableStateFlow("")

    val state: StateFlow<DecisionUiState> = combine(source.report, classFilter, search) { report, filter, query ->
        DecisionUiState(report, filter, query, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecisionUiState())

    fun setClassFilter(value: AnimalClass?) = classFilter.update { if (it == value) null else value }

    fun setSearch(value: String) { search.value = value }
}