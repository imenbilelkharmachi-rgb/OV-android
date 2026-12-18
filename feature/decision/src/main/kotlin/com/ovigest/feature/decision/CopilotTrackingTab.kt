package com.ovigest.feature.decision

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.copilot.CopilotDecision
import com.ovigest.core.copilot.CopilotDecisionStatus
import com.ovigest.core.copilot.CopilotDigest
import com.ovigest.core.copilot.CopilotHistoryEntry
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.Recommendation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * LOT COPILOT TRANSVERSAL — suivi des décisions et historique.
 *
 * Chaque décision est retraduite À CHAUD (les noms d'enum + paramètres sont persistés,
 * jamais le texte) ; « Reconsidérer » rouvre une action ignorée/réalisée ; « Ouvrir la
 * tâche » saute vers l'exécution Assistant ; l'historique horodaté conserve les motifs.
 *
 * CORRECTIFS AUDIT 80bf0c2 :
 *  - A7 : reconstruction SÛRE (decisionAsRecommendationOrNull) — un nom d'enum inconnu
 *    affiche le nom brut au lieu de planter l'écran ;
 *  - A10 : échéance effective affichée (report inclus) + puce « En retard » pour les
 *    actions suivies non closes (réutilise dec_due / cop_seq_overdue, zéro doublon).
 */
@Composable
internal fun CopilotTrackingTab(
    digest: CopilotDigest,
    onReactivate: (String) -> Unit,
    onDone: (Recommendation) -> Unit,
) {
    val decisions = digest.decisions.values.sortedByDescending { it.updatedAtEpochMillis }
    if (decisions.isEmpty() && digest.history.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.cop_track_empty), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    val onShortcut = LocalDecisionShortcut.current
    val today = digest.report?.today
    LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (decisions.isNotEmpty()) {
            item(key = "track-head") {
                Text(stringResource(R.string.cop_track_active), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            items(decisions, key = { it.trackingKey }) { d ->
                val rec = decisionAsRecommendationOrNull(d)
                val dueEpoch = (if (d.status == CopilotDecisionStatus.POSTPONED) d.snoozeUntilEpochDay else null) ?: d.dueDateEpochDay
                val isOverdue = today != null && dueEpoch != null && dueEpoch < today.toEpochDay() &&
                    d.status != CopilotDecisionStatus.DONE && d.status != CopilotDecisionStatus.IGNORED
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            if (rec != null) formatted(rec, rec.kind.texts().title) else d.kindName,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            AssistChip(onClick = {}, label = { Text(statusLabel(d), style = MaterialTheme.typography.labelSmall) })
                            if (rec != null) {
                                AssistChip(onClick = {}, label = { Text(stringResource(rec.domain.label()), style = MaterialTheme.typography.labelSmall) })
                            }
                            if (isOverdue) {
                                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_seq_overdue), style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                        dueEpoch?.let {
                            Text(
                                stringResource(R.string.dec_due, copDate(LocalDate.ofEpochDay(it))),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        d.reason?.let {
                            Text(stringResource(R.string.cop_track_reason, it), style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            when (d.status) {
                                CopilotDecisionStatus.DONE, CopilotDecisionStatus.IGNORED ->
                                    TextButton(onClick = { onReactivate(d.trackingKey) }) { Text(stringResource(R.string.cop_reactivate)) }
                                CopilotDecisionStatus.VALIDATED, CopilotDecisionStatus.PLANNED, CopilotDecisionStatus.POSTPONED ->
                                    if (rec != null) {
                                        TextButton(onClick = { onDone(rec) }) { Text(stringResource(R.string.cop_done)) }
                                    }
                            }
                            d.occurrenceId?.let { occId ->
                                TextButton(onClick = { onShortcut(DecisionShortcut(DecisionShortcutKind.TASK_EXECUTION, occurrenceId = occId)) }) {
                                    Text(stringResource(R.string.cop_open_task))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (digest.history.isNotEmpty()) {
            item(key = "hist-head") {
                Text(stringResource(R.string.cop_track_history), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            items(digest.history, key = { it.atEpochMillis.toString() + ":" + it.trackingKey + ":" + it.action.name }) { entry ->
                HistoryRow(entry)
            }
        }
    }
}

@Composable
private fun statusLabel(d: CopilotDecision): String = when (d.status) {
    CopilotDecisionStatus.VALIDATED -> stringResource(R.string.cop_status_validated)
    CopilotDecisionStatus.PLANNED -> stringResource(R.string.cop_status_planned)
    CopilotDecisionStatus.POSTPONED -> stringResource(
        R.string.cop_status_postponed,
        d.snoozeUntilEpochDay?.let { copDate(LocalDate.ofEpochDay(it)) } ?: "-",
    )
    CopilotDecisionStatus.DONE -> stringResource(R.string.cop_status_done)
    CopilotDecisionStatus.IGNORED -> stringResource(R.string.cop_status_ignored)
}

@Composable
private fun HistoryRow(entry: CopilotHistoryEntry) {
    val kind = runCatching { ActionKind.valueOf(entry.kindName) }.getOrNull()
    val title = kind?.let {
        val rec = Recommendation(
            kind = it, horizon = DecisionHorizon.SHORT_TERM, priority = DecisionPriority.MEDIUM,
            domain = DecisionDomain.MANAGEMENT, evidence = EvidenceLevel.ESTIMATED,
            sourceIds = emptyList(), params = entry.params,
        )
        formatted(rec, it.texts().title)
    } ?: entry.kindName
    val date = copDate(LocalDate.ofInstant(Instant.ofEpochMilli(entry.atEpochMillis), ZoneId.systemDefault()))
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            date + " · " + stringResource(entry.action.label()) + " · " + title,
            style = MaterialTheme.typography.bodySmall,
        )
        entry.reason?.let {
            Text(stringResource(R.string.cop_track_reason, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}