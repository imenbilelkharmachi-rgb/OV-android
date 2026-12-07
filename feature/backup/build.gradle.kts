plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.backup"
}
dependencies {
    implementation(projects.core.backup)
    implementation(libs.androidx.activity.compose)
}