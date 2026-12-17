package com.ovigest.feature.decision

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.decision.ActionKind
import com.ovigest.core.decision.AnimalClass
import com.ovigest.core.decision.AnimalEvaluation
import com.ovigest.core.decision.DecisionDomain
import com.ovigest.core.decision.DecisionHorizon
import com.ovigest.core.decision.DecisionPriority
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.Recommendation
import java.util.Locale

@Composable
fun DecisionScreen(
    onOpenAnimal: (String) -> Unit,
    onOpenTarget: (DecisionTarget) -> Unit,
    onShortcut: (DecisionShortcut) -> Unit = {},
    viewModel: DecisionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showMethod by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(LocalDecisionShortcut provides onShortcut) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dec_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { showMethod = true }) {
                    Icon(Icons.Filled.Info, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.dec_method_button))
                }
            }
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                listOf(
                    R.string.decplus_tab_program, R.string.dec_tab_actions, R.string.decplus_tab_feed,
                    R.string.dec_tab_ranking, R.string.dec_tab_synthesis,
                ).forEachIndexed { index, res ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(res)) })
                }
            }
            val report = state.report
            when {
                state.loading || report == null -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.dec_loading))
                }
                tab == 0 -> DecisionProgramTab(report, onOpenAnimal, onOpenTarget)
                tab == 1 -> ActionsTab(report, onOpenAnimal, onOpenTarget)
                tab == 2 -> DecisionFeedTab(report, onOpenTarget)
                tab == 3 -> RankingTab(state.search, state.classFilter, report, viewModel::setSearch, viewModel::setClassFilter, onOpenAnimal)
                else -> SynthesisTab(report, onOpenAnimal, onOpenTarget)
            }
        }
        if (showMethod) MethodologyDialog(onDismiss = { showMethod = false })
    }
}

@Composable
private fun ActionsTab(report: DecisionReport, onOpenAnimal: (String) -> Unit, onOpenTarget: (DecisionTarget) -> Unit) {
    val urgent = report.recommendations.count { it.horizon == DecisionHorizon.IMMEDIATE }
    val dataRequests = report.recommendations.filter { it.domain == DecisionDomain.DATA && it.kind != ActionKind.BCS_SCORING_DUE && it.kind != ActionKind.MILK_RECORD_STALE }
    val actions = report.recommendations.filter { it !in dataRequests }
    if (actions.isEmpty() && dataRequests.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.dec_no_actions), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (urgent > 0) item(key = "urgent") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dec_urgent_count, urgent), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        DecisionHorizon.entries.forEach { horizon ->
            val items = actions.filter { it.horizon == horizon }
            if (items.isNotEmpty()) {
                item(key = "h-$horizon") { Text(stringResource(horizon.label()), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
                items(items, key = { it.id }) { rec -> ActionCard(rec, report, onOpenAnimal, onOpenTarget) }
            }
        }
        if (dataRequests.isNotEmpty()) {
            item(key = "data-head") { Text(stringResource(R.string.dec_data_section), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(dataRequests, key = { it.id }) { rec -> ActionCard(rec, report, onOpenAnimal, onOpenTarget) }
        }
        item(key = "disclaimer") { Text(stringResource(R.string.dec_final_decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun ActionCard(rec: Recommendation, report: DecisionReport, onOpenAnimal: (String) -> Unit, onOpenTarget: (DecisionTarget) -> Unit) {
    var expanded by rememberSaveable(rec.id) { mutableStateOf(false) }
    val texts = rec.kind.texts()
    val onShortcut = LocalDecisionShortcut.current
    val shortcuts = remember(rec.id, report.today) { DecisionShortcutMap.forRecommendation(rec, report) }
    ElevatedCard(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (rec.priority == DecisionPriority.CRITICAL || rec.priority == DecisionPriority.HIGH) {
                    Icon(Icons.Filled.Warning, contentDescription = null,
                        tint = if (rec.priority == DecisionPriority.CRITICAL) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(formatted(rec, texts.title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(stringResource(rec.priority.label())) })
                AssistChip(onClick = {}, label = { Text(stringResource(rec.domain.label())) })
                AssistChip(onClick = {}, label = { Text(stringResource(rec.evidence.label())) })
            }
            if (rec.alreadyPlanned) {
                Spacer(Modifier.height(4.dp))
                AssistChip(onClick = { onOpenTarget(DecisionTarget.TASKS) }, label = { Text(stringResource(R.string.decplus_already_planned)) })
            }
            rec.dueDate?.let {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.dec_due, it.toString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (shortcuts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.decs_shortcuts), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                ShortcutChips(shortcuts)
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.dec_why), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                Text(formatted(rec, texts.why), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.dec_benefit), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                Text(formatted(rec, texts.benefit), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.dec_risk), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                Text(formatted(rec, texts.risk), style = MaterialTheme.typography.bodyMedium)
                if (rec.materials.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val materialLabels = rec.materials.map { stringResource(it.label()) }
                    Text(stringResource(R.string.decplus_materials) + " " + materialLabels.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.dec_sources) + " " + rec.sourceIds.mapNotNull { DecisionReferences.resolve(it)?.citation }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onOpenTarget(rec.domain.target()) }) { Text(stringResource(R.string.dec_open_module)) }
                    // « Planifier » préremplit le plan via la clé du catalogue Assistant si connue.
                    val catalogKey = DecisionShortcutMap.catalogKeyFor(rec.kind)
                    TextButton(onClick = {
                        if (catalogKey != null) onShortcut(DecisionShortcut(DecisionShortcutKind.TASK_PLAN, catalogKey = catalogKey))
                        else onOpenTarget(DecisionTarget.TASKS)
                    }) { Text(stringResource(R.string.dec_plan_task)) }
                }
                if (rec.animalIds.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.dec_animals_concerned), style = MaterialTheme.typography.labelLarge)
                    rec.animalIds.take(8).forEach { id ->
                        val e = report.evaluations.firstOrNull { it.animalId == id }
                        TextButton(onClick = { onOpenAnimal(id) }) {
                            Text(e?.code ?: id)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                    if (rec.animalIds.size > 8) Text(stringResource(R.string.dec_more_animals, rec.animalIds.size - 8), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun formatted(rec: Recommendation, res: Int): String {
    val args = listOf(rec.params["count"] ?: "", rec.params["value"] ?: "", rec.params["days"] ?: "", rec.params["label"] ?: "").toTypedArray()
    return stringResource(res, *args)
}

@Composable
private fun RankingTab(search: String, classFilter: AnimalClass?, report: DecisionReport, onSearch: (String) -> Unit, onFilter: (AnimalClass?) -> Unit, onOpenAnimal: (String) -> Unit) {
    val filtered = report.evaluations.filter { e ->
        (classFilter == null || e.classification == classFilter) &&
            (search.isBlank() || e.code.contains(search, true) || e.earTag?.contains(search, true) == true)
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "search") {
            OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                label = { Text(stringResource(R.string.dec_search)) }, singleLine = true)
        }
        item(key = "chips") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimalClass.entries.forEach { cls ->
                    FilterChip(selected = classFilter == cls, onClick = { onFilter(cls) },
                        label = { Text("${stringResource(cls.label())} (${report.evaluations.count { it.classification == cls }})") })
                }
            }
        }
        item(key = "guard") { Text(stringResource(R.string.dec_cull_guard), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(filtered, key = { it.animalId }) { e -> AnimalCard(e, onOpenAnimal) }
    }
}

@Composable
private fun AnimalCard(e: AnimalEvaluation, onOpenAnimal: (String) -> Unit) {
    var expanded by rememberSaveable(e.animalId) { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.code + (e.earTag?.let { " · $it" } ?: ""), style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(e.breedName, e.ageDays?.let { stringResource(R.string.dec_age_days, it) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(e.globalScore?.let { String.format(Locale.getDefault(), "%.0f", it) } ?: "—", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    AssistChip(onClick = {}, label = { Text(stringResource(e.classification.label())) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.dec_coverage, (e.coverage * 100).toInt()), style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { e.coverage.toFloat() }, modifier = Modifier.fillMaxWidth())
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                e.components.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(stringResource(componentLabel(c.key)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(c.score?.let { String.format(Locale.getDefault(), "%.0f/100", it) } ?: stringResource(R.string.dec_missing), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.dec_weight, (c.weight * 100).toInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                e.bcs?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.dec_bcs_value, String.format(Locale.getDefault(), "%.2f", it)), style = MaterialTheme.typography.bodySmall)
                }
                e.milkLitersPerDay?.let {
                    Text(stringResource(R.string.dec_milk_value, String.format(Locale.getDefault(), "%.2f", it)), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.dec_reliability, (e.reliability * 100).toInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                e.inbreedingPercent?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.dec_inbreeding, String.format(Locale.getDefault(), "%.1f", it)), style = MaterialTheme.typography.bodySmall)
                }
                if (e.negativeSignals.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.dec_signals), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                    e.negativeSignals.forEach { Text("• " + stringResource(it.label()), style = MaterialTheme.typography.bodySmall) }
                }
                if (e.flags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { e.flags.take(4).forEach { f -> AssistChip(onClick = {}, label = { Text(stringResource(f.label())) }) } }
                }
                if (e.dataGapKeys.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.dec_gaps), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                    GapRows(e.dataGapKeys, e.animalId)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { onOpenAnimal(e.animalId) }) {
                    Text(stringResource(R.string.dec_open_fiche))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun SynthesisTab(report: DecisionReport, onOpenAnimal: (String) -> Unit, onOpenTarget: (DecisionTarget) -> Unit) {
    val k = report.kpis
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "counts") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.dec_syn_classes), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.dec_syn_counts, k.aliveCount, k.keepCount, k.watchCount, k.cullCount))
                    k.meanCoveragePercent?.let { Text(stringResource(R.string.dec_syn_coverage, String.format(Locale.getDefault(), "%.0f", it)), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item(key = "kpis") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.dec_syn_kpis), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    KpiRow(R.string.dec_kpi_fertility, k.fertilityPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_prolificacy, k.prolificacy?.let { num(it) })
                    KpiRow(R.string.dec_kpi_neonatal, k.neonatalMortalityPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_numerical, k.numericalProductivityPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_weanedkg, k.weanedKgPerEweExposed?.let { num(it) + " kg" })
                    KpiRow(R.string.dec_kpi_margin, k.margin90?.let { num(it) + " " + report.currency })
                    KpiRow(R.string.dec_kpi_feedshare, k.feedSharePercent90?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_commercial, "${k.commercialReady30} / ${k.commercialReady60}")
                }
            }
        }
        item(key = "feedkpi") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.decplus_syn_feed), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    KpiRow(R.string.decplus_kpi_autonomy, k.feedAutonomyDays?.let { String.format(Locale.getDefault(), "%.0f j", it) })
                    KpiRow(R.string.decplus_kpi_feedcost, k.dailyFeedCostProjected?.let { num(it) + " " + report.currency })
                    KpiRow(R.string.decplus_kpi_water, k.waterLitersPerDay?.let { String.format(Locale.getDefault(), "%.0f L", it) })
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { onOpenTarget(DecisionTarget.NUTRITION) }) { Text(stringResource(R.string.decplus_open_nutrition)) }
                }
            }
        }
        item(key = "body") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.dec_syn_body), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    KpiRow(R.string.dec_kpi_bcs, k.meanBcs?.let { String.format(Locale.getDefault(), "%.2f", it) })
                    KpiRow(R.string.dec_kpi_thin, k.thinPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_milk, k.milkAvgLitersPerDay?.let { num(it) + " L" })
                }
            }
        }
        item(key = "genetics") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.dec_syn_genetics), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    KpiRow(R.string.dec_kpi_inbreeding, k.meanInbreedingPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_pedigree, k.pedigreeCompletenessPercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_aged, k.agedEwePercent?.let { pct(it) })
                    KpiRow(R.string.dec_kpi_trend, trendLabel(k.youngMeanScore, k.adultMeanScore))
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { onOpenTarget(DecisionTarget.GENETICS) }) { Text(stringResource(R.string.dec_open_genetics)) }
                }
            }
        }
        val opportunities = report.recommendations.filter {
            it.horizon == DecisionHorizon.LONG_TERM || it.kind == ActionKind.COMMERCIAL_READY || it.kind == ActionKind.STOCK_OVERSTOCK
        }.take(5)
        if (opportunities.isNotEmpty()) {
            item(key = "opportunities") { Text(stringResource(R.string.decplus_syn_opportunities), style = MaterialTheme.typography.titleSmall) }
            items(opportunities, key = { "op-" + it.id }) { rec ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(formatted(rec, rec.kind.texts().title), style = MaterialTheme.typography.bodyMedium)
                        ShortcutChips(DecisionShortcutMap.forRecommendation(rec, report))
                        TextButton(onClick = { onOpenTarget(rec.domain.target()) }) { Text(stringResource(R.string.dec_open_module)) }
                    }
                }
            }
        }
        item(key = "top") { Text(stringResource(R.string.dec_syn_top), style = MaterialTheme.typography.titleSmall) }
        val top = report.evaluations.filter { it.classification == AnimalClass.KEEP }.take(5)
        items(top, key = { "top-" + it.animalId }) { e ->
            ElevatedCard(Modifier.fillMaxWidth().clickable { onOpenAnimal(e.animalId) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.code, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(e.globalScore?.let { String.format(Locale.getDefault(), "%.0f/100", it) } ?: "—", color = MaterialTheme.colorScheme.primary)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
        if (report.herdGapKeys.isNotEmpty()) {
            item(key = "herdgaps") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.dec_syn_gaps), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        GapRows(report.herdGapKeys, animalId = null, report = report)
                    }
                }
            }
        }
        item(key = "advice") { TextButton(onClick = { onOpenTarget(DecisionTarget.ADVICE) }) { Text(stringResource(R.string.dec_open_advice)) } }
        item(key = "disclaimer2") { Text(stringResource(R.string.dec_final_decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun trendLabel(young: Double?, adult: Double?): String {
    if (young == null || adult == null) return stringResource(R.string.dec_missing)
    val delta = young - adult
    return String.format(Locale.getDefault(), "%+.1f", delta)
}

@Composable
internal fun KpiRow(labelRes: Int, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(stringResource(labelRes), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value ?: stringResource(R.string.dec_missing), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun pct(v: Double): String = String.format(Locale.getDefault(), "%.1f %%", v)
private fun num(v: Double): String = String.format(Locale.getDefault(), "%.2f", v)

@Composable
private fun MethodologyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dec_close)) } },
        title = { Text(stringResource(R.string.dec_method_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.dec_method_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.decs_method_scoring), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.decplus_method_feed), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.decplus_method_program), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.dec_sources), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                DecisionReferences.all().forEach { Text("• " + it.citation, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.dec_final_decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}