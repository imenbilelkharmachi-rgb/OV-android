/** LOT DECISION — Tableau de bord décisionnel (Compose + Hilt, routes type-safe).
 *  LOT COPILOT TRANSVERSAL — popup interactive + séquence + suivi + rappels (additif). */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.decision"
}
dependencies {
    implementation(projects.core.decision)
    implementation(projects.core.advice) // AdviceSources : catalogue de citations existant réutilisé

    // ---- LOT COPILOT TRANSVERSAL (ajouts strictement additifs) ----
    implementation(projects.core.copilot) // orchestrateur + digest + décisions
    implementation(libs.compose.material.icons.extended) // icônes assistant/séquence (déjà embarquées via feature:reports)
    implementation(libs.androidx.core.ktx) // NotificationCompat
    implementation(libs.androidx.activity.compose) // permission POST_NOTIFICATIONS (pattern taskassistant)
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler) // factories @HiltWorker (pattern feature:taskassistant)
    testImplementation(libs.kotlinx.coroutines.test)
}