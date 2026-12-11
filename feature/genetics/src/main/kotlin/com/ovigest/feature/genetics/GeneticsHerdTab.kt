package com.ovigest.feature.genetics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.zootech.HerdGenetics
import com.ovigest.core.zootech.RiskLevel
import java.util.Locale

/**
 * Troupeau : synthèse génétique (consanguinité moyenne/max, animaux à risque, complétude,
 * fondateurs effectifs, concentration des béliers) + audit d'intégrité de la généalogie.
 * Toucher un animal ouvre son pedigree (onglet Pedigree recentré).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneticsHerdTab(state: GeneticsUiState, onOpenPedigree: (String) -> Unit) {
    val herd = state.herd
    val locale = Locale.getDefault()
    if (herd == null || herd.aliveCount == 0) {
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item { EmptyText(stringResource(R.string.herd_empty)) }
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (herd.pedigreeCyclic) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.pedigree_cycle_warning),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatCard(stringResource(R.string.herd_alive), herd.aliveCount.toString())
                StatCard(stringResource(R.string.herd_mean_f), formatPercent(herd.meanInbreeding, locale))
                StatCard(stringResource(R.string.herd_max_f), formatPercent(herd.maxInbreeding, locale))
                StatCard(stringResource(R.string.herd_elevated), herd.elevatedCount.toString())
                StatCard(stringResource(R.string.herd_high), herd.highCount.toString())
                StatCard(stringResource(R.string.herd_known_sire), formatPercent(herd.knownSireShare, locale, 0))
                StatCard(stringResource(R.string.herd_known_dam), formatPercent(herd.knownDamShare, locale, 0))
                StatCard(stringResource(R.string.herd_founders), herd.founderCount.toString())
                StatCard(
                    stringResource(R.string.herd_effective_founders),
                    herd.effectiveFounders?.let { Formatters.number(it, locale, 1) } ?: "—",
                )
            }
            Text(
                stringResource(R.string.herd_founders_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (herd.topInbred.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.herd_top_inbred)) }
            items(herd.topInbred, key = { it.animalId }) { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPedigree(entry.animalId) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        state.codes[entry.animalId] ?: entry.animalId,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatPercent(entry.coefficient, locale), style = MaterialTheme.typography.bodyMedium)
                    RiskBadge(levelForCoefficient(entry.coefficient))
                }
            }
        }
        if (herd.sireUsage.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.herd_sire_usage))
                Text(
                    stringResource(R.string.herd_sire_usage_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(herd.sireUsage, key = { it.sireId }) { usage ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.codes[usage.sireId] ?: usage.sireId,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            pluralStringResource(R.plurals.herd_offspring_count, usage.offspringCount, usage.offspringCount),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { usage.share.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item { SectionTitle(stringResource(R.string.herd_audit)) }
        if (state.auditIssues.isEmpty()) {
            item { EmptyText(stringResource(R.string.herd_audit_ok)) }
        } else {
            item {
                Text(
                    stringResource(R.string.herd_audit_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.auditIssues, key = { "${it.kind.name}_${it.animalId}_${it.parentId ?: ""}" }) { issue ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPedigree(issue.animalId) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        stringResource(issueLabel(issue.kind)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    val animalCode = state.codes[issue.animalId] ?: issue.animalId
                    val parentCode = issue.parentId?.let { state.codes[it] ?: it }
                    Text(
                        if (parentCode != null) "$animalCode · $parentCode" else animalCode,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Niveau de risque d'un coefficient individuel — mêmes bornes que le moteur. */
private fun levelForCoefficient(coefficient: Double): RiskLevel = when {
    coefficient > HerdGenetics.HIGH_THRESHOLD -> RiskLevel.HIGH
    coefficient >= HerdGenetics.MODERATE_THRESHOLD -> RiskLevel.MODERATE
    else -> RiskLevel.LOW
}