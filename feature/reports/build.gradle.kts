/** Rapports : exports CSV (cheptel, transactions, alertes) + partage FileProvider contrôlé. */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.reports"
}

dependencies {
    implementation(projects.core.storage)      // PrivateStorage.reportsDir (stockage privé, anti zip-slip)
    implementation(libs.androidx.core.ktx)     // FileProvider (partage temporaire contrôlé)

    // Tests JVM du noyau CSV pur (pattern SettingsLogic / EconomicsPlanning).
    testImplementation(libs.kotlinx.coroutines.test)
}