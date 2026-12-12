plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.infrastructure"
}

dependencies {
    // Tests JVM du module (pattern feature/settings) : fake repositories + Main de test.
    // junit est déjà fourni par le plugin de convention feature.
    testImplementation(libs.kotlinx.coroutines.test)
}