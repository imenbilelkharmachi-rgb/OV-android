package com.ovigest.feature.decision

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * LOT COPILOT TRANSVERSAL — points d'entrée UI publics consommés par la coquille (app).
 *
 * [CopilotAssistantButton] : bouton PERMANENT de la barre supérieure → visible dans
 * CHAQUE module sans modifier aucun écran métier ; badge = nouvelles recommandations
 * pertinentes + actions suivies en retard.
 * CORRECTIF AUDIT A10 : la description accessible ANNONCE le nombre d'éléments à traiter
 * (lecteurs d'écran) — le badge visuel seul n'était pas vocalisé.
 *
 * [CopilotPopupHost] : overlay Dialog global (au-dessus de la navigation) déclenché
 * automatiquement après CRUD (CopilotCenter.events) ou manuellement (bouton).
 * Les callbacks de navigation restent découplés (DecisionTarget / DecisionShortcut),
 * l'app fait la correspondance vers les routes réelles (pattern existant).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CopilotAssistantButton(viewModel: CopilotViewModel) {
    val digest by viewModel.digest.collectAsStateWithLifecycle()
    IconButton(onClick = viewModel::open) {
        BadgedBox(
            badge = {
                if (digest.badgeCount > 0) {
                    Badge { Text(digest.badgeCount.toString()) }
                }
            },
        ) {
            Icon(
                imageVector = Icons.Filled.Psychology,
                contentDescription = if (digest.badgeCount > 0) {
                    stringResource(R.string.cop_button_desc_badge, digest.badgeCount)
                } else {
                    stringResource(R.string.cop_button_desc)
                },
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun CopilotPopupHost(
    viewModel: CopilotViewModel,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onShortcut: (DecisionShortcut) -> Unit,
    onOpenDecision: () -> Unit,
) {
    val show by viewModel.showPopup.collectAsStateWithLifecycle()
    if (show) {
        CompositionLocalProvider(LocalDecisionShortcut provides onShortcut) {
            CopilotPopup(
                viewModel = viewModel,
                onOpenAnimal = onOpenAnimal,
                onOpenTarget = onOpenTarget,
                onOpenDecision = onOpenDecision,
            )
        }
    }
}