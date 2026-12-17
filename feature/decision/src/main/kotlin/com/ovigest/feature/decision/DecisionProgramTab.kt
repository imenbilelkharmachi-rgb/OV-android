package com.ovigest.feature.decision

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.ProgramItem
import com.ovigest.core.decision.ProgramItemSource
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * LOT DECISION+ — onglet Programme : « Que dois-je faire aujourd'hui et cette semaine ? ».
 * Retards + aujourd'hui + 7 jours + routines (quotidiennes → annuelles/saisonnières).
 * Les recommandations déjà couvertes par un plan de l'Assistant tâches n'apparaissent pas
 * deux fois : seule l'occurrence planifiée est listée (déduplication côté moteur).
 *
 * LOT DECISION COPILOT — trois sections additives montées ici (aucun changement de
 * DecisionScreen ni de navigation) : prévisions 90 jours, stratégie d'élevage
 * (renouvellement + gain génétique + accouplements), scénarios économiques comparés.
 * Chaque lacune nouvelle dispose d'un raccourci de saisie fonctionnel (réutilisation
 * des cibles existantes ; clés historiques déléguées à DecisionShortcutMap/GapRows).
 */
@Composable
internal fun DecisionProgramTab(
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    val program = report.program
    if (program == null) {
        Column(Modifier.fillMaxWidth().padding(32.dp)) { Text(stringResource(R.string.dec_missing)) }
        return
    }
    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (program.overdue.isNotEmpty()) {
            item(key = "overdue-head") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.decplus_program_overdue), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            items(program.overdue, key = { it.id }) { item -> ProgramItemCard(item, report, dateFmt, onOpenAnimal, onOpenTarget) }
        }
        item(key = "today-head") { Text(stringResource(R.string.decplus_program_today), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        if (program.today.isEmpty()) {
            item(key = "today-empty") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.decplus_program_empty), style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            items(program.today, key = { it.id }) { item -> ProgramItemCard(item, report, dateFmt, onOpenAnimal, onOpenTarget) }
        }
        item(key = "week-head") { Text(stringResource(R.string.decplus_program_week), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        if (program.week.isEmpty()) {
            item(key = "week-empty") { Text(stringResource(R.string.decplus_program_week_empty), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(program.week, key = { it.id }) { item -> ProgramItemCard(item, report, dateFmt, onOpenAnimal, onOpenTarget) }
        }
        if (report.routines.isNotEmpty()) {
            item(key = "routines-head") { Text(stringResource(R.string.decplus_routines), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            item(key = "routines-hint") { Text(stringResource(R.string.decplus_routines_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(report.routines, key = { "rt-" + it.key }) { r ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(routineTitle(r.key)), style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(r.cadence.label()) + " · " + stringResource(r.domain.label()),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AssistChip(onClick = { onOpenTarget(DecisionTarget.TASKS) }, label = {
                            Text(stringResource(
                                when {
                                    r.alreadyPlanned -> R.string.decplus_routine_planned
                                    !r.seasonActive -> R.string.decplus_routine_season
                                    else -> R.string.decplus_routine_suggest
                                },
                            ))
                        })
                    }
                }
            }
        }
        // ---- LOT DECISION COPILOT : anticipation, stratégie, scénarios (sections additives) ----
        forecastSection(report, onOpenAnimal)
        strategySection(report, onOpenAnimal, onOpenTarget)
        scenariosSection(report, onOpenAnimal, onOpenTarget)
        item(key = "open-tasks") {
            TextButton(onClick = { onOpenTarget(DecisionTarget.TASKS) }) { Text(stringResource(R.string.decplus_open_tasks)) }
        }
        item(key = "disclaimer-program") {
            Text(stringResource(R.string.dec_final_decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProgramItemCard(
    item: ProgramItem,
    report: DecisionReport,
    dateFmt: DateTimeFormatter,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    when (item.source) {
        ProgramItemSource.RECOMMENDATION -> {
            val rec = item.recommendation ?: return
            if (item.overdue) {
                Text(stringResource(R.string.decplus_status_overdue) + " · " + item.date.format(dateFmt),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(2.dp))
            }
            ActionCard(rec, report, onOpenAnimal, onOpenTarget)
        }
        ProgramItemSource.TASK_OCCURRENCE -> {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val domainLabel = stringResource((item.taskDomain ?: com.ovigest.core.decision.DecisionDomain.MANAGEMENT).label())
                        Text(item.taskTitle ?: stringResource(R.string.decplus_task_generic, domainLabel),
                            style = MaterialTheme.typography.bodyMedium)
                        Text(item.date.format(dateFmt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AssistChip(onClick = { onOpenTarget(DecisionTarget.TASKS) },
                        label = { Text(stringResource(taskStatusLabel(item.taskStatusKey ?: "planned"))) })
                }
            }
        }
    }
}