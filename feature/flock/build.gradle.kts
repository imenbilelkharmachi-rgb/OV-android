plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.flock"
}

dependencies {
    implementation(projects.core.storage)
    implementation(projects.core.zootech)
    implementation(libs.coil.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
}