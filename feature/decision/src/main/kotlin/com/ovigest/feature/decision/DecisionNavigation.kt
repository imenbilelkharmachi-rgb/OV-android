package com.ovigest.feature.decision

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Décision (objet stable, pattern BackupRoute). */
@Serializable
data object DecisionRoute

/**
 * Cibles de navigation découplées : le module ne connaît que cet enum ;
 * la traduction en routes réelles reste dans l'app (pattern DashboardDomain).
 */
enum class DecisionTarget {
    HEALTH, NUTRITION, REPRODUCTION, GROWTH, GENETICS, ECONOMICS, FLOCK, LAMBING, TASKS, ADVICE,
}

fun NavGraphBuilder.decisionScreen(
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    composable<DecisionRoute> {
        DecisionScreen(onOpenAnimal = onOpenAnimal, onOpenTarget = onOpenTarget)
    }
}