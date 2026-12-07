plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.settings"
}

dependencies {
    implementation(projects.core.advice)

    // Tests JVM du module (pattern des lots E3/H2/R3) : fake repository + Main de test.
    // junit est déjà fourni par le plugin de convention feature.
    testImplementation(libs.kotlinx.coroutines.test)
}