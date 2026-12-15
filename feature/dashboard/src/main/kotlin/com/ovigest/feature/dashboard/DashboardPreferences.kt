package com.ovigest.feature.dashboard

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT DASHBOARD — persistance de l'horizon d'affichage préféré (preset de période).
 *
 * Contrat étroit et testable : le ViewModel dépend de [DashboardPeriodStore] (interface),
 * ce qui permet un fake JVM sans Contexte Android. L'implémentation réelle est un fichier
 * DataStore LOCAL au module (« dashboard_prefs », précédent exact : EconomicsPreferences /
 * AdvicePreferences). Aucune donnée métier, aucune migration Room, aucun core touché.
 *
 * Seul le NOM du preset est stocké (MONTH / DAYS30 / YEAR). CUSTOM n'est jamais persisté :
 * ses dates deviendraient fausses au redémarrage ; on conserve donc le dernier preset borné.
 * La valeur est relue défensivement côté ViewModel (un nom inconnu d'une version future
 * est ignoré, jamais crash — pattern budgets E3).
 */
interface DashboardPeriodStore {
    /** Nom du preset mémorisé, ou null si aucun choix n'a encore été fait. */
    val preset: Flow<String?>
    suspend fun setPreset(name: String)
}

@Singleton
class DashboardPreferences @Inject constructor(
    @ApplicationContext context: Context,
) : DashboardPeriodStore {

    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("dashboard_prefs") },
    )

    override val preset: Flow<String?> = ds.data.map { it[KEY] }

    override suspend fun setPreset(name: String) {
        ds.edit { it[KEY] = name }
    }

    private companion object {
        val KEY = stringPreferencesKey("period_preset")
    }
}

/** Liaison Hilt (membre d'un @Module, jamais top-level — pattern RepositoryModule). */
@Module
@InstallIn(SingletonComponent::class)
abstract class DashboardPreferencesModule {
    @Binds
    @Singleton
    abstract fun bindPeriodStore(impl: DashboardPreferences): DashboardPeriodStore
}