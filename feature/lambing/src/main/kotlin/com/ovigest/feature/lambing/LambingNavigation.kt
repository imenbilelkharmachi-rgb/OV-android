package com.ovigest.feature.lambing

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Routes type-safe du module Agnelages (liste, saisie, détail). */
@Serializable data object LambingRoute
@Serializable data object LambingRecordRoute
@Serializable data class LambingDetailRoute(val kindlingId: String)

fun NavGraphBuilder.lambingScreen(onKindlingClick: (String) -> Unit, onRecord: () -> Unit) {
    composable<LambingRoute> {
        LambingListScreen(onKindlingClick = onKindlingClick, onRecord = onRecord)
    }
}

fun NavGraphBuilder.lambingRecordScreen(onDone: () -> Unit) {
    composable<LambingRecordRoute> { LambingRecordScreen(onDone = onDone) }
}

fun NavGraphBuilder.lambingDetailScreen() {
    composable<LambingDetailRoute> { LambingDetailScreen() }
}