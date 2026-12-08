plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.settings"
}

dependencies {
    implementation(projects.core.advice)

    // Rappels quotidiens : permission POST_NOTIFICATIONS à l'exécution (pattern TaskAssistantScreen).
    // La convention feature ne fournit NI activity-compose NI core-ktx : déclaration explicite
    // (même correctif que feature/taskassistant — « Unresolved reference: rememberLauncherForActivityResult »).
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)

    // Tests JVM du module (pattern des lots E3/H2/R3) : fake repository + Main de test.
    // junit est déjà fourni par le plugin de convention feature.
    testImplementation(libs.kotlinx.coroutines.test)
}