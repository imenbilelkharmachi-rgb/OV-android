package com.ovigest.feature.dashboard

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Tableau de bord (LOTS 1–3 : centre de pilotage intelligent). */
@Serializable
data object DashboardRoute

/** Point d'entrée de navigation du module. */
fun NavGraphBuilder.dashboardScreen(
    onAddAnimal: () -> Unit,
    onOpenFlock: () -> Unit,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
) {
    composable<DashboardRoute> {
        DashboardScreen(
            onAddAnimal = onAddAnimal,
            onOpenFlock = onOpenFlock,
            onOpenAnimal = onOpenAnimal,
            onOpenDomain = onOpenDomain,
        )
    }
}