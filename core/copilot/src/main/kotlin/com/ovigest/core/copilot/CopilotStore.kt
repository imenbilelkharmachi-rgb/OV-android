package com.ovigest.core.copilot

import kotlinx.coroutines.flow.Flow

/**
 * Port de persistance du copilot (implémentation DataStore : CopilotPreferences).
 * [update] est ATOMIQUE : la transformation reçoit l'état courant et retourne le
 * nouvel état — aucune perte de décision en cas d'écritures concurrentes.
 */
interface CopilotStore {
    val state: Flow<CopilotPersistedState>
    suspend fun update(transform: (CopilotPersistedState) -> CopilotPersistedState)
}