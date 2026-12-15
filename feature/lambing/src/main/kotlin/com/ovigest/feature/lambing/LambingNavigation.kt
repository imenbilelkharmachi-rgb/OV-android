package com.ovigest.feature.lambing

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Routes type-safe du module Agnelages (liste, saisie, détail). */
@Serializable data object LambingRoute
@Serializable data object LambingRecordRoute
@Serializable data class LambingDetailRoute(val kindlingId: String)

/**
 * LOT L5 — [onOpenAnimal] : ouverture de la fiche animal (Cheptel) depuis l'onglet
 * Brebis. Callback découplé : le module ne connaît aucune route d'un autre module,
 * l'app fait la correspondance (pattern dashboard / flockScreen).
 */
fun NavGraphBuilder.lambingScreen(
    onKindlingClick: (String) -> Unit,
    onRecord: () -> Unit,
    onOpenAnimal: (String) -> Unit,
) {
    composable<LambingRoute> {
        LambingListScreen(
            onKindlingClick = onKindlingClick,
            onRecord = onRecord,
            onOpenAnimal = onOpenAnimal,
        )
    }
}

fun NavGraphBuilder.lambingRecordScreen(onDone: () -> Unit) {
    composable<LambingRecordRoute> { LambingRecordScreen(onDone = onDone) }
}

fun NavGraphBuilder.lambingDetailScreen() {
    composable<LambingDetailRoute> { LambingDetailScreen() }
}