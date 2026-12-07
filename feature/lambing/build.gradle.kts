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
}