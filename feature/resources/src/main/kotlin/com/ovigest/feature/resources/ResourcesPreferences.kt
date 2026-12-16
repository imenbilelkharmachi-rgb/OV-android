package com.ovigest.feature.resources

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
 * LOT RESSOURCES+ — instantané des réglages LOCAUX de la bibliothèque.
 * [sort] : nom de l'enum ResourceSort (null = RECENT, comportement historique) ;
 * une valeur inconnue (version future / fichier corrompu) est ignorée défensivement
 * via ResourceSort.fromName. [favoriteIds] : ids (UUID) de ressources ET de fichiers
 * épinglés — les UUID ne collisionnent pas entre tables. [overviewExpanded] : confort
 * d'affichage de la carte d'aperçu.
 */
@Serializable
data class ResourcesSettingsSnapshot(
    val sort: String? = null,
    val favoriteIds: Set<String> = emptySet(),
    val overviewExpanded: Boolean = true,
)

/**
 * LOT RESSOURCES+ — préférences PROPRES au module Ressources (fichier DataStore dédié
 * « resources_prefs »). Précédent exact : GrowthPreferences / LambingPreferences /
 * EconomicsPreferences. Une seule clé JSON = éditions atomiques.
 *
 * Aucune donnée métier : ressources et fichiers restent dans ResourceRepository /
 * AttachmentRepository (sync + changelog + tombstones intacts). Les favoris et le tri
 * sont un confort LOCAL à l'appareil, volontairement hors synchronisation et hors
 * sauvegarde métier (même politique que l'étalonnage barymétrique de Growth).
 *
 * NOTE IMPORT : preferencesDataStoreFile vit dans androidx.datastore.preferences
 * (PAS .core) — aligné sur GrowthPreferences.kt, compilation éprouvée.
 */
@Singleton
class ResourcesPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("resources_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val snapshot: Flow<ResourcesSettingsSnapshot> = ds.data.map { prefs -> decode(prefs[KEY]) }

    /** Tri choisi (nom d'enum validé : jamais de valeur inventée persistée). */
    suspend fun setSort(name: String) {
        val validated = ResourceSort.fromName(name).name
        ds.edit { prefs -> prefs[KEY] = encode(decode(prefs[KEY]).copy(sort = validated)) }
    }

    /** Bascule d'un favori (ressource ou fichier — même espace d'ids UUID). */
    suspend fun toggleFavorite(id: String) {
        ds.edit { prefs ->
            val current = decode(prefs[KEY])
            val favorites = if (id in current.favoriteIds) current.favoriteIds - id else current.favoriteIds + id
            prefs[KEY] = encode(current.copy(favoriteIds = favorites))
        }
    }

    /** Carte d'aperçu dépliée/repliée (confort d'affichage persistant). */
    suspend fun setOverviewExpanded(expanded: Boolean) {
        ds.edit { prefs -> prefs[KEY] = encode(decode(prefs[KEY]).copy(overviewExpanded = expanded)) }
    }

    private fun decode(raw: String?): ResourcesSettingsSnapshot =
        raw?.let {
            runCatching { json.decodeFromString(ResourcesSettingsSnapshot.serializer(), it) }
                .getOrDefault(ResourcesSettingsSnapshot())
        } ?: ResourcesSettingsSnapshot()

    private fun encode(snapshot: ResourcesSettingsSnapshot): String =
        json.encodeToString(ResourcesSettingsSnapshot.serializer(), snapshot)

    private companion object {
        val KEY = stringPreferencesKey("settings")
    }
}