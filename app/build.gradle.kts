plugins {
    alias(libs.plugins.ovigest.android.application)
    alias(libs.plugins.ovigest.android.compose)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "com.ovigest.app"
    defaultConfig {
        applicationId = "com.ovigest.pro"
        // targetSdk 35 : exigence de distribution Play (≥ 35 depuis 2025), aligné sur compileSdk 35.
        // Edge-to-edge (obligatoire en target 35) déjà actif via enableEdgeToEdge() ; insets gérés
        // par le Scaffold, OnboardingScreen (safeDrawingPadding) et le NavHost (imePadding).
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
}
dependencies {
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)
    implementation(projects.core.datastore)
    implementation(projects.core.database)
    implementation(projects.core.advice)
    implementation(projects.core.storage)
    implementation(projects.feature.dashboard)
    implementation(projects.feature.flock)
    implementation(projects.feature.genetics)
    implementation(projects.feature.reproduction)
    implementation(projects.feature.lambing)
    implementation(projects.feature.growth)
    implementation(projects.feature.health)
    implementation(projects.feature.nutrition)
    implementation(projects.feature.production)
    implementation(projects.feature.infrastructure)
    implementation(projects.feature.economics)
    implementation(projects.feature.reports)
    implementation(projects.feature.settings)
    implementation(projects.feature.sync)
    implementation(projects.feature.advice)
    implementation(projects.feature.screenstreaming)
    implementation(projects.feature.resources)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    implementation(projects.core.backup)
    implementation(projects.feature.backup)
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(projects.feature.communication)
    implementation(projects.feature.taskassistant)
    // LOT DECISION — module intelligent d'aide à la décision (ajout strictement additif).
    implementation(projects.feature.decision)
    // LOT COPILOT TRANSVERSAL — orchestrateur post-CRUD (collecteur de rappels dans l'Application).
    implementation(projects.core.copilot)
}