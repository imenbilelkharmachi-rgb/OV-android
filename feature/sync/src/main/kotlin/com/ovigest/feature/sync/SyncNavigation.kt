package com.ovigest.feature.sync

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Synchronisation (LOT 1 : P2P Nearby, sans serveur). */
@Serializable
data object SyncRoute

fun NavGraphBuilder.syncScreen() {
    composable<SyncRoute> { SyncScreen() }
}