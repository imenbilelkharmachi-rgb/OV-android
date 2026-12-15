plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.dashboard"
}

dependencies {
    // Moteur zootechnique : FlockMetrics, DashboardDomainMetrics, DashboardIntelligence, valueOrNull.
    implementation(projects.core.zootech)
    // Preset de période mémorisé (fichier DataStore LOCAL « dashboard_prefs », pattern EconomicsPreferences).
    // Aucune donnée métier : uniquement l'horizon d'affichage choisi par l'éleveur.
    implementation(libs.datastore.preferences)
    // Tests JVM du module (pattern feature/infrastructure) : fakes + Main de test + rollover minuit.
    // junit est déjà fourni par le plugin de convention feature.
    testImplementation(libs.kotlinx.coroutines.test)
}