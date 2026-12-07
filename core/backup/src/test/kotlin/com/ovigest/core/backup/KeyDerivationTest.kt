package com.ovigest.core.backup

import com.ovigest.core.security.KdfAlgorithm
import com.ovigest.core.security.KdfParams
import com.ovigest.core.security.PasswordKeyDerivation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

/** Vérifie le correctif : PBKDF2 honore params.iterations (portabilité des archives). */
class KeyDerivationTest {
    @Test
    fun pbkdf2_honorsIterations() = runTest {
        val derivation = PasswordKeyDerivation(Dispatchers.Default)
        val salt = KdfParams.newSalt()
        val password = "correct-horse".toCharArray()
        val a = derivation.derive(password.copyOf(), KdfParams(KdfAlgorithm.PBKDF2_SHA256, salt, iterations = 1_000))
        val b = derivation.derive(password.copyOf(), KdfParams(KdfAlgorithm.PBKDF2_SHA256, salt, iterations = 2_000))
        assertFalse("Des itérations différentes doivent produire clés différentes.", a.contentEquals(b))
    }
}