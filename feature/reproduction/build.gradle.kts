plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.reproduction"
}
dependencies {
    // LOT R1 — moteurs zootechniques purs et testés : ReproductionMetrics,
    // GeneticsMetrics, DateRange, valueOrNull. Même pattern que lambing/production.
    implementation(projects.core.zootech)
}