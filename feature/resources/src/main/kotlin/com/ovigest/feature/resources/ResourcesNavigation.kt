package com.ovigest.feature.resources

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import com.ovigest.core.common.interop.DeepLinks
import kotlinx.serialization.Serializable

/**
 * LOT RESSOURCES — routes type-safe du module.
 * [ResourcesRoute] accepte un filtre propriétaire optionnel (animal, lot, emplacement, tâche) :
 * sans paramètre, la bibliothèque générale de l'exploitation est affichée.
 */
@Serializable
data class ResourcesRoute(val ownerType: String? = null, val ownerId: String? = null)

/** Écran d'enregistrement d'un partage entrant (contenu porté par SharedInbox, pas par la route). */
@Serializable
data object ResourceSaveRoute

fun NavGraphBuilder.resourcesScreen() {
    composable<ResourcesRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.RESOURCES_PATTERN }),
    ) { ResourcesScreen() }
}

fun NavGraphBuilder.resourceSaveScreen(onDone: () -> Unit) {
    composable<ResourceSaveRoute> { ResourceSaveScreen(onDone = onDone) }
}