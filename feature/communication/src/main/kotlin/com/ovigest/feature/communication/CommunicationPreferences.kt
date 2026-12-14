package com.ovigest.feature.communication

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
 * LOT C5 — liaisons Contact → Partner économique (id contact → id partenaire).
 * Une seule clé JSON = éditions atomiques. Les ids référencent des entités EXISTANTES
 * (comm_contacts / partners) : aucune donnée métier dupliquée, aucune écriture dans
 * les tables d'autrui. Résolution défensive côté ViewModel (lien orphelin ignoré).
 */
@Serializable
data class CommunicationLinksSnapshot(
    val partnerLinks: Map<String, String> = emptyMap(),
)

/**
 * Préférences PROPRES au module Communication (fichier DataStore dédié « communication_prefs »).
 * Précédent exact : EconomicsPreferences / AdvicePreferences. Les contacts du module sont
 * locaux à l'appareil (v1 documentée) : une liaison locale est cohérente avec ce contrat,
 * AUCUNE migration Room, AUCUN impact sur le schéma (version 9) ni sur la synchronisation.
 */
@Singleton
class CommunicationPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("communication_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val snapshot: Flow<CommunicationLinksSnapshot> = ds.data.map { prefs ->
        prefs[KEY]?.let { raw ->
            runCatching { json.decodeFromString(CommunicationLinksSnapshot.serializer(), raw) }
                .getOrDefault(CommunicationLinksSnapshot())
        } ?: CommunicationLinksSnapshot()
    }

    /** partnerId null = déliaison. Liste bornée (anti-gonflement du fichier). */
    suspend fun setPartnerLink(contactId: String, partnerId: String?) = edit { s ->
        val links = s.partnerLinks.toMutableMap()
        if (partnerId == null) links.remove(contactId) else links[contactId] = partnerId
        s.copy(partnerLinks = links.entries.take(MAX_LINKS).associate { it.key to it.value })
    }

    private suspend fun edit(transform: (CommunicationLinksSnapshot) -> CommunicationLinksSnapshot) {
        ds.edit { prefs ->
            val current = prefs[KEY]
                ?.let { runCatching { json.decodeFromString(CommunicationLinksSnapshot.serializer(), it) }.getOrNull() }
                ?: CommunicationLinksSnapshot()
            prefs[KEY] = json.encodeToString(CommunicationLinksSnapshot.serializer(), transform(current))
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("links")
        const val MAX_LINKS = 2000
    }
}