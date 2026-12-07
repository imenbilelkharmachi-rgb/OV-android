package com.ovigest.feature.health

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Santé (LOT 1 : soins, vaccins, observations, coprologie, quarantaine). */
@Serializable
data object HealthRoute

fun NavGraphBuilder.healthScreen() {
    composable<HealthRoute> { HealthScreen() }
}