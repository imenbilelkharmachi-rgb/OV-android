package com.ovigest.feature.decision

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.copilot.CopilotDecision
import com.ovigest.core.copilot.CopilotDecisionStatus
import com.ovigest.core.copilot.CopilotDigest
import com.ovigest.core.copilot.CopilotHistoryAction
import com.ovigest.core.copilot.CopilotImpact
import com.ovigest.core.copilot.CopilotItem
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.Recommendation
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * LOT COPILOT TRANSVERSAL — popup interactive de prévision / actions / séquence / suivi.
 *
 * Réutilisation INTÉGRALE des composants du module Décision (aucune duplication) :
 *  - ActionCard : justification scientifique, bénéfices, risques, références, matériel,
 *    raccourcis préremplis, animaux concernés ;
 *  - forecastSection / strategySection / scenariosSection : prévisions 90 j, stratégie
 *    de renouvellement, scénarios économiques chiffrés ;
 *  - KpiRow / formatted : indicateurs et gabarits de libellés traduits (fr/en/ar, RTL).
 *
 * Ajouts propres : impact transversal du dernier CRUD, cycle de vie (valider / reporter /
 * réaliser / ignorer avec motif), réglages popup + rappels, séquence interactive.
 *
 * CORRECTIFS AUDIT 80bf0c2 :
 *  - A6 : permission POST_NOTIFICATIONS demandée À L'ACTIVATION des rappels (miroir strict
 *    du pattern TaskAssistantScreen) + bouton « Autoriser » si refusée — sans elle, les
 *    rappels restaient muets sur API 33+ ;
 *  - A8 : le curseur d'heure ne persiste QU'À LA FIN du glissement (onValueChangeFinished)
 *    — plus d'écriture DataStore / ré-ancrage WorkManager à chaque pixel ;
 *  - A7 : decisionAsRecommendationOrNull — reconstruction sûre des décisions persistées
 *    (nom d'enum inconnu → repli nom brut, jamais de crash) ;
 *  - A10 : ouverture automatique sur l'onglet ACTIONS (focusActions) ; reports courts
 *    « Demain » / +3 jours en plus des 7/14/30/90 existants.
 */
@Composable
internal fun CopilotPopup(
    viewModel: CopilotViewModel,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onOpenDecision: () -> Unit,
) {
    val digest by viewModel.digest.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(if (viewModel.focusActions.value) 1 else 0) }
    var ignoreTarget by remember { mutableStateOf<Recommendation?>(null) }
    var postponeTarget by remember { mutableStateOf<Recommendation?>(null) }

    Dialog(
        onDismissRequest = viewModel::dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.92f),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.cop_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (digest.badgeCount > 0) {
                        AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_badge_new, digest.badgeCount)) })
                        Spacer(Modifier.width(8.dp))
                    }
                    IconButton(onClick = viewModel::dismiss) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.dec_close))
                    }
                }
                if (error) {
                    Text(
                        stringResource(R.string.cop_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = viewModel::clearError) { Text(stringResource(R.string.dec_close)) }
                }
                digest.impact?.let { ImpactCard(it, digest.report?.currency ?: "") }
                CopilotSettingsRow(digest, viewModel)
                ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                    listOf(
                        R.string.cop_tab_forecast, R.string.cop_tab_actions,
                        R.string.cop_tab_sequence, R.string.cop_tab_tracking,
                    ).forEachIndexed { index, res ->
                        Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(res)) })
                    }
                }
                val report = digest.report
                if (report == null) {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.dec_loading))
                    }
                } else {
                    Column(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> CopilotForecastTab(report, onOpenAnimal, onOpenTarget)
                            1 -> CopilotActionsTab(
                                digest, report, onOpenAnimal, onOpenTarget,
                                onValidate = viewModel::validate,
                                onPostpone = { postponeTarget = it },
                                onDone = viewModel::markDone,
                                onIgnore = { ignoreTarget = it },
                            )
                            2 -> CopilotSequenceTab(
                                digest = digest, report = report,
                                onOpenAnimal = onOpenAnimal, onOpenTarget = onOpenTarget,
                                onValidate = viewModel::validate,
                                onPostpone = { postponeTarget = it },
                                onDone = viewModel::markDone,
                                onIgnore = { ignoreTarget = it },
                            )
                            else -> CopilotTrackingTab(
                                digest = digest,
                                onReactivate = viewModel::reactivate,
                                onDone = viewModel::markDone,
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { viewModel.dismiss(); onOpenDecision() }) {
                        Text(stringResource(R.string.cop_open_decision))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.dec_close)) }
                }
                Text(
                    stringResource(R.string.dec_final_decision),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    ignoreTarget?.let { rec ->
        IgnoreDialog(
            onConfirm = { reason -> viewModel.ignore(rec, reason); ignoreTarget = null },
            onDismiss = { ignoreTarget = null },
        )
    }
    postponeTarget?.let { rec ->
        PostponeDialog(
            today = digest.report?.today ?: LocalDate.now(),
            onConfirm = { date -> viewModel.postpone(rec, date); postponeTarget = null },
            onDismiss = { postponeTarget = null },
        )
    }
}

// ==================== Impact transversal ====================

@Composable
private fun ImpactCard(impact: CopilotImpact, currency: String) {
    if (impact.newKeys.isEmpty() && impact.resolvedKeys.isEmpty()) return
    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.cop_impact_title), style = MaterialTheme.typography.titleSmall)
            if (impact.newKeys.isNotEmpty()) {
                Text(stringResource(R.string.cop_impact_new, impact.newKeys.size), style = MaterialTheme.typography.bodySmall)
                impact.newByDomain.forEach { (domain, count) ->
                    Text("• " + stringResource(domain.label()) + " : " + count, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (impact.resolvedKeys.isNotEmpty()) {
                Text(stringResource(R.string.cop_impact_resolved, impact.resolvedKeys.size), style = MaterialTheme.typography.bodySmall)
            }
            impact.aliveDelta?.takeIf { it != 0 }?.let {
                Text(stringResource(R.string.cop_impact_alive, signed(it)), style = MaterialTheme.typography.bodySmall)
            }
            impact.margin90Delta?.takeIf { kotlin.math.abs(it) >= 0.005 }?.let {
                Text(stringResource(R.string.cop_impact_margin, signed(it) + " " + currency), style = MaterialTheme.typography.bodySmall)
            }
            impact.feedAutonomyDelta?.takeIf { kotlin.math.abs(it) >= 0.05 }?.let {
                Text(stringResource(R.string.cop_impact_autonomy, signed(it)), style = MaterialTheme.typography.bodySmall)
            }
            impact.commercialReady30Delta?.takeIf { it != 0 }?.let {
                Text(stringResource(R.string.cop_impact_ready, signed(it)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun signed(v: Int): String = if (v >= 0) "+$v" else v.toString()
private fun signed(v: Double): String = String.format(Locale.getDefault(), "%+.1f", v)

// ==================== Réglages ====================

/**
 * CORRECTIF A6 : activation des rappels → demande POST_NOTIFICATIONS (pattern
 * TaskAssistantScreen) ; bouton « Autoriser » visible si la permission est refusée.
 * CORRECTIF A8 : l'heure n'est persistée qu'à la FIN du glissement (état local draft).
 */
@Composable
private fun CopilotSettingsRow(digest: CopilotDigest, viewModel: CopilotViewModel) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) viewModel.setReminders(true, digest.reminderHour)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.cop_auto_popup), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = digest.autoPopupEnabled, onCheckedChange = viewModel::setAutoPopup)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.cop_reminders), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(
            checked = digest.reminderEnabled,
            onCheckedChange = { enable ->
                if (enable && !granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else viewModel.setReminders(enable, digest.reminderHour)
            },
        )
    }
    if (digest.reminderEnabled) {
        if (!granted) {
            TextButton(onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.cop_notif_allow))
            }
        }
        var hourDraft by remember(digest.reminderHour) { mutableStateOf(digest.reminderHour.toFloat()) }
        Text(stringResource(R.string.cop_reminder_hour, hourDraft.toInt()), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = hourDraft,
            onValueChange = { hourDraft = it },
            onValueChangeFinished = { viewModel.setReminders(true, hourDraft.toInt()) },
            valueRange = 0f..23f,
            steps = 22,
        )
    }
}

// ==================== Onglet Prévisions ====================

@Composable
private fun CopilotForecastTab(
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "cop-kpis") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    KpiRow(R.string.cop_kpi_alive, report.kpis.aliveCount.toString())
                    KpiRow(R.string.cop_kpi_autonomy, report.kpis.feedAutonomyDays?.let { String.format(Locale.getDefault(), "%.0f", it) })
                    KpiRow(R.string.cop_kpi_ready30, report.kpis.commercialReady30.toString())
                }
            }
        }
        forecastSection(report, onOpenAnimal)
        strategySection(report, onOpenAnimal, onOpenTarget)
        scenariosSection(report, onOpenAnimal, onOpenTarget)
        if (report.herdGapKeys.isNotEmpty()) {
            item(key = "cop-gaps") {
                Column {
                    Text(stringResource(R.string.dec_gaps), style = MaterialTheme.typography.titleSmall)
                    GapRows(report.herdGapKeys, null, report)
                }
            }
        }
        item(key = "cop-disclaimer") {
            Text(stringResource(R.string.cop_seq_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ==================== Onglet Actions ====================

@Composable
private fun CopilotActionsTab(
    digest: CopilotDigest,
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onValidate: (Recommendation) -> Unit,
    onPostpone: (Recommendation) -> Unit,
    onDone: (Recommendation) -> Unit,
    onIgnore: (Recommendation) -> Unit,
) {
    val visible = digest.items.filter { !it.suppressed }
    if (visible.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.dec_no_actions), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DecisionHorizon.entries.forEach { horizon ->
            val horizonItems = visible.filter { it.recommendation.horizon == horizon }
            if (horizonItems.isNotEmpty()) {
                item(key = "cop-h-$horizon") {
                    Text(stringResource(horizon.label()), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                items(horizonItems, key = { it.recommendation.id }) { item ->
                    Column {
                        if (item.isNew) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_new_chip)) })
                            Spacer(Modifier.height(4.dp))
                        }
                        ActionCard(item.recommendation, report, onOpenAnimal, onOpenTarget)
                        CopilotLifecycleRow(item, onValidate, onPostpone, onDone, onIgnore)
                    }
                }
            }
        }
    }
}

/**
 * Barre de cycle de vie sous chaque carte d'action (états pilotés par CopilotCenter).
 * Le sujet du when est `decision?.status` — tous les accès passent par des appels
 * sécurisés `decision?.*` (pas de smart-cast sur une propriété nullable inter-module).
 */
@Composable
internal fun CopilotLifecycleRow(
    item: CopilotItem,
    onValidate: (Recommendation) -> Unit,
    onPostpone: (Recommendation) -> Unit,
    onDone: (Recommendation) -> Unit,
    onIgnore: (Recommendation) -> Unit,
) {
    val rec = item.recommendation
    val decision = item.decision
    val onShortcut = LocalDecisionShortcut.current
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (decision?.status) {
            null -> {
                TextButton(onClick = { onValidate(rec) }) { Text(stringResource(R.string.cop_validate)) }
                TextButton(onClick = { onPostpone(rec) }) { Text(stringResource(R.string.cop_postpone)) }
                TextButton(onClick = { onIgnore(rec) }) { Text(stringResource(R.string.cop_ignore)) }
            }
            CopilotDecisionStatus.VALIDATED -> {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_validated)) })
                TextButton(onClick = { onDone(rec) }) { Text(stringResource(R.string.cop_done)) }
                TextButton(onClick = { onPostpone(rec) }) { Text(stringResource(R.string.cop_postpone)) }
            }
            CopilotDecisionStatus.PLANNED -> {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_planned)) })
                decision?.occurrenceId?.let { occId ->
                    TextButton(onClick = { onShortcut(DecisionShortcut(DecisionShortcutKind.TASK_EXECUTION, occurrenceId = occId)) }) {
                        Text(stringResource(R.string.cop_open_task))
                    }
                }
                TextButton(onClick = { onDone(rec) }) { Text(stringResource(R.string.cop_done)) }
            }
            CopilotDecisionStatus.POSTPONED -> {
                val date = decision?.snoozeUntilEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "-"
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_postponed, date)) })
                TextButton(onClick = { onValidate(rec) }) { Text(stringResource(R.string.cop_validate_only)) }
                TextButton(onClick = { onDone(rec) }) { Text(stringResource(R.string.cop_done)) }
            }
            CopilotDecisionStatus.DONE -> {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_done)) })
            }
            CopilotDecisionStatus.IGNORED -> {
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.cop_status_ignored)) })
            }
        }
    }
}

// ==================== Dialogues ====================

@Composable
private fun IgnoreDialog(onConfirm: (String?) -> Unit, onDismiss: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cop_ignore_title)) },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(stringResource(R.string.cop_ignore_reason)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason) }) { Text(stringResource(R.string.cop_ignore_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cop_cancel)) } },
    )
}

/** CORRECTIF A10 : reports courts « Demain » / +3 j (usage quotidien) + 7/14/30/90 existants. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostponeDialog(today: LocalDate, onConfirm: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cop_postpone_title)) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = { onConfirm(today.plusDays(1)) },
                    label = { Text(stringResource(R.string.cop_postpone_tomorrow)) },
                )
                FilterChip(
                    selected = false,
                    onClick = { onConfirm(today.plusDays(3)) },
                    label = { Text(stringResource(R.string.cop_postpone_3days)) },
                )
                listOf(7, 14, 30, 90).forEach { days ->
                    FilterChip(
                        selected = false,
                        onClick = { onConfirm(today.plusDays(days.toLong())) },
                        label = { Text(stringResource(R.string.cop_postpone_days, days)) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cop_cancel)) } },
    )
}

// ==================== Helpers partagés (worker inclus) ====================

/**
 * Arguments de gabarit d'une recommandation — MIROIR de l'ordre de [formatted]
 * (DecisionScreen) pour le rendu HORS composition (notifications du worker).
 * Consommé par CopilotReminderWorker : un seul ordre d'arguments, aucun doublon.
 */
internal fun recommendationArgs(rec: Recommendation): Array<String> = arrayOf(
    rec.params["count"] ?: "", rec.params["value"] ?: "", rec.params["days"] ?: "", rec.params["label"] ?: "",
)

/** Reconstruction d'une recommandation depuis une décision persistée (retraduction à chaud). */
internal fun decisionAsRecommendation(d: CopilotDecision): Recommendation = Recommendation(
    kind = ActionKind.valueOf(d.kindName),
    horizon = DecisionHorizon.valueOf(d.horizonName),
    priority = DecisionPriority.valueOf(d.priorityName),
    domain = DecisionDomain.valueOf(d.domainName),
    animalIds = d.animalIds,
    lotId = d.lotId,
    dueDate = d.dueDateEpochDay?.let { LocalDate.ofEpochDay(it) },
    evidence = EvidenceLevel.valueOf(d.evidenceName),
    sourceIds = emptyList(),
    params = d.params,
)

/**
 * CORRECTIF A7 : version SÛRE pour l'UI — un nom d'enum inconnu (données d'une version
 * antérieure/postérieure) retourne null : l'appelant affiche le nom brut, jamais de crash.
 */
internal fun decisionAsRecommendationOrNull(d: CopilotDecision): Recommendation? =
    runCatching { decisionAsRecommendation(d) }.getOrNull()

@StringRes internal fun CopilotHistoryAction.label(): Int = when (this) {
    CopilotHistoryAction.VALIDATED -> R.string.cop_status_validated
    CopilotHistoryAction.PLANNED -> R.string.cop_status_planned
    CopilotHistoryAction.POSTPONED -> R.string.cop_hist_postponed
    CopilotHistoryAction.DONE -> R.string.cop_status_done
    CopilotHistoryAction.IGNORED -> R.string.cop_status_ignored
    CopilotHistoryAction.REACTIVATED -> R.string.cop_hist_reactivated
}

internal fun copDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))