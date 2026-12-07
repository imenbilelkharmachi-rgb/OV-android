package com.ovigest.core.security

import com.ovigest.core.common.concurrent.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

enum class KdfAlgorithm { ARGON2ID, PBKDF2_SHA256 }

/**
 * Paramètres de dérivation — sérialisés dans l'en-tête de sauvegarde (LOT 9) pour
 * permettre la restauration sur un NOUVEL appareil avec le seul mot de passe.
 * Argon2id par défaut (64 MiB, 3 passes, parallélisme 1 : adapté mobile).
 */
data class KdfParams(
    val algorithm: KdfAlgorithm = KdfAlgorithm.ARGON2ID,
    val salt: ByteArray,
    val iterations: Int = 3,
    val memoryKb: Int = 65_536,
    val parallelism: Int = 1,
    val keyBytes: Int = AesGcm.KEY_BYTES,
) {
    companion object {
        const val SALT_BYTES = 16
        fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
    }
}

/**
 * Dérivation de clé depuis mot de passe utilisateur.
 * La clé dérivée est renvoyée en mémoire : l'appelant doit l'effacer après usage (fill(0)).
 * Aucun mot de passe n'est stocké, journalisé ou transmis.
 */
@Singleton
class PasswordKeyDerivation @Inject constructor(
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {
    suspend fun derive(password: CharArray, params: KdfParams): ByteArray = withContext(dispatcher) {
        when (params.algorithm) {
            KdfAlgorithm.ARGON2ID -> argon2id(password, params)
            KdfAlgorithm.PBKDF2_SHA256 -> pbkdf2(password, params)
        }
    }

    private fun argon2id(password: CharArray, params: KdfParams): ByteArray {
        val spec = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(params.salt)
            .withIterations(params.iterations)
            .withMemoryAsKB(params.memoryKb)
            .withParallelism(params.parallelism)
            .build()
        val generator = Argon2BytesGenerator()
        generator.init(spec)
        val output = ByteArray(params.keyBytes)
        generator.generateBytes(password, output)
        return output
    }

    private fun pbkdf2(password: CharArray, params: KdfParams): ByteArray {
        // Les itérations viennent des paramètres SÉRIALISÉS dans le header de l'archive :
        // indispensable pour restaurer sur un autre appareil avec le seul mot de passe.
        val spec = PBEKeySpec(password, params.salt, params.iterations, params.keyBytes * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}