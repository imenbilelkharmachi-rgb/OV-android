plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.economics"
}

dependencies {
    implementation(projects.core.zootech)
    // E3 — préférences LOCALES au module (budgets, ventes attendues, carnet de prix).
    // Pattern AdvicePreferences : fichier DataStore dédié, aucune migration Room,
    // aucune donnée métier (les transactions restent dans EconomicsRepository).
    implementation(libs.datastore.preferences)
}