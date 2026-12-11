package com.ovigest.feature.flock

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.ovigest.core.common.interop.DeepLinks
import kotlinx.serialization.Serializable

/**
 * LOT INTEROP — [FlockRoute] accepte une recherche initiale optionnelle (recherche
 * express du tableau de bord, lien profond `ovigest://flock?search=…`). Sans
 * paramètre, le comportement est strictement identique à l'ancien `data object`.
 *
 * LOT CHEPTEL+ — animalDetailScreen accepte onOpenAnimal (navigation vers la fiche
 * d'un descendant). Paramètre par défaut : aucun appelant existant n'est cassé.
 */
@Serializable data class FlockRoute(val search: String? = null)
@Serializable data class AnimalDetailRoute(val animalId: String)
@Serializable data class AnimalEditRoute(val animalId: String? = null)

fun NavGraphBuilder.flockScreen(onAnimalClick: (String) -> Unit, onAddAnimal: () -> Unit) {
    composable<FlockRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.FLOCK_PATTERN }),
    ) { FlockListScreen(onAnimalClick = onAnimalClick, onAddAnimal = onAddAnimal) }
}

fun NavGraphBuilder.animalDetailScreen(
    onEdit: (String) -> Unit,
    onBack: () -> Unit,
    onOpenResources: (String) -> Unit,
    onOpenAnimal: (String) -> Unit = {},
) {
    composable<AnimalDetailRoute>(
        // QR de fiche / badge NFC NDEF / partage : ouverture directe de la fiche.
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.ANIMAL_PATTERN }),
    ) { entry ->
        val route = entry.toRoute<AnimalDetailRoute>()
        AnimalDetailScreen(
            animalId = route.animalId,
            onEdit = onEdit,
            onBack = onBack,
            onOpenResources = onOpenResources,
            onOpenAnimal = onOpenAnimal,
        )
    }
}

fun NavGraphBuilder.animalEditScreen(onDone: () -> Unit) {
    composable<AnimalEditRoute>(
        // Raccourci launcher « Ajouter un animal » (création : animalId absent).
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.ADD_ANIMAL }),
    ) { AnimalEditScreen(onDone = onDone) }
}