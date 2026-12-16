package com.ovigest.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.advice.R as AdviceR
import com.ovigest.core.designsystem.R
import com.ovigest.feature.advice.AdviceRoute
import com.ovigest.feature.economics.EconomicsRoute
import com.ovigest.feature.genetics.GeneticsRoute
import com.ovigest.feature.growth.GrowthRoute
import com.ovigest.feature.infrastructure.InfrastructureRoute
import com.ovigest.feature.lambing.LambingRoute
import com.ovigest.feature.nutrition.NutritionRoute
import com.ovigest.feature.production.ProductionRoute
import com.ovigest.feature.reports.ReportsRoute
import com.ovigest.feature.reproduction.ReproductionRoute
import com.ovigest.feature.backup.BackupRoute
import com.ovigest.feature.sync.SyncRoute
import com.ovigest.feature.screenstreaming.ScreenStreamingRoute
import com.ovigest.feature.screenstreaming.R as StreamingR
import com.ovigest.feature.communication.CommunicationRoute
import com.ovigest.feature.resources.ResourcesRoute
import com.ovigest.feature.resources.R as ResourcesR
import com.ovigest.feature.taskassistant.TaskAssistantRoute
import com.ovigest.feature.taskassistant.R as TaskAssistantR
// LOT DECISION — entrée « Décision intelligente » (ajout strictement additif).
import com.ovigest.feature.decision.DecisionRoute
import com.ovigest.feature.decision.R as DecisionR

/** Entrée de module secondaire : route type-safe + libellé traduit. */
private data class ModuleEntry(val route: Any, @StringRes val titleRes: Int)

private val secondaryModules = listOf(
    ModuleEntry(ReproductionRoute, R.string.module_reproduction),
    ModuleEntry(LambingRoute, R.string.module_lambing),
    ModuleEntry(GrowthRoute, R.string.module_growth),
    ModuleEntry(GeneticsRoute, R.string.module_genetics),
    ModuleEntry(NutritionRoute, R.string.module_nutrition),
    ModuleEntry(ProductionRoute, R.string.module_production),
    ModuleEntry(InfrastructureRoute, R.string.module_infrastructure),
    ModuleEntry(EconomicsRoute, R.string.module_economics),
    ModuleEntry(ReportsRoute, R.string.module_reports),
    ModuleEntry(BackupRoute, R.string.module_backup),
    ModuleEntry(SyncRoute, R.string.module_sync),
    ModuleEntry(ScreenStreamingRoute, StreamingR.string.screen_streaming_module_title),
    ModuleEntry(CommunicationRoute(), R.string.module_communication),
    // LOT RESSOURCES — bibliothèque de ressources externes (ajout strictement additif).
    ModuleEntry(ResourcesRoute(), ResourcesR.string.resources_module_title),
    // LOT ASSISTANT — accès au module depuis l'écran « Plus » (ajout strictement additif).
    ModuleEntry(TaskAssistantRoute, TaskAssistantR.string.ta_title),
    // LOT DECISION — aide à la décision multicritère (ajout strictement additif).
    ModuleEntry(DecisionRoute, DecisionR.string.dec_module_title),
)

/**
 * LOT PAYSAGE — grille adaptative (GridCells.Adaptive) : 1 colonne en téléphone
 * portrait (rendu historique identique), 2 à 4 colonnes selon la largeur disponible
 * en paysage / tablette / multi-fenêtres. Le sous-titre occupe toute la largeur
 * (span maxLineSpan). Aucune duplication de logique : la liste des modules et la
 * navigation restent inchangées.
 */
@Composable
fun MoreScreen(onModuleClick: (Any) -> Unit, viewModel: MoreViewModel = hiltViewModel()) {
    val adviceEnabled by viewModel.adviceEnabled.collectAsStateWithLifecycle()
    val entries = secondaryModules + if (adviceEnabled) {
        listOf(ModuleEntry(AdviceRoute(), AdviceR.string.advice_module_title))
    } else {
        emptyList()
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 280.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.more_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(entries, key = { it.titleRes }) { entry ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onModuleClick(entry.route) },
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(entry.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}