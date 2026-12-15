plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.lambing"
}
dependencies {
    // Moteurs zootechniques purs et testés : ReproductionMetrics, MortalityMetrics,
    // GrowthMetrics, DateRange, valueOrNull. Aucune dépendance inter-features.
    implementation(projects.core.zootech)
    // LOT L5 — préférences LOCALES au module (âge cible de sevrage).
    // Pattern EconomicsPreferences / AdvicePreferences : fichier DataStore dédié,
    // aucune migration Room, aucune donnée métier (les agneaux restent dans
    // ReproductionRepository, les pesées de sevrage restent idempotentes).
    implementation(libs.datastore.preferences)
}