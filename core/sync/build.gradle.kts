/** LOT 1 — Synchronisation P2P décentralisée : protocole, transport abstrait, Nearby, conflits, fichiers. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ovigest.core.sync"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(projects.core.database)
    implementation(projects.core.security)
    implementation(projects.core.storage)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.services.nearby)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(projects.core.testing)
}