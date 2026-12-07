package com.ovigest.feature.nutrition

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Nutrition (LOT 1 : aliments, stocks, rations, besoins, distributions). */
@Serializable
data object NutritionRoute

fun NavGraphBuilder.nutritionScreen() {
    composable<NutritionRoute> { NutritionScreen() }
}