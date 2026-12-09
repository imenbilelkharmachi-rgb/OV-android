package com.ovigest.feature.dashboard

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import com.ovigest.core.common.interop.DeepLinks
import kotlinx.serialization.Serializable

/** Route type-safe du module Tableau de bord (LOTS 1–3 : centre de pilotage intelligent). */
@Serializable
data object DashboardRoute

/**
 * LOT INTEROP — raccourcis du centre de pilotage. Le dashboard ne connaît QUE cet
 * enum (découplage identique à DashboardDomain) ; l'app fait la correspondance vers
 * les routes type-safe des modules (TaskAssistant, Reports, Communication, Backup, Sync).
 */
enum class DashboardQuickAction { ADD_ANIMAL, TASKS, REPORTS, COMMUNICATION, BACKUP, SYNC }

/** Point d'entrée de navigation du module. */
fun NavGraphBuilder.dashboardScreen(
    onAddAnimal: () -> Unit,
    onOpenFlock: () -> Unit,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onSearchFlock: (String) -> Unit,
) {
    composable<DashboardRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.DASHBOARD }),
    ) {
        DashboardScreen(
            onAddAnimal = onAddAnimal,
            onOpenFlock = onOpenFlock,
            onOpenAnimal = onOpenAnimal,
            onOpenDomain = onOpenDomain,
            onQuickAction = onQuickAction,
            onSearchFlock = onSearchFlock,
        )
    }
}