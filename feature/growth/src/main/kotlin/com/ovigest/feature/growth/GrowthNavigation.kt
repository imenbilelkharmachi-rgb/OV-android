package com.ovigest.feature.growth

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Croissance (LOT 1 : pesées, GMQ, courbe, objectifs). */
@Serializable
data object GrowthRoute

fun NavGraphBuilder.growthScreen() {
    composable<GrowthRoute> { GrowthScreen() }
}