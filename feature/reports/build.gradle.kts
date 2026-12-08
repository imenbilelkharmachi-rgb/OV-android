/** Rapports : exports rapides CSV + rapports professionnels CSV/JSON/PDF, partage FileProvider contrôlé. */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.reports"
}

dependencies {
    implementation(projects.core.storage)      // PrivateStorage.reportsDir (stockage privé, anti zip-slip)
    implementation(projects.core.zootech)      // FlockMetrics / DashboardDomainMetrics / GrowthMetrics / DateRange
    implementation(libs.androidx.core.ktx)     // FileProvider (partage temporaire contrôlé)

    // Tests JVM du noyau pur (CSV, sélection de période) — pattern SettingsLogic / EconomicsPlanning.
    testImplementation(libs.kotlinx.coroutines.test)

    // Test instrumenté du rendu PDF réel (framework PdfDocument) — même correctif que feature/communication :
    // la convention feature ne fournit PAS androidx.test.ext:junit (AndroidJUnit4) → déclaration explicite.
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
}