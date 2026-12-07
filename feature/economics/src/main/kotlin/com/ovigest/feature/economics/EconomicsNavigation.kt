package com.ovigest.feature.economics

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Économie (LOT 1 : transactions, partenaires, synthèse de rentabilité). */
@Serializable
data object EconomicsRoute

fun NavGraphBuilder.economicsScreen() {
    composable<EconomicsRoute> { EconomicsScreen() }
}