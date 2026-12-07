/** Stockage privé : copie des imports, SHA-256, chemins sûrs (anti zip-slip), layout applicatif. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
}

android {
    namespace = "com.ovigest.core.storage"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.security)
    implementation(libs.kotlinx.coroutines.android)
    // FileProvider (androidx.core.content) utilisé directement par CommunicationStorage :
    // dépendance déclarée explicitement (aucun reliance sur une transitivité accidentelle).
    implementation(libs.androidx.core.ktx)
}