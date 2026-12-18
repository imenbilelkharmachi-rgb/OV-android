package com.ovigest.feature.decision

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.copilot.CopilotDigest
import com.ovigest.core.copilot.CopilotItem
import com.ovigest.core.decision.ActionSequence
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation
import com.ovigest.core.decision.SequenceDay
import com.ovigest.core.decision.SequenceNode
import kotlinx.coroutines.launch

/**
 * LOT COPILOT TRANSVERSAL — diagramme chronologique INTERACTIF.
 *
 * Rail vertical continu (Canvas) : un point par action, coloré par priorité/état
 * (critique/retard = erreur, haute = tertiaire, réalisée = discret) ; jalons de jour
 * avec charge estimée (minutes) ; puces « Prérequis » CLIQUABLES (défilement animé
 * vers le nœud prérequis) ; nœud cliquable → carte d'action complète + cycle de vie.
 * Actions décalées par un prérequis, reports et retards mis en évidence.
 * Aucune date inventée : le bucket « à planifier » reste sans date.
 *
 * CORRECTIF COMPILATION — smart cast inter-modules impossible : SequenceNode.effectiveDate
 * est une propriété publique de core:decision ; elle est capturée dans une val LOCALE
 * (`effective`) avant le test de nullité (même règle que decision?.* dans CopilotPopup).
 */
private sealed interface SeqEntry {
    data class Header(val day: SequenceDay) : SeqEntry
    data class Node(val node: SequenceNode) : SeqEntry
    data object UnscheduledHeader : SeqEntry
}

@Composable
internal fun CopilotSequenceTab(
    digest: CopilotDigest,
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onValidate: (Recommendation) -> Unit,
    onPostpone: (Recommendation) -> Unit,
    onDone: (Recommendation) -> Unit,
    onIgnore: (Recommendation) -> Unit,
) {
    val sequence = digest.sequence
    if (sequence == null || (sequence.days.isEmpty() && sequence.unscheduled.isEmpty())) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.cop_seq_empty), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    val itemsByKey = digest.items.associateBy { it.trackingKey }
    val entries = buildList<SeqEntry> {
        sequence.days.forEach { day ->
            add(SeqEntry.Header(day))
            day.nodes.forEach { add(SeqEntry.Node(it)) }
        }
        if (sequence.unscheduled.isNotEmpty()) {
            add(SeqEntry.UnscheduledHeader)
            sequence.unscheduled.forEach { add(SeqEntry.Node(it)) }
        }
    }
    val indexByKey = entries.withIndex()
        .filter { it.value is SeqEntry.Node }
        .associate { (it.value as SeqEntry.Node).node.trackingKey to it.index }
    val nodeByKey = (sequence.days.flatMap { it.nodes } + sequence.unscheduled).associateBy { it.trackingKey }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "seq-summary") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text(stringResource(R.string.cop_seq_total, sequence.totalMinutes), style = MaterialTheme.typography.titleSmall)
                if (sequence.shiftedCount > 0) {
                    Text(
                        stringResource(R.string.cop_seq_conflicts, sequence.shiftedCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                report.forecast?.peakWeekStart?.let {
                    Text(stringResource(R.string.cop_seq_peak, copDate(it)), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    stringResource(R.string.cop_seq_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(entries, key = { _, entry ->
            when (entry) {
                is SeqEntry.Header -> "h-" + entry.day.date
                is SeqEntry.Node -> "n-" + entry.node.trackingKey
                SeqEntry.UnscheduledHeader -> "h-unscheduled"
            }
        }) { _, entry ->
            when (entry) {
                is SeqEntry.Header -> DayHeader(entry.day, sequence)
                SeqEntry.UnscheduledHeader -> Text(
                    stringResource(R.string.cop_seq_unscheduled),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                is SeqEntry.Node -> SequenceNodeRow(
                    node = entry.node,
                    nodeByKey = nodeByKey,
                    item = itemsByKey[entry.node.trackingKey],
                    expanded = expandedKey == entry.node.trackingKey,
                    onToggle = {
                        expandedKey = if (expandedKey == entry.node.trackingKey) null else entry.node.trackingKey
                    },
                    onPrereqClick = { key ->
                        indexByKey[key]?.let { idx -> scope.launch { listState.animateScrollToItem(idx) } }
                    },
                    report = report,
                    onOpenAnimal = onOpenAnimal,
                    onOpenTarget = onOpenTarget,
                    onValidate = onValidate,
                    onPostpone = onPostpone,
                    onDone = onDone,
                    onIgnore = onIgnore,
                )
            }
        }
    }
}

@Composable
private fun DayHeader(day: SequenceDay, sequence: ActionSequence) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(Modifier.width(20.dp).height(24.dp)) {
            drawCircle(color = color, radius = 7.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
        }
        Text(
            text = if (day.date == sequence.today) stringResource(R.string.cop_seq_today) else copDate(day.date),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Text(stringResource(R.string.cop_seq_day_load, day.totalMinutes), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SequenceNodeRow(
    node: SequenceNode,
    nodeByKey: Map<String, SequenceNode>,
    item: CopilotItem?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPrereqClick: (String) -> Unit,
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onValidate: (Recommendation) -> Unit,
    onPostpone: (Recommendation) -> Unit,
    onDone: (Recommendation) -> Unit,
    onIgnore: (Recommendation) -> Unit,
) {
    val rec = node.recommendation
    val railColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor: Color = when {
        node.done -> MaterialTheme.colorScheme.outline
        node.overdue || rec.priority == DecisionPriority.CRITICAL -> MaterialTheme.colorScheme.error
        rec.priority == DecisionPriority.HIGH -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Canvas(Modifier.width(20.dp).fillMaxHeight()) {
            val cx = size.width / 2
            drawLine(color = railColor, start = Offset(cx, 0f), end = Offset(cx, size.height), strokeWidth = 2.dp.toPx())
            drawCircle(color = dotColor, radius = 5.dp.toPx(), center = Offset(cx, 24.dp.toPx()))
        }
        ElevatedCard(
            Modifier.weight(1f).padding(vertical = 4.dp).clickable(onClick = onToggle),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(formatted(rec, rec.kind.texts().title), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = {}, label = { Text(stringResource(rec.priority.label()), style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = {}, label = { Text(stringResource(rec.domain.label()), style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_seq_minutes, node.estimatedMinutes), style = MaterialTheme.typography.labelSmall) })
                }
                node.dueDate?.let {
                    Text(stringResource(R.string.dec_due, copDate(it)), style = MaterialTheme.typography.bodySmall)
                }
                // CORRECTIF COMPILATION — capture LOCALE : SequenceNode.effectiveDate est une
                // propriété publique d'un AUTRE module (core:decision) → smart cast impossible
                // sur `node.effectiveDate` ; la val locale `effective` est stable et smart-castable.
                val effective = node.effectiveDate
                if (node.shifted && effective != null) {
                    Text(
                        stringResource(R.string.cop_seq_shifted) + " · " + stringResource(R.string.cop_seq_effective, copDate(effective)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                if (node.waitingOn.isNotEmpty()) {
                    Text(
                        stringResource(R.string.cop_seq_waiting, node.waitingOn.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (node.overdue) AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_seq_overdue), style = MaterialTheme.typography.labelSmall) })
                    if (node.done) AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_done), style = MaterialTheme.typography.labelSmall) })
                    if (node.postponed) AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_hist_postponed), style = MaterialTheme.typography.labelSmall) })
                }
                if (node.dependsOn.isNotEmpty()) {
                    node.dependsOn.forEach { key ->
                        val prereq = nodeByKey[key] ?: return@forEach
                        AssistChip(
                            onClick = { onPrereqClick(key) },
                            label = {
                                Text(
                                    stringResource(R.string.cop_seq_prereq, formatted(prereq.recommendation, prereq.recommendation.kind.texts().title)),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                    }
                }
                if (expanded) {
                    Spacer(Modifier.height(8.dp))
                    ActionCard(rec, report, onOpenAnimal, onOpenTarget)
                    item?.let { CopilotLifecycleRow(it, onValidate, onPostpone, onDone, onIgnore) }
                }
            }
        }
    }
}