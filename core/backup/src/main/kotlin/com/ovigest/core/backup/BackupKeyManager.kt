package com.ovigest.core.backup

import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import com.ovigest.core.security.AesGcm
import com.ovigest.core.security.KdfAlgorithm
import com.ovigest.core.security.KdfParams
import com.ovigest.core.security.LocalKeystore
import com.ovigest.core.security.PasswordKeyDerivation
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** Matériel de clé produit à la création ; [key] doit être effacée (fill(0)) par l'appelant. */
data class BackupKeySetup(val kdf: BackupKdf?, val wrappedKeyBase64: String?, val key: ByteArray)

/**
 * Deux modes :
 * - PASSWORD : Argon2id (64 Mio, 3 passes) — archive restaurable sur TOUT appareil avec le mot de passe.
 * - DEVICE : clé de données aléatoire enveloppée par le Keystore (non exportable) — sauvegardes
 *   automatiques sans mot de passe, restaurables UNIQUEMENT sur cet appareil.
 *
 * CORRECTIF CRITIQUE B2 : l'en-tête est EN CLAIR et non authentifié avant dérivation.
 * Des paramètres KDF hostiles (ex. memoryKb = Int.MAX_VALUE) déclenchaient une allocation
 * Argon2 démesurée AVANT toute vérification de mot de passe → OOM / plantage sur simple
 * import d'archive. Les paramètres sont désormais bornés (refus backup_invalid) ; les
 * archives légitimes produites par l'app (64 Mio, 3 passes, parallélisme 1, sel 16 octets)
 * restent strictement dans les bornes.
 */
@Singleton
class BackupKeyManager @Inject constructor(
    private val derivation: PasswordKeyDerivation,
    private val keystore: LocalKeystore,
) {
    suspend fun createPasswordKey(password: CharArray): BackupKeySetup {
        if (password.size < BackupFormat.MIN_PASSWORD_LENGTH) {
            throw AppException(appError("backup_password_weak", "error_backup_password_weak"))
        }
        val salt = KdfParams.newSalt()
        val params = KdfParams(
            algorithm = KdfAlgorithm.ARGON2ID, salt = salt,
            iterations = 3, memoryKb = 65_536, parallelism = 1,
        )
        val key = derivation.derive(password, params)
        return BackupKeySetup(
            kdf = BackupKdf(
                algorithm = KdfAlgorithm.ARGON2ID.name,
                saltBase64 = Base64.getEncoder().encodeToString(salt),
                iterations = params.iterations, memoryKb = params.memoryKb, parallelism = params.parallelism,
            ),
            wrappedKeyBase64 = null,
            key = key,
        )
    }

    suspend fun createDeviceKey(): BackupKeySetup {
        val key = ByteArray(AesGcm.KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val wrapped = keystore.encrypt(key, DEVICE_AAD)
        return BackupKeySetup(null, Base64.getEncoder().encodeToString(wrapped), key)
    }

    suspend fun unwrap(header: BackupHeader, password: CharArray?): ByteArray = when (header.keyMode) {
        BackupKeyMode.PASSWORD -> {
            val pwd = password ?: throw AppException(appError("backup_password_required", "error_backup_password_required"))
            val kdf = header.kdf ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
            val algorithm = runCatching { KdfAlgorithm.valueOf(kdf.algorithm) }
                .getOrElse { throw AppException(appError("backup_version", "error_backup_version")) }
            val salt = try {
                Base64.getDecoder().decode(kdf.saltBase64)
            } catch (_: IllegalArgumentException) {
                throw AppException(appError("backup_invalid", "error_backup_invalid"))
            }
            validateKdfParams(algorithm, kdf, salt)
            derivation.derive(
                pwd,
                KdfParams(
                    algorithm = algorithm,
                    salt = salt,
                    iterations = kdf.iterations, memoryKb = kdf.memoryKb, parallelism = kdf.parallelism,
                ),
            )
        }
        BackupKeyMode.DEVICE -> {
            val wrapped = header.wrappedKeyBase64
                ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
            val wrappedBytes = try {
                Base64.getDecoder().decode(wrapped)
            } catch (_: IllegalArgumentException) {
                throw AppException(appError("backup_invalid", "error_backup_invalid"))
            }
            try {
                keystore.decrypt(wrappedBytes, DEVICE_AAD)
            } catch (_: GeneralSecurityException) {
                // Keystore différent (autre appareil / réinitialisation) : déchiffrement impossible.
                throw AppException(appError("backup_device_key", "error_backup_device_key"))
            }
        }
    }

    /**
     * Bornes de sécurité des paramètres KDF issus d'un en-tête NON authentifié.
     * Argon2id : mémoire ≤ 128 Mio (défaut app 64 Mio), passes ≤ 10, parallélisme ≤ 4.
     * PBKDF2 : itérations bornées (anti-blocage CPU). Sel : 8 à 64 octets.
     */
    private fun validateKdfParams(algorithm: KdfAlgorithm, kdf: BackupKdf, salt: ByteArray) {
        val invalid = salt.size !in 8..64 || when (algorithm) {
            KdfAlgorithm.ARGON2ID ->
                kdf.iterations !in 1..10 ||
                    kdf.memoryKb !in 8_192..131_072 ||
                    kdf.parallelism !in 1..4
            KdfAlgorithm.PBKDF2_SHA256 ->
                kdf.iterations !in 1_000..2_000_000
        }
        if (invalid) {
            throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
    }

    private companion object {
        val DEVICE_AAD = "ovigest-backup-device-key".toByteArray(Charsets.UTF_8)
    }
}