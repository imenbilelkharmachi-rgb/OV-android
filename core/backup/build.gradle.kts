/** LOT 1 — Sauvegarde/restauration : archive chiffrée AES-256-GCM, manifest, checksums, WorkManager. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ovigest.core.backup"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.security)
    implementation(projects.core.storage)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)


    implementation(libs.androidx.core.ktx)

    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(projects.core.testing)

    androidTestImplementation(libs.datastore.preferences)
}