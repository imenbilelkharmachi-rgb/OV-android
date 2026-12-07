plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.growth"
}
dependencies {
    implementation(projects.core.zootech)
}