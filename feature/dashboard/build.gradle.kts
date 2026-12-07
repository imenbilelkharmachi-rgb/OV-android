plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.dashboard"
}

dependencies {
    // Moteur zootechnique : FlockMetrics, DashboardDomainMetrics, DashboardIntelligence, valueOrNull.
    implementation(projects.core.zootech)
}