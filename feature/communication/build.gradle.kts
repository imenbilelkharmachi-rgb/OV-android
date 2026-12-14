/** Communication & partage : interlocuteurs, journal, dossiers PDF illustrés, partage natif. */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.communication"
}

dependencies {
    implementation(projects.core.storage)          // CommunicationStorage (copies privées + FileProvider)
    implementation(projects.core.zootech)          // LOT C5 : PartnerFlows (moteur pur partagé avec Économie)
    implementation(libs.coil.compose)              // vignettes photo (pattern module Cheptel)
    implementation(libs.androidx.activity.compose) // Photo Picker, TakePicture, OpenDocument, enregistreur, SAF vCard
    implementation(libs.androidx.core.ktx)         // FileProvider
    // LOT C5 — liaisons Contact ↔ Partenaire LOCALES au module (pattern EconomicsPreferences :
    // fichier DataStore dédié, aucune migration Room, aucune donnée métier dupliquée).
    implementation(libs.datastore.preferences)

    testImplementation(libs.kotlinx.coroutines.test)

    // Test instrumenté du rendu PDF (framework PdfDocument, pattern PdfReportRendererTest).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
}