plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.production"
}
dependencies {
    implementation(projects.core.zootech)
}