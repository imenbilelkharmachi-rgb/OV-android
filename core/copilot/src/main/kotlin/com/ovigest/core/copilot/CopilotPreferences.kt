package com.ovigest.core.copilot

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT COPILOT TRANSVERSAL — persistance DataStore dédiée « copilot_prefs » (pattern
 * AdvicePreferences). Un seul document JSON atomique : décisions, historique, clés vues,
 * réglages. AUCUNE table Room, AUCUN contrat de synchronisation touché ; la corruption
 * éventuelle du fichier retombe sur l'état par défaut (jamais de crash).
 */
@Singleton
class CopilotPreferences @Inject constructor(
    @ApplicationContext context: Context,
) : CopilotStore {

    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("copilot_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override val state: Flow<CopilotPersistedState> = ds.data.map { decode(it[KEY]) }

    override suspend fun update(transform: (CopilotPersistedState) -> CopilotPersistedState) {
        ds.edit { p -> p[KEY] = json.encodeToString(transform(decode(p[KEY]))) }
    }

    val reminderSettings: Flow<CopilotReminderSettings> = state
        .map { CopilotReminderSettings(it.reminderEnabled, it.reminderHour.coerceIn(0, 23)) }
        .distinctUntilChanged()

    private fun decode(raw: String?): CopilotPersistedState =
        raw?.let { runCatching { json.decodeFromString<CopilotPersistedState>(it) }.getOrNull() }
            ?: CopilotPersistedState()

    private companion object {
        val KEY = stringPreferencesKey("copilot_state_json")
    }
}