package com.ovigest.feature.decision

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ovigest.core.decision.AnimalScenario
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.EvidenceLevel
import com.ovigest.core.decision.ForecastEvent
import com.ovigest.core.decision.ForecastKind
import com.ovigest.core.decision.GeneticGainProjection
import com.ovigest.core.decision.ScenarioOption
import com.ovigest.core.decision.ScenarioOptionKind
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * LOT DECISION COPILOT — sections additives de l'onglet Programme (LazyListScope) :
 * prévisions 90 j, stratégie d'élevage, scénarios économiques. Aucun écran dupliqué :
 * réutilise KpiRow / ShortcutChips / GapRows / LocalDecisionShortcut existants ; les
 * nouvelles lacunes ont TOUTES un raccourci de saisie fonctionnel (cibles existantes).
 */

// ================= PRÉVISIONS =================

internal fun LazyListScope.forecastSection(report: DecisionReport, onOpenAnimal: (String) -> Unit) {
    val f = report.forecast ?: return
    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    item(key = "cp-forecast-head") { SectionTitle(stringResource(R.string.decc_forecast_title, f.horizonDays)) }
    item(key = "cp-forecast-summary") {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                KpiRow(R.string.decc_forecast_kindlings, f.expectedKindlings.toString())
                KpiRow(R.string.decc_forecast_lambs, f.expectedLambs?.toString())
                KpiRow(R.string.decc_forecast_weanings, f.expectedWeanings.toString())
                KpiRow(R.string.decc_forecast_peak, f.peakWeekStart?.format(dateFmt))
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.decc_forecast_method), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val active = f.weeks.filter { it.events.isNotEmpty() }
    if (active.isEmpty()) {
        item(key = "cp-forecast-empty") { Text(stringResource(R.string.decc_forecast_empty), style = MaterialTheme.typography.bodyMedium) }
    } else {
        items(active, key = { "cp-week-" + it.weekStart }) { week ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.decc_week_range, week.weekStart.format(dateFmt), week.weekEnd.format(dateFmt)),
                        style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.decc_forecast_workload, week.workloadCount),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    week.events.forEach { ev -> ForecastEventRow(ev, report, onOpenAnimal) }
                }
            }
        }
    }
    if (f.dataGapKeys.isNotEmpty()) item(key = "cp-forecast-gaps") { CopilotGapRows(f.dataGapKeys, null, report) }
}

@Composable
private fun ForecastEventRow(ev: ForecastEvent, report: DecisionReport, onOpenAnimal: (String) -> Unit) {
    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(ev.kind.label()) + " · " + ev.date.format(dateFmt) +
                    (ev.label?.let { " · $it" } ?: "") + " · " + ev.count,
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            )
            AssistChip(onClick = {}, label = { Text(stringResource(ev.evidence.label())) })
        }
        val first = ev.animalIds.firstOrNull()
        val shortcuts = when (ev.kind) {
            ForecastKind.KINDLING, ForecastKind.KINDLING_ESTIMATED -> listOf(
                DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.LAMBING),
                DecisionShortcut(DecisionShortcutKind.KINDLING_RECORD),
            )
            ForecastKind.WEANING -> listOf(DecisionShortcut(DecisionShortcutKind.WEANING, animalId = first))
            ForecastKind.DRY_OFF -> listOf(DecisionShortcut(DecisionShortcutKind.MILK_RECORD, animalId = first))
            ForecastKind.VACCINE_BOOSTER -> listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_VACCINE, animalId = first))
            ForecastKind.PREGNANCY_CHECK -> listOf(DecisionShortcut(DecisionShortcutKind.PREGNANCY_CHECK, animalId = first))
            ForecastKind.STOCK_RUNOUT -> listOf(DecisionShortcut(DecisionShortcutKind.FEED_STOCK))
            ForecastKind.COMMERCIAL_READY -> listOf(DecisionShortcut(DecisionShortcutKind.TRANSACTION))
            ForecastKind.MATING_CAMPAIGN -> listOf(DecisionShortcut(DecisionShortcutKind.MATING))
            ForecastKind.QUARANTINE_END, ForecastKind.WITHDRAWAL_END ->
                listOf(DecisionShortcut(DecisionShortcutKind.HEALTH_CARE, animalId = first))
        }
        ShortcutChips(shortcuts)
        if (first != null) {
            val code = report.evaluations.firstOrNull { it.animalId == first }?.code ?: first
            TextButton(onClick = { onOpenAnimal(first) }) { Text(code) }
        }
    }
}

// ================= STRATÉGIE =================

internal fun LazyListScope.strategySection(
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    val s = report.strategy ?: return
    item(key = "cp-strategy-head") { SectionTitle(stringResource(R.string.decc_strategy_title)) }
    item(key = "cp-strategy-replacement") {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                val r = s.replacement
                KpiRow(R.string.decc_strategy_ewes, r.eweCount.toString())
                KpiRow(R.string.decc_strategy_aged, r.agedEweCount.toString())
                KpiRow(R.string.decc_strategy_culls, r.cullCandidateCount.toString())
                KpiRow(R.string.decc_strategy_need, r.replacementNeed?.toString())
                KpiRow(R.string.decc_strategy_candidates, r.candidateIds.size.toString())
                KpiRow(R.string.decc_strategy_deficit, r.deficit?.toString())
                KpiRow(R.string.decc_strategy_surplus, r.surplus?.toString())
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.decc_strategy_method), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                ShortcutChips(listOf(DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.GENETICS)))
                if (r.candidateIds.isNotEmpty()) {
                    Text(stringResource(R.string.decc_strategy_candidates), style = MaterialTheme.typography.labelLarge)
                    r.candidateIds.take(5).forEach { id ->
                        val code = report.evaluations.firstOrNull { it.animalId == id }?.code ?: id
                        TextButton(onClick = { onOpenAnimal(id) }) { Text(code) }
                    }
                }
            }
        }
    }
    if (s.gains.isNotEmpty()) {
        item(key = "cp-strategy-gains") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.decc_strategy_gains), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    s.gains.forEach { g -> GainRow(g) }
                }
            }
        }
    }
    item(key = "cp-strategy-mating") {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.decc_assignments), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                KpiRow(R.string.decc_assignments_mean, s.meanOffspringInbreedingPercent?.let { pct1(it) })
                KpiRow(R.string.decc_ram_capacity, "${s.activeRamCount} / ${s.ramCapacityNeeded?.toString() ?: "—"}")
                if (s.sireRotationDue) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.decc_rotation_due), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(6.dp))
                s.assignments.take(5).forEach { a ->
                    val eweCode = report.evaluations.firstOrNull { it.animalId == a.eweId }?.code ?: a.eweId
                    val ramCode = report.evaluations.firstOrNull { it.animalId == a.ramId }?.code ?: a.ramId
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onOpenAnimal(a.eweId) }) { Text(eweCode) }
                        Text("→ $ramCode", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(a.expectedInbreedingPercent?.let { pct1(it) } ?: "—", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(6.dp))
                        AssistChip(onClick = {}, label = { Text(stringResource(assignmentRiskLabel(a.riskKey))) })
                    }
                }
                if (s.assignments.size > 5) {
                    Text(stringResource(R.string.decc_assignments_more, s.assignments.size - 5), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { onOpenTarget(DecisionTarget.GENETICS) }) { Text(stringResource(R.string.dec_open_genetics)) }
            }
        }
    }
    if (s.dataGapKeys.isNotEmpty()) item(key = "cp-strategy-gaps") { CopilotGapRows(s.dataGapKeys, null, report) }
}

@Composable
private fun GainRow(g: GeneticGainProjection) {
    val unit = copilotUnitLabel(g.unitKey)?.let { stringResource(it) } ?: g.unitKey
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(copilotTraitLabel(g.traitKey)?.let { stringResource(it) } ?: g.traitKey,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        KpiRow(R.string.decc_gain_differential, g.selectionDifferential?.let { fmt3(it) + " " + unit })
        KpiRow(R.string.decc_gain_h2, fmt2(g.heritability))
        KpiRow(R.string.decc_gain_per_gen, g.gainPerGeneration?.let { fmt3(it) + " " + unit })
        KpiRow(R.string.decc_gain_projected, g.projectedGain?.let { fmt3(it) + " " + unit })
        Text(stringResource(R.string.decc_gain_horizon, g.generations, fmt1(g.generationIntervalYears * g.generations)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ================= SCÉNARIOS =================

internal fun LazyListScope.scenariosSection(
    report: DecisionReport,
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
) {
    val market = report.market
    val scenarios = report.scenarios
    if (market == null && scenarios.isEmpty()) return
    item(key = "cp-scenarios-head") { SectionTitle(stringResource(R.string.decc_scenarios_title)) }
    if (market != null) {
        item(key = "cp-market") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    KpiRow(R.string.decc_market_price, market.pricePerKgLive?.let { fmt2(it) + " " + report.currency + " / kg" })
                    KpiRow(R.string.decc_market_sample, market.priceSampleSize.toString())
                    KpiRow(R.string.decc_market_median, market.medianSalePricePerHead?.let { fmt2(it) + " " + report.currency })
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.decc_market_method), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (market.pricePerKgLive == null) CopilotGapRows(listOf("gap_sale_price"), null, report)
                    TextButton(onClick = { onOpenTarget(DecisionTarget.ECONOMICS) }) { Text(stringResource(R.string.dec_open_module)) }
                }
            }
        }
    }
    items(scenarios, key = { "cp-sc-" + it.animalId + "-" + it.kind.name }) { sc ->
        ScenarioCard(sc, report, onOpenAnimal)
    }
}

@Composable
private fun ScenarioCard(sc: AnimalScenario, report: DecisionReport, onOpenAnimal: (String) -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onOpenAnimal(sc.animalId) }) { Text(sc.code, style = MaterialTheme.typography.titleSmall) }
                Spacer(Modifier.weight(1f))
                AssistChip(onClick = {}, label = { Text(stringResource(sc.kind.label())) })
            }
            Spacer(Modifier.height(4.dp))
            KpiRow(R.string.decc_scenario_weight, sc.currentWeightKg?.let { fmt1(it) + " kg" })
            sc.targetWeightKg?.let { KpiRow(R.string.decc_scenario_target, fmt1(it) + " kg") }
            sc.daysToTarget?.let { KpiRow(R.string.decc_scenario_days, it.toString()) }
            Spacer(Modifier.height(6.dp))
            sc.options.forEach { opt -> OptionRow(opt, sc, report.currency) }
            Spacer(Modifier.height(6.dp))
            when {
                sc.blocked -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.decc_scenario_blocked, sc.blockedUntil?.toString() ?: "—"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                sc.netAdvantage != null -> Text(
                    stringResource(R.string.decc_scenario_advantage, fmt2(sc.netAdvantage!!), report.currency),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                )
                else -> Text(stringResource(R.string.decc_scenario_no_comparison),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val risks = sc.options.flatMap { it.riskKeys }.distinct()
            if (risks.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                risks.forEach { key ->
                    copilotRiskLabel(key)?.let {
                        Text("• " + stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (sc.dataGapKeys.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                CopilotGapRows(sc.dataGapKeys, sc.animalId, report)
            }
            Spacer(Modifier.height(6.dp))
            ShortcutChips(buildList {
                add(DecisionShortcut(DecisionShortcutKind.ANIMAL_FICHE, animalId = sc.animalId))
                add(DecisionShortcut(DecisionShortcutKind.TRANSACTION))
                if (sc.weightEvidence != EvidenceLevel.ESTABLISHED) {
                    add(DecisionShortcut(DecisionShortcutKind.WEIGHING, animalId = sc.animalId))
                }
            })
        }
    }
}

@Composable
private fun OptionRow(opt: ScenarioOption, sc: AnimalScenario, currency: String) {
    val isBest = sc.bestOption == opt.kind
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val label = when (opt.kind) {
            ScenarioOptionKind.FINISH_TO_TARGET -> stringResource(R.string.decc_opt_finish, sc.targetWeightKg?.let { fmt1(it) } ?: "—")
            else -> stringResource(opt.kind.label())
        }
        Text(
            label + (if (opt.horizonDays > 0) " (J+" + opt.horizonDays + ")" else ""),
            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isBest) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(opt.net?.let { fmt2(it) + " " + currency } ?: stringResource(R.string.dec_missing),
            style = MaterialTheme.typography.bodyMedium)
        if (isBest) {
            Spacer(Modifier.width(6.dp))
            AssistChip(onClick = {}, label = { Text(stringResource(R.string.decc_scenario_best)) })
        }
    }
}

// ================= LACUNES COPILOT =================

/**
 * Nouvelles lacunes : libellé + gravité + bouton « Saisir » (raccourci fonctionnel obligatoire).
 * Les clés historiques sont déléguées à GapRows/DecisionShortcutMap (aucune duplication).
 */
@Composable
private fun CopilotGapRows(keys: List<String>, animalId: String?, report: DecisionReport) {
    val onShortcut = LocalDecisionShortcut.current
    keys.forEach { key ->
        val newLabel = copilotGapLabel(key)
        if (newLabel == null) {
            GapRows(listOf(key), animalId, report)
        } else {
            val (severity, shortcut) = copilotGapInfo(key)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("• " + stringResource(newLabel), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                AssistChip(onClick = {}, label = { Text(stringResource(severity.label()), style = MaterialTheme.typography.labelSmall) })
                TextButton(onClick = { onShortcut(shortcut) }) { Text(stringResource(R.string.decs_enter)) }
            }
        }
    }
}

private fun copilotGapInfo(key: String): Pair<DecisionGapSeverity, DecisionShortcut> = when (key) {
    "gap_sale_price" -> DecisionGapSeverity.RECOMMENDED to DecisionShortcut(DecisionShortcutKind.TRANSACTION)
    "gap_feed_cost" -> DecisionGapSeverity.RECOMMENDED to DecisionShortcut(DecisionShortcutKind.FEED_EDITOR)
    "gap_replacement_candidates" -> DecisionGapSeverity.RECOMMENDED to DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.GENETICS)
    "gap_ram" -> DecisionGapSeverity.REQUIRED to DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.GENETICS)
    "gap_ram_capacity" -> DecisionGapSeverity.RECOMMENDED to DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.GENETICS)
    else -> DecisionGapSeverity.RECOMMENDED to DecisionShortcut(DecisionShortcutKind.MODULE, module = DecisionTarget.FLOCK)
}

// ================= HELPERS =================

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

private fun fmt1(v: Double): String = String.format(Locale.getDefault(), "%.1f", v)
private fun fmt2(v: Double): String = String.format(Locale.getDefault(), "%.2f", v)
private fun fmt3(v: Double): String = String.format(Locale.getDefault(), "%.3f", v)
private fun pct1(v: Double): String = String.format(Locale.getDefault(), "%.1f %%", v)