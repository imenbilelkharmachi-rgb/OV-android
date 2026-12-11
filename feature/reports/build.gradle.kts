/**
 * Centre de rapports : création guidée par destinataire, PDF professionnels natifs
 * (couverture, sommaire, indicateurs, graphiques, photos, signatures, RTL arabe),
 * bibliothèque organisée (index JSON, archivage, duplication, journal des partages),
 * aperçu PDF intégré (PdfRenderer), exports CSV/JSON historiques préservés.
 * Zéro dépendance PDF externe : framework android.graphics.pdf uniquement, 100 % hors ligne.
 */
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
    implementation(libs.androidx.exifinterface)          // orientation EXIF des photos embarquées
    implementation(libs.compose.material.icons.extended) // icônes du centre (bibliothèque, aperçu, partage)

    // Tests JVM du noyau pur (CSV, périodes, audiences, insights, mise en page) —
    // pattern SettingsLogic / EconomicsPlanning.
    testImplementation(libs.kotlinx.coroutines.test)

    // Test instrumenté du rendu PDF réel (framework PdfDocument) — même correctif que
    // feature/communication : la convention feature ne fournit PAS androidx.test.ext:junit
    // (AndroidJUnit4) → déclaration explicite.
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
}