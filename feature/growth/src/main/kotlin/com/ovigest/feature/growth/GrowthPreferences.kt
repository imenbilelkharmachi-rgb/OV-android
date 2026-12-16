package com.ovigest.feature.growth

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
 * LOT G5 — instantané des réglages LOCAUX du module Croissance.
 * [girthModel] : nom de l'enum GirthModel (null = défaut moteur FAT_TAILED) ;
 * une valeur inconnue (version future / fichier corrompu) est ignorée défensivement
 * côté ViewModel. [calibrationFactor] null = pas d'étalonnage (facteur 1,0).
 */
@Serializable
data class GrowthSettingsSnapshot(
    val girthModel: String? = null,
    val calibrationFactor: Double? = null,
    val calibrationDateIso: String? = null,
    val calibrationRefKg: Double? = null,
    val calibrationGirthCm: Double? = null,
)

/**
 * LOT G5 — préférences PROPRES au module Croissance (fichier DataStore dédié
 * « growth_prefs »). Précédent exact : LambingPreferences / EconomicsPreferences.
 * Une seule clé JSON = éditions atomiques. Aucune donnée métier : les pesées
 * (y compris estimées) restent dans GrowthRepository via AddWeighingUseCase
 * (sync + changelog + tombstones intacts). L'étalonnage est un confort LOCAL à
 * l'appareil, volontairement hors synchronisation.
 *
 * NOTE IMPORT : preferencesDataStoreFile vit dans androidx.datastore.preferences
 * (PAS .core) — aligné sur LambingPreferences.kt, compilation éprouvée.
 */
@Singleton
class GrowthPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("growth_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val snapshot: Flow<GrowthSettingsSnapshot> = ds.data.map { prefs -> decode(prefs[KEY]) }

    /** Modèle barymétrique choisi (nom d'enum validé côté ViewModel). */
    suspend fun setGirthModel(name: String) {
        ds.edit { prefs -> prefs[KEY] = encode(decode(prefs[KEY]).copy(girthModel = name)) }
    }

    /** Étalonnage : facteur gardé par le moteur + référence traçable (kg, cm, date ISO). */
    suspend fun setCalibration(factor: Double, dateIso: String, refKg: Double, girthCm: Double) {
        ds.edit { prefs ->
            prefs[KEY] = encode(
                decode(prefs[KEY]).copy(
                    calibrationFactor = factor,
                    calibrationDateIso = dateIso,
                    calibrationRefKg = refKg,
                    calibrationGirthCm = girthCm,
                ),
            )
        }
    }

    /** Retour au modèle source non étalonné (jamais de facteur inventé persisté). */
    suspend fun clearCalibration() {
        ds.edit { prefs ->
            prefs[KEY] = encode(
                decode(prefs[KEY]).copy(
                    calibrationFactor = null,
                    calibrationDateIso = null,
                    calibrationRefKg = null,
                    calibrationGirthCm = null,
                ),
            )
        }
    }

    private fun decode(raw: String?): GrowthSettingsSnapshot =
        raw?.let {
            runCatching { json.decodeFromString(GrowthSettingsSnapshot.serializer(), it) }
                .getOrDefault(GrowthSettingsSnapshot())
        } ?: GrowthSettingsSnapshot()

    private fun encode(snapshot: GrowthSettingsSnapshot): String =
        json.encodeToString(GrowthSettingsSnapshot.serializer(), snapshot)

    private companion object {
        val KEY = stringPreferencesKey("settings")
    }
}