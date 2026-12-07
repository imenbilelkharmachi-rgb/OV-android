/** Utilitaires de test partagés : règles coroutines, fakes, helpers Flow. */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
}

dependencies {
    api(libs.junit)
    api(libs.kotlinx.coroutines.test)
    api(libs.turbine)
}