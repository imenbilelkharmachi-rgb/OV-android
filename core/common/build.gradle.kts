/** Socle JVM pur : AppResult, erreurs, horloge, UUID, sérialiseurs temporels, qualifiers. */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
}


dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.javax.inject)
    api(libs.kotlinx.serialization.json)

    // CORRECTIF B1 (AUDIT 2026-12) — NumberInputTest importe org.junit.* mais aucune
    // dépendance de test n'était déclarée : :core:common:compileTestKotlin échouait
    // (« Unresolved reference: junit »), donc `./gradlew test` était cassé dès ce module.
    testImplementation(libs.junit)
}