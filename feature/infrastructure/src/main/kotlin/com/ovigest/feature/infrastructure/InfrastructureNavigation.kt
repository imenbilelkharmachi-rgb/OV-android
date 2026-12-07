package com.ovigest.feature.infrastructure

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Infrastructure (LOT 1 : emplacements, équipements, maintenance). */
@Serializable
data object InfrastructureRoute

fun NavGraphBuilder.infrastructureScreen() {
    composable<InfrastructureRoute> { InfrastructureScreen() }
}