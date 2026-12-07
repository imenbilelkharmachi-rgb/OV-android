package com.ovigest.feature.flock

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable data object FlockRoute
@Serializable data class AnimalDetailRoute(val animalId: String)
@Serializable data class AnimalEditRoute(val animalId: String? = null)

fun NavGraphBuilder.flockScreen(onAnimalClick: (String) -> Unit, onAddAnimal: () -> Unit) {
    composable<FlockRoute> { FlockListScreen(onAnimalClick = onAnimalClick, onAddAnimal = onAddAnimal) }
}

fun NavGraphBuilder.animalDetailScreen(onEdit: (String) -> Unit, onBack: () -> Unit) {
    composable<AnimalDetailRoute> { entry ->
        val route = entry.toRoute<AnimalDetailRoute>()
        AnimalDetailScreen(animalId = route.animalId, onEdit = onEdit, onBack = onBack)
    }
}

fun NavGraphBuilder.animalEditScreen(onDone: () -> Unit) {
    composable<AnimalEditRoute> { AnimalEditScreen(onDone = onDone) }
}