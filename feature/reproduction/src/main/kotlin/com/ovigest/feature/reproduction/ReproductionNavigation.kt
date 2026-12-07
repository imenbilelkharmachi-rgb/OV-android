package com.ovigest.feature.reproduction

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Reproduction (LOT 1 : luttes, saillies, gestations, chaleurs). */
@Serializable
data object ReproductionRoute

fun NavGraphBuilder.reproductionScreen() {
    composable<ReproductionRoute> { ReproductionScreen() }
}