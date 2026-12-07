package com.ovigest.core.database.identity

import android.content.Context
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Identité d'appareil persistée dans un fichier privé dédié.
 * Ce n'est PAS une préférence utilisateur : un UUID immuable ne justifie pas DataStore.
 * La sauvegarde (LOT 9) n'inclut PAS ce fichier : restaurer sur un nouvel appareil
 * conserve l'identité propre du nouvel appareil (exigence sync).
 *
 * CORRECTIF CRITIQUE D1 : l'initialisation est verrouillée (double vérification).
 * Sans verrou, deux appels concurrents au premier lancement créaient DEUX UUID
 * différents (chacun mettant son propre cache) : des lignes de changelog étaient
 * estampillées avec une identité non persistée → jamais servies en sync après
 * redémarrage (perte silencieuse de données). L'écriture utilise commit() :
 * l'identité est durable AVANT que le moindre stamp de sync ne l'utilise.
 */
@Singleton
class DeviceIdProviderImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceIdProvider {
    @Volatile private var cached: String? = null
    private val lock = Any()

    override suspend fun deviceId(): String {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                cached?.let { return@synchronized it }
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val existing = prefs.getString(KEY_DEVICE_ID, null)
                val id = existing ?: newUuid().also {
                    check(prefs.edit().putString(KEY_DEVICE_ID, it).commit()) {
                        "device_identity_write_failed"
                    }
                }
                cached = id
                id
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "ovigest_device_identity"
        const val KEY_DEVICE_ID = "device_id"
    }
}