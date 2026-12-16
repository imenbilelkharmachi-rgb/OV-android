/** LOT DECISION — Tableau de bord décisionnel (Compose + Hilt, routes type-safe). */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.decision"
}
dependencies {
    implementation(projects.core.decision)
    implementation(projects.core.advice) // AdviceSources : catalogue de citations existant réutilisé
}