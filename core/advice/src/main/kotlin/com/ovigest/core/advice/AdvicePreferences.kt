package com.ovigest.core.advice

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Préférences PROPRES au module conseils (fichier DataStore dédié « advice_prefs »).
 * Jamais effacées par la désactivation du module : favoris, lus, masqués du jour.
 *
 * LOT ADVICE+ — langue de CONTENU (fr/en/ar), indépendante de la langue de l'application.
 * null = suivre la langue système (comportement historique). Le choix est persistant :
 * il survit à la navigation, à la fermeture du popup et au redémarrage du process.
 * Ce réglage ne touche JAMAIS LocaleManager ni la langue générale de l'app.
 */
@Singleton
class AdvicePreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("advice_prefs") },
    )

    val favorites: Flow<Set<String>> = ds.data.map { it[FAV] ?: emptySet() }
    val seen: Flow<Set<String>> = ds.data.map { it[SEEN] ?: emptySet() }

    /** Langue de contenu choisie (« fr », « en », « ar ») ; null = langue système. */
    val language: Flow<String?> = ds.data.map { it[LANGUAGE] }

    suspend fun languageNow(): String? = ds.data.first()[LANGUAGE]

    suspend fun setLanguage(tag: String?) {
        ds.edit { p ->
            if (tag == null) p.remove(LANGUAGE) else p[LANGUAGE] = tag
        }
    }

    suspend fun seenNow(): Set<String> = ds.data.first()[SEEN] ?: emptySet()

    suspend fun dismissedFor(day: Long): Set<String> = ds.data.first().let { p ->
        if (p[DISMISS_DAY] == day) p[DISMISSED] ?: emptySet() else emptySet()
    }

    suspend fun toggleFavorite(id: String) {
        ds.edit { p ->
            val current = p[FAV] ?: emptySet()
            p[FAV] = if (id in current) current - id else current + id
        }
    }

    suspend fun markSeen(id: String) {
        ds.edit { p -> p[SEEN] = (p[SEEN] ?: emptySet()) + id }
    }

    suspend fun dismiss(id: String, day: Long) {
        ds.edit { p ->
            val current = if (p[DISMISS_DAY] == day) p[DISMISSED] ?: emptySet() else emptySet()
            p[DISMISSED] = current + id
            p[DISMISS_DAY] = day
        }
    }

    private companion object {
        val FAV = stringSetPreferencesKey("favorites")
        val SEEN = stringSetPreferencesKey("seen")
        val DISMISSED = stringSetPreferencesKey("dismissed")
        val DISMISS_DAY = longPreferencesKey("dismissed_day")
        val LANGUAGE = stringPreferencesKey("content_language")
    }
}