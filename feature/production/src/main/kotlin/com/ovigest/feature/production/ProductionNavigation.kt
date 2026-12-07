package com.ovigest.feature.production

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Production (LOT 1 : tonte, laine, lait). */
@Serializable
data object ProductionRoute

fun NavGraphBuilder.productionScreen() {
    composable<ProductionRoute> { ProductionScreen() }
}