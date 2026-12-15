package com.ovigest.feature.lambing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT L5 — instantané des réglages du module. [weaningTargetAgeDays] null = âge cible
 * par défaut du moteur (90 j, pastoral — conseil lambing.weaning_age). Une valeur hors
 * bornes (version future / fichier corrompu) est ignorée défensivement côté ViewModel.
 */
@Serializable
data class LambingSettingsSnapshot(
    val weaningTargetAgeDays: Int? = null,
)

/**
 * LOT L5 — préférences PROPRES au module Agnelages (fichier DataStore dédié
 * « lambing_prefs »). Précédent exact : EconomicsPreferences / AdvicePreferences.
 * Une seule clé JSON = éditions atomiques. Aucune donnée métier : les agnelages et
 * agneaux restent dans ReproductionRepository (sync + changelog intacts).
 *
 * NOTE IMPORT : preferencesDataStoreFile vit dans androidx.datastore.preferences
 * (PAS .core) — aligné sur EconomicsPreferences.kt, compilation éprouvée.
 */
@Singleton
class LambingPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("lambing_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val snapshot: Flow<LambingSettingsSnapshot> = ds.data.map { prefs ->
        prefs[KEY]?.let { raw ->
            runCatching { json.decodeFromString(LambingSettingsSnapshot.serializer(), raw) }
                .getOrDefault(LambingSettingsSnapshot())
        } ?: LambingSettingsSnapshot()
    }

    /** days null = retour à l'âge cible par défaut (jamais de valeur inventée persistée). */
    suspend fun setWeaningTargetAge(days: Int?) {
        ds.edit { prefs ->
            val current = prefs[KEY]
                ?.let { runCatching { json.decodeFromString(LambingSettingsSnapshot.serializer(), it) }.getOrNull() }
                ?: LambingSettingsSnapshot()
            prefs[KEY] = json.encodeToString(
                LambingSettingsSnapshot.serializer(),
                current.copy(weaningTargetAgeDays = days),
            )
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("settings")
    }
}