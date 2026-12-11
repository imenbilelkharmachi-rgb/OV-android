package com.ovigest.feature.genetics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.ovigest.core.zootech.PedigreeAnimal
import java.util.Locale

/** Profondeur de l'arbre interactif (≥ 3 générations LOT 1, porté à 4). */
private const val TREE_DEPTH = 4

/**
 * Pedigree : coefficient de consanguinité calculé par le ViewModel (hors thread UI),
 * complétude par génération, arbre NAVIGABLE (toucher un ancêtre recentre l'arbre)
 * avec détection de l'implexe (ancêtre répété = signal de consanguinité).
 */
@Composable
internal fun GeneticsPedigreeTab(state: GeneticsUiState, viewModel: GeneticsViewModel) {
    var picker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    val selected = state.selectedAnimalId
    val repeated = remember(selected, state.pedigree) {
        if (selected == null) emptySet() else repeatedAncestors(selected, state.pedigree, TREE_DEPTH)
    }
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(DesignR.string.pedigree_animal) + " : " +
                        (state.codes[selected] ?: stringResource(DesignR.string.none)),
                )
            }
        }
        if (selected == null) {
            item { EmptyText(stringResource(DesignR.string.pedigree_empty)) }
        } else {
            item {
                InfoRow(
                    stringResource(DesignR.string.pedigree_inbreeding),
                    formatPercent(state.selectedAnimalInbreeding, locale),
                )
                if (state.herd?.pedigreeCyclic == true) {
                    Text(
                        stringResource(R.string.pedigree_cycle_warning),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                SectionTitle(stringResource(R.string.pedigree_completeness))
                state.selectedAnimalCompleteness.forEachIndexed { index, fraction ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.pedigree_generation, index + 1),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        LinearProgressIndicator(
                            progress = { fraction.toFloat() },
                            modifier = Modifier.weight(1f),
                        )
                        Text(formatPercent(fraction, locale, 0), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                SectionTitle(stringResource(R.string.pedigree_depth, TREE_DEPTH))
                Text(
                    stringResource(R.string.pedigree_tap_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val node = state.pedigree[selected]
                PedigreeNode(
                    id = node?.sireId,
                    roleLabel = R.string.pedigree_father,
                    depth = 1,
                    pedigree = state.pedigree,
                    codes = state.codes,
                    repeated = repeated,
                    onNavigate = viewModel::selectAnimal,
                )
                PedigreeNode(
                    id = node?.damId,
                    roleLabel = R.string.pedigree_mother,
                    depth = 1,
                    pedigree = state.pedigree,
                    codes = state.codes,
                    repeated = repeated,
                    onNavigate = viewModel::selectAnimal,
                )
            }
        }
    }
    if (picker) {
        SearchableSelectorDialog(
            title = stringResource(DesignR.string.pedigree_animal),
            options = state.codes.entries.map { it.key to it.value },
            selectedId = selected,
            onSelect = viewModel::selectAnimal,
            onDismiss = { picker = false },
        )
    }
}

/** Nœud d'arbre récursif : rôle (père/mère), code cliquable, badge implex, indentation RTL-safe. */
@Composable
private fun PedigreeNode(
    id: String?,
    roleLabel: Int,
    depth: Int,
    pedigree: Map<String, PedigreeAnimal>,
    codes: Map<String, String>,
    repeated: Set<String>,
    onNavigate: (String) -> Unit,
) {
    val nodeId = id
    val known = nodeId != null && nodeId in pedigree
    Row(
        Modifier.fillMaxWidth().padding(start = ((depth - 1) * 16).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(roleLabel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        if (known && nodeId != null) {
            TextButton(onClick = { onNavigate(nodeId) }) { Text(codes[nodeId] ?: nodeId) }
            if (nodeId in repeated) {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.pedigree_repeated)) })
            }
        } else {
            Text(
                stringResource(R.string.pedigree_unknown_parent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (known && nodeId != null && depth < TREE_DEPTH) {
        val node = pedigree.getValue(nodeId)
        PedigreeNode(node.sireId, R.string.pedigree_father, depth + 1, pedigree, codes, repeated, onNavigate)
        PedigreeNode(node.damId, R.string.pedigree_mother, depth + 1, pedigree, codes, repeated, onNavigate)
    }
}

/** Ancêtres apparaissant plusieurs fois dans l'arbre affiché (implexe). Borné par la profondeur. */
private fun repeatedAncestors(rootId: String, pedigree: Map<String, PedigreeAnimal>, maxDepth: Int): Set<String> {
    val counts = HashMap<String, Int>()
    fun walk(id: String?, depth: Int) {
        if (id == null || depth > maxDepth) return
        counts[id] = (counts[id] ?: 0) + 1
        val node = pedigree[id] ?: return
        walk(node.sireId, depth + 1)
        walk(node.damId, depth + 1)
    }
    val root = pedigree[rootId]
    walk(root?.sireId, 1)
    walk(root?.damId, 1)
    return counts.filterValues { it > 1 }.keys
}