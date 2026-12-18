/**
 * LOT COPILOT TRANSVERSAL — orchestration intelligente transversale (100 % hors ligne).
 *
 * Même convention que core:advice : bibliothèque Android + Hilt, AUCUNE UI.
 *  - DecisionFeed : assemblage RÉACTIF des données de TOUS les modules (mêmes flux que
 *    le module Décision) → une SEULE analyse DecisionEngine partagée (anti-doublon) ;
 *  - CopilotCenter : diff post-CRUD, déclenchement de popup, cycle de vie des
 *    recommandations (valider / planifier / reporter / réaliser / ignorer), historique,
 *    intégration sans doublon dans l'Assistant tâches, digest de rappels ;
 *  - CopilotPreferences : persistance DataStore dédiée (JSON), AUCUN impact Room/sync.
 *
 * core:decision est en `api` : DecisionReport/Recommendation/ActionSequence apparaissent
 * dans les signatures publiques (consommés par feature:decision et l'app).
 */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "com.ovigest.core.copilot"
}
dependencies {
    api(projects.core.decision)
    implementation(projects.core.common)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}