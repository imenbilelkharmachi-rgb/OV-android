package com.ovigest.feature.advice

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Conseils scientifiques (ouverture directe sur un module ou un conseil). */
@Serializable
data class AdviceRoute(val moduleKey: String? = null, val tipId: String? = null)

fun NavGraphBuilder.adviceScreen() {
    composable<AdviceRoute> { AdviceScreen() }
}