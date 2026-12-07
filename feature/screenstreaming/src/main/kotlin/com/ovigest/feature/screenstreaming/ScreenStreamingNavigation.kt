package com.ovigest.feature.screenstreaming

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.ovigest.feature.screenstreaming.ui.ScreenStreamingScreen
import kotlinx.serialization.Serializable

/** Route type-safe du module Partage d’écran (LAN, sans serveur cloud). */
@Serializable
data object ScreenStreamingRoute

fun NavGraphBuilder.screenStreamingScreen() {
    composable<ScreenStreamingRoute> { ScreenStreamingScreen() }
}