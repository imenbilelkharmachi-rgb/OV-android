package com.ovigest.feature.growth

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

/** Route type-safe du module Croissance (LOT 1 : pesées, GMQ, courbe, objectifs). */
@Serializable
data object GrowthRoute

/**
 * LOT DECISION RACCOURCIS — entrée paramétrée ADDITIVE vers le MÊME écran Croissance :
 * onglet initial, animal présélectionné et ouverture automatique du dialogue de pesée
 * existant (aucun formulaire dupliqué). [GrowthRoute] reste inchangé : MoreScreen,
 * tableau de bord et liens existants ne sont pas impactés.
 */
@Serializable
data class GrowthEntryRoute(
    val initialTab: Int = 0,
    val animalId: String? = null,
    val openWeighing: Boolean = false,
)

fun NavGraphBuilder.growthScreen() {
    composable<GrowthRoute> { GrowthScreen() }
    composable<GrowthEntryRoute> { entry ->
        val route = entry.toRoute<GrowthEntryRoute>()
        GrowthScreen(
            initialTab = route.initialTab,
            focusAnimalId = route.animalId,
            autoOpenWeighing = route.openWeighing,
        )
    }
}