/** Préférences DataStore : langue, devise, exploitation, options, sauvegarde auto. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "com.ovigest.core.datastore"
}
dependencies {
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
}