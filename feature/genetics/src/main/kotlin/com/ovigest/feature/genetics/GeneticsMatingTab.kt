package com.ovigest.feature.genetics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.zootech.RiskLevel
import java.util.Locale

/**
 * Accouplement : évaluation du couple LOT 1 CONSERVÉE (bouton, carte, raisons, ancêtres
 * communs) + CLASSEMENT automatique des béliers vivants pour la brebis choisie.
 * Toucher un bélier du classement le sélectionne comme père du couple à évaluer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneticsMatingTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var sirePicker by remember { mutableStateOf(false) }
    var damPicker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = { sirePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.risk_sire) + " : " + (state.codes[state.sireId] ?: stringResource(DesignR.string.none)))
            }
            OutlinedButton(onClick = { damPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.risk_dam) + " : " + (state.codes[state.damId] ?: stringResource(DesignR.string.none)))
            }
            Button(
                onClick = viewModel::assess,
                enabled = state.sireId != null && state.damId != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(DesignR.string.risk_assess)) }
        }
        state.assessment?.let { assessment ->
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val (levelRes, levelColor) = when (assessment.level) {
                            RiskLevel.LOW -> DesignR.string.risk_low to MaterialTheme.colorScheme.primary
                            RiskLevel.MODERATE -> DesignR.string.risk_moderate to MaterialTheme.colorScheme.tertiary
                            RiskLevel.HIGH -> DesignR.string.risk_high to MaterialTheme.colorScheme.error
                            RiskLevel.UNKNOWN -> DesignR.string.risk_unknown to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(stringResource(levelRes), style = MaterialTheme.typography.titleLarge, color = levelColor)
                        InfoRow(
                            stringResource(DesignR.string.risk_offspring),
                            formatPercent(assessment.offspringInbreedingCoefficient, locale),
                        )
                        if (assessment.reasons.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                assessment.reasons.forEach { reason ->
                                    AssistChip(onClick = {}, label = { Text(stringResource(riskReasonLabel(reason))) })
                                }
                            }
                        }
                        if (assessment.commonAncestors.isNotEmpty()) {
                            SectionTitle(stringResource(DesignR.string.risk_common))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                assessment.commonAncestors.forEach { id ->
                                    AssistChip(onClick = {}, label = { Text(state.codes[id] ?: id) })
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.ranking_title))
            Text(
                stringResource(R.string.ranking_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                state.damId == null -> EmptyText(stringResource(R.string.ranking_empty))
                state.sireRanking.isEmpty() -> EmptyText(stringResource(R.string.ranking_no_rams))
            }
        }
        items(state.sireRanking, key = { it.sireId }) { entry ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.selectSire(entry.sireId) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    state.codes[entry.sireId] ?: entry.sireId,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(formatPercent(entry.assessment.offspringInbreedingCoefficient, locale), style = MaterialTheme.typography.bodyMedium)
                RiskBadge(entry.assessment.level)
            }
        }
    }
    if (sirePicker) {
        SearchableSelectorDialog(
            stringResource(DesignR.string.risk_sire), state.sires, state.sireId, true,
            viewModel::selectSire, { sirePicker = false },
        )
    }
    if (damPicker) {
        SearchableSelectorDialog(
            stringResource(DesignR.string.risk_dam), state.dams, state.damId, true,
            viewModel::selectDam, { damPicker = false },
        )
    }
}