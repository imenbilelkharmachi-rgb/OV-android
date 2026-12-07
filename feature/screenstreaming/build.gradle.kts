/** Partage d'écran LAN + contrôle distant autorisé (MediaProjection, WebRTC, WS embarqué). */
plugins {
    alias(libs.plugins.ovigest.android.feature)
}

android {
    namespace = "com.ovigest.feature.screenstreaming"
}

dependencies {
    implementation(libs.webrtc.android)
    implementation(libs.nanohttpd.websocket)
    implementation(libs.zxing.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // Codec JSON de la signalisation (sérialisation déjà appliquée par la convention feature).
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.kotlinx.coroutines.test)
}