package com.ovigest.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.ovigest.core.common.concurrent.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class LocalKeystore @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun encrypt(plaintext: ByteArray, aad: ByteArray? = null): ByteArray = withContext(io) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        aad?.let { cipher.updateAAD(it) }
        cipher.iv + cipher.doFinal(plaintext)
    }

    suspend fun decrypt(ivAndCiphertext: ByteArray, aad: ByteArray? = null): ByteArray = withContext(io) {
        require(ivAndCiphertext.size > AesGcm.IV_BYTES) { "Charge chiffrée trop courte" }
        val iv = ivAndCiphertext.copyOfRange(0, AesGcm.IV_BYTES)
        val ciphertext = ivAndCiphertext.copyOfRange(AesGcm.IV_BYTES, ivAndCiphertext.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(AesGcm.TAG_BITS, iv))
        aad?.let { cipher.updateAAD(it) }
        cipher.doFinal(ciphertext)
    }


    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "ovigest_local_master"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}