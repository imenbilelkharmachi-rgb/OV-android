plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.sync"
}
dependencies {
    implementation(projects.core.sync)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
}