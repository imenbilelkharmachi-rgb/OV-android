plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.advice"
}
dependencies {
    implementation(projects.core.advice)
}