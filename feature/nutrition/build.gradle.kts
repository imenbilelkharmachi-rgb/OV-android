plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.nutrition"
}

dependencies {
    implementation(projects.core.zootech)
}