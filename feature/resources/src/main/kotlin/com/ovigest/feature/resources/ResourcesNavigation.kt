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
 *
 * LOT RESSOURCES+ — resourcesScreen accepte onOpenOwner (navigation vers la fiche du
 * propriétaire, câblée par l'app ; features découplées, pattern onOpenAnimal).
 * Paramètre par défaut : aucun appelant existant n'est cassé. Routes et deep links
 * STRICTEMENT inchangés.
 */
@Serializable
data class ResourcesRoute(val ownerType: String? = null, val ownerId: String? = null)

/** Écran d'enregistrement d'un partage entrant (contenu porté par SharedInbox, pas par la route). */
@Serializable
data object ResourceSaveRoute

fun NavGraphBuilder.resourcesScreen(onOpenOwner: (String, String) -> Unit = { _, _ -> }) {
    composable<ResourcesRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.RESOURCES_PATTERN }),
    ) { ResourcesScreen(onOpenOwner = onOpenOwner) }
}

fun NavGraphBuilder.resourceSaveScreen(onDone: () -> Unit) {
    composable<ResourceSaveRoute> { ResourceSaveScreen(onDone = onDone) }
}