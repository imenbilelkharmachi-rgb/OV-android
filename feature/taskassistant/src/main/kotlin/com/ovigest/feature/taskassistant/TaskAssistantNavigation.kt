package com.ovigest.feature.taskassistant

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import androidx.navigation.navDeepLink
import com.ovigest.core.common.interop.DeepLinks

/**
 * LOT ASSISTANT — graphe de navigation du module (4 routes type-safe).
 * Enregistré par l'app via taskAssistantGraph(navController) ; le module navigue en interne.
 * CORRECTIF A3/B4 : launchSingleTop sur toutes les navigations intra-module.
 */
@Serializable
object TaskAssistantRoute

@Serializable
data class TaskPlanEditRoute(
    val planId: String? = null,
    val catalogKey: String? = null,
    val templateId: String? = null,
)

@Serializable
data class TaskTemplateEditRoute(val templateId: String? = null)

@Serializable
data class TaskExecutionRoute(val occurrenceId: String)

fun NavGraphBuilder.taskAssistantGraph(navController: NavHostController) {
        composable<TaskAssistantRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.TASKS }),
        ) {
        TaskAssistantScreen(
            onExecution = { id ->
                navController.navigate(TaskExecutionRoute(id)) { launchSingleTop = true }
            },
            onNewPlan = { catalogKey, templateId ->
                navController.navigate(
                    TaskPlanEditRoute(catalogKey = catalogKey, templateId = templateId),
                ) { launchSingleTop = true }
            },
            onEditPlan = { id ->
                navController.navigate(TaskPlanEditRoute(planId = id)) { launchSingleTop = true }
            },
            onNewTemplate = {
                navController.navigate(TaskTemplateEditRoute()) { launchSingleTop = true }
            },
            onEditTemplate = { id ->
                navController.navigate(TaskTemplateEditRoute(templateId = id)) { launchSingleTop = true }
            },
        )
    }
    composable<TaskPlanEditRoute> { entry ->
        val route = entry.toRoute<TaskPlanEditRoute>()
        TaskPlanEditScreen(
            planId = route.planId,
            catalogKey = route.catalogKey,
            templateId = route.templateId,
            onBack = { navController.popBackStack() },
        )
    }
    composable<TaskTemplateEditRoute> { entry ->
        val route = entry.toRoute<TaskTemplateEditRoute>()
        TaskTemplateEditScreen(
            templateId = route.templateId,
            onBack = { navController.popBackStack() },
        )
    }
    composable<TaskExecutionRoute> { entry ->
        val route = entry.toRoute<TaskExecutionRoute>()
        TaskExecutionScreen(
            occurrenceId = route.occurrenceId,
            onBack = { navController.popBackStack() },
        )
    }
}