/** Design system Material3 : thème, typographie, composants réutilisables, strings partagées. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.compose)
}
android {
    namespace = "com.ovigest.core.designsystem"
}
dependencies {
    implementation(projects.core.common)   // Formatters : dates et nombres localisés
    implementation(projects.core.domain)   // Enums métier → libellés traduits (EnumLabels)
    // LOT INTEROP — QR mutualisé (fiche animal + appairage partage d'écran).
    implementation(libs.zxing.core)
}