/** Socle JVM pur : AppResult, erreurs, horloge, UUID, sérialiseurs temporels, qualifiers. */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.javax.inject)
    api(libs.kotlinx.serialization.json)
}