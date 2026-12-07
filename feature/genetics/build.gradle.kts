plugins {
    alias(libs.plugins.ovigest.android.feature)
}
android {
    namespace = "com.ovigest.feature.genetics"
}
dependencies {
    implementation(projects.core.zootech)
}