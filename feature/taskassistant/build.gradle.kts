/**
 * LOT ASSISTANT — module de planification des tâches d'élevage.
 *
 * UI Compose + ViewModel Hilt, catalogue et suggestions purs (testés JVM),
 * rappels WorkManager (@HiltWorker) et préférences dédiées (core:datastore).
 * Aucune dépendance inter-features.
 */
plugins {
    alias(libs.plugins.ovigest.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ovigest.feature.taskassistant"
}

dependencies {
    implementation(projects.core.datastore) // B3 : source unique des rappels
    implementation(libs.androidx.core.ktx) // B4 : NotificationCompat + ContextCompat

    // CORRECTIF COMPILATION — TaskAssistantScreen utilise rememberLauncherForActivityResult
    // (androidx.activity.compose) et ActivityResultContracts (androidx.activity.result) pour
    // la permission POST_NOTIFICATIONS. La convention feature ne fournit PAS activity-compose
    // (backup/sync/flock la déclarent explicitement) : sans cette ligne,
    // « Unresolved reference: rememberLauncherForActivityResult ».
    implementation(libs.androidx.activity.compose)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Alias catalogue réel : `work-runtime-ktx` → libs.work.runtime.ktx
    // (PAS libs.androidx.work.runtime.ktx : cet alias n'existe pas dans libs.versions.toml).
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    // D2 : factories @HiltWorker — processeur aligné sur le catalogue,
    // même source de version que libs.androidx.hilt.work (pattern core:backup).
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}