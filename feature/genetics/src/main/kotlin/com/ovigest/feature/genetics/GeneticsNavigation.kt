package com.ovigest.feature.genetics

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Génétique (LOT 1 : races, pedigree, consanguinité, risque d'accouplement). */
@Serializable
data object GeneticsRoute

fun NavGraphBuilder.geneticsScreen() {
    composable<GeneticsRoute> { GeneticsScreen() }
}