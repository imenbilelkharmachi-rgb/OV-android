/** Module Conseils scientifiques : moteur de connaissances vérifiées, catalogues 700/module 100 % Markdown, préférences dédiées. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
}
android {
    namespace = "com.ovigest.core.advice"
}
dependencies {
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}