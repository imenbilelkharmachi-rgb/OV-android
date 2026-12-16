plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.growth"
}
dependencies {
    implementation(projects.core.zootech)
    // LOT G5 — préférences LOCALES au module (modèle barymétrique + étalonnage).
    // Pattern LambingPreferences / EconomicsPreferences : fichier DataStore dédié,
    // aucune migration Room, aucune donnée métier (les pesées restent dans
    // GrowthRepository via AddWeighingUseCase, sync + changelog intacts).
    implementation(libs.datastore.preferences)
}