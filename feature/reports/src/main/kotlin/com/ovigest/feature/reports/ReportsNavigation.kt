package com.ovigest.feature.reports

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Rapports (exports CSV + partage contrôlé, 100 % hors ligne). */
@Serializable
data object ReportsRoute

fun NavGraphBuilder.reportsScreen() {
    composable<ReportsRoute> { ReportsScreen() }
}