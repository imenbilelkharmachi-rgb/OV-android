/** Sécurité : Android Keystore, AES-GCM, Argon2id/PBKDF2, SHA-256, journal d'audit. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
}

android {
    namespace = "com.ovigest.core.security"
}

dependencies {
    implementation(projects.core.common)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.bouncycastle.prov)
}