/** Ressources externes : bibliothèque de liens, vidéos, lieux GPS, notes et fichiers partagés. */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.resources"
}

dependencies {
    implementation(projects.core.storage)          // ImportedFileCopier, PrivateStorage, SharedInbox
    implementation(libs.coil.compose)              // vignettes photo (pattern module Cheptel)
    implementation(libs.androidx.activity.compose) // Photo Picker, TakePicture, OpenDocument
    implementation(libs.androidx.core.ktx)         // FileProvider
}