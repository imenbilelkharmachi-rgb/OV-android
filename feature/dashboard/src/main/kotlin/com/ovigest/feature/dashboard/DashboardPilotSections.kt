package com.ovigest.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.zootech.AgendaItem
import com.ovigest.core.zootech.AgendaKind
import com.ovigest.core.zootech.DashboardInsight
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.InsightDomain
import com.ovigest.core.zootech.InsightKind
import com.ovigest.core.zootech.InsightSeverity
import com.ovigest.core.zootech.StockForecast
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * LOT 3 — Onglet Pilotage : état de l'exploitation, alertes intelligentes + recommandations,
 * agenda des tâches prioritaires, prévisions (stocks, agnelages, pipeline commercial).
 * Tout est calculé depuis les données réelles ; les prévisions portent le badge « Estimé ».
 *
 * CORRECTIF K2 (InsightCard) : `insight.value` et `insight.threshold` sont des propriétés
 * publiques de core:zootech (AUTRE module). Kotlin 2 (K2) refuse leur smart cast après
 * test de nullité (« public API property declared in different module »). Les deux
 * valeurs sont capturées dans des val LOCALES stables avant le test : smart cast légal,
 * comportement et rendu STRICTEMENT identiques (mêmes conditions, mêmes formats).
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.pilotItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
) {
    val report = state.intelligence ?: return
    val today = state.today ?: return

    item(key = "pilot-status") {
        val counts = InsightSeverity.entries.associateWith { s -> report.insights.count { it.severity == s } }
        Box(
            Modifier.animateItem().fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ),
                )
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.dashboard_pilot_status_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (report.insights.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = severityColor(InsightSeverity.OPPORTUNITY), modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.dashboard_pilot_all_clear), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(stringResource(R.string.dashboard_pilot_all_clear_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Text(
                        stringResource(
                            R.string.dashboard_alerts_summary,
                            counts[InsightSeverity.CRITICAL] ?: 0,
                            counts[InsightSeverity.WARNING] ?: 0,
                            (counts[InsightSeverity.INFO] ?: 0) + (counts[InsightSeverity.OPPORTUNITY] ?: 0),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InsightSeverity.entries.forEach { s ->
                            Surface(shape = CircleShape, color = severityColor(s).copy(alpha = 0.16f)) {
                                Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(severityColor(s)))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${counts[s] ?: 0} " + stringResource(severityLabel(s)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = severityColor(s),
                                    )
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MiniStat(stringResource(R.string.dashboard_kpi_alive), Formatters.number((state.structure?.alive ?: 0).toDouble(), locale, 0))
                    MiniStat(stringResource(R.string.dashboard_repro_gestant), Formatters.number(state.pregnantCount.toDouble(), locale, 0))
                    MiniStat(stringResource(DesignR.string.upcoming_title), Formatters.number(state.upcomingCount.toDouble(), locale, 0))
                }
            }
        }
    }

    item(key = "pilot-alerts") {
        SectionCard(
            stringResource(R.string.dashboard_pilot_alerts),
            "pilot-alerts" in collapsed, { onToggle("pilot-alerts") },
            Modifier.animateItem(),
            stringResource(R.string.dashboard_hint_tap),
        ) {
            var severityFilter by rememberSaveable { mutableStateOf<String?>(null) }
            val active = severityFilter?.let(InsightSeverity::valueOf)
            val shown = report.insights.filter { active == null || it.severity == active }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(active == null, { severityFilter = null }, { Text(stringResource(DesignR.string.all)) })
                InsightSeverity.entries.forEach { s ->
                    val n = report.insights.count { it.severity == s }
                    if (n > 0) {
                        FilterChip(active == s, { severityFilter = if (active == s) null else s.name }, {
                            Text("${stringResource(severityLabel(s))} ($n)", color = severityColor(s))
                        })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_pilot_all_clear))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shown.forEach { insight ->
                        InsightCard(insight, state, locale, onOpenAnimal, onOpenDomain)
                    }
                }
            }
        }
    }

    item(key = "pilot-agenda") {
        SectionCard(
            stringResource(R.string.dashboard_pilot_agenda),
            "pilot-agenda" in collapsed, { onToggle("pilot-agenda") },
            Modifier.animateItem(),
        ) {
            if (report.agenda.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                val groups = listOf(
                    stringResource(R.string.dashboard_overdue) to report.agenda.filter { it.date.isBefore(today) },
                    stringResource(R.string.dashboard_today) to report.agenda.filter { it.date == today },
                    stringResource(R.string.dashboard_next_7) to report.agenda.filter { it.date.isAfter(today) && !it.date.isAfter(today.plusDays(7)) },
                    stringResource(R.string.dashboard_next_30) to report.agenda.filter { it.date.isAfter(today.plusDays(7)) && !it.date.isAfter(today.plusDays(30)) },
                    stringResource(R.string.dashboard_later) to report.agenda.filter { it.date.isAfter(today.plusDays(30)) },
                )
                var shown = 0
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    groups.forEach { (title, items) ->
                        if (items.isNotEmpty()) {
                            Text(
                                "$title (${items.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (title == stringResource(R.string.dashboard_overdue)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            items.take(10).forEach { item ->
                                shown++
                                AgendaRow(item, state, today, locale, onOpenAnimal, onOpenDomain)
                            }
                        }
                    }
                    if (report.agenda.size > shown) {
                        Text(
                            stringResource(R.string.dashboard_more_items, report.agenda.size - shown),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    item(key = "pilot-kindlings") {
        SectionCard(
            stringResource(R.string.dashboard_pilot_kindlings_horizon),
            "pilot-kindlings" in collapsed, { onToggle("pilot-kindlings") },
            Modifier.animateItem(),
        ) {
            val kindlings = report.agenda.filter { it.kind == AgendaKind.KINDLING && !it.date.isBefore(today) }
            val points = listOf(
                TrendPoint(stringResource(R.string.dashboard_horizon_14), stringResource(R.string.dashboard_horizon_14), kindlings.count { !it.date.isAfter(today.plusDays(14)) }.toDouble()),
                TrendPoint(stringResource(R.string.dashboard_horizon_30), stringResource(R.string.dashboard_horizon_30), kindlings.count { it.date.isAfter(today.plusDays(14)) && !it.date.isAfter(today.plusDays(30)) }.toDouble()),
                TrendPoint(stringResource(R.string.dashboard_horizon_60), stringResource(R.string.dashboard_horizon_60), kindlings.count { it.date.isAfter(today.plusDays(30)) }.toDouble()),
            )
            TrendColumnChart(points, domainColor(DashboardDomain.REPRODUCTION), { Formatters.number(it, locale, 0) }, stringResource(R.string.dashboard_hint_month))
            state.upcomingNext?.let {
                Text(
                    stringResource(R.string.dashboard_next_kindling, Formatters.date(it, locale)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    item(key = "pilot-stock") {
        SectionCard(
            stringResource(R.string.dashboard_pilot_stock_cover),
            "pilot-stock" in collapsed, { onToggle("pilot-stock") },
            Modifier.animateItem(),
            stringResource(DesignR.string.estimated_badge),
        ) {
            if (report.stockForecasts.isEmpty()) {
                EmptyText(stringResource(DesignR.string.stock_empty))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    report.stockForecasts.forEach { forecast ->
                        StockForecastRow(forecast, state, locale) { onOpenDomain(DashboardDomain.NUTRITION) }
                    }
                }
            }
        }
    }

    item(key = "pilot-commercial") {
        SectionCard(
            stringResource(R.string.dashboard_pilot_commercial),
            "pilot-commercial" in collapsed, { onToggle("pilot-commercial") },
            Modifier.animateItem(),
            stringResource(R.string.dashboard_commercial_target, Formatters.number(DashboardIntelligence.COMMERCIAL_TARGET_KG, locale, 0)) +
                    " · " + stringResource(DesignR.string.estimated_badge),
        ) {
            val p = report.commercial
            if (p.items.isEmpty()) {
                EmptyText(stringResource(DesignR.string.growth_curve_hint))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = {}, label = { Text("${stringResource(R.string.dashboard_ready_30)} : ${p.ready30}", color = severityColor(InsightSeverity.OPPORTUNITY)) })
                    AssistChip(onClick = {}, label = { Text("${stringResource(R.string.dashboard_ready_60)} : ${p.ready60}") })
                }
                Spacer(Modifier.height(8.dp))
                val top = p.items.take(5)
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.col_animal) to 150.dp,
                        stringResource(DesignR.string.col_date) to 130.dp,
                        stringResource(R.string.dashboard_days_short) to 60.dp,
                    ),
                    rows = top.mapIndexed { index, item ->
                        TableBodyRow(
                            cells = listOf(
                                state.codes[item.animalId] ?: item.animalId.take(8),
                                Formatters.date(item.date, locale),
                                ChronoUnit.DAYS.between(today, item.date).coerceAtLeast(0).toString(),
                            ),
                            tint = if (!item.date.isAfter(today.plusDays(30))) MaterialTheme.colorScheme.secondaryContainer else null,
                            onClick = { onOpenAnimal(top[index].animalId) },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun severityLabel(severity: InsightSeverity): Int = when (severity) {
    InsightSeverity.CRITICAL -> R.string.dashboard_severity_critical
    InsightSeverity.WARNING -> R.string.dashboard_severity_warning
    InsightSeverity.INFO -> R.string.dashboard_severity_info
    InsightSeverity.OPPORTUNITY -> R.string.dashboard_severity_opportunity
}

private fun insightDomainTarget(domain: InsightDomain): DashboardDomain = when (domain) {
    InsightDomain.HEALTH -> DashboardDomain.HEALTH
    InsightDomain.REPRODUCTION -> DashboardDomain.REPRODUCTION
    InsightDomain.NUTRITION -> DashboardDomain.NUTRITION
    InsightDomain.GROWTH -> DashboardDomain.GROWTH
    InsightDomain.ECONOMICS -> DashboardDomain.ECONOMICS
    InsightDomain.DATA -> DashboardDomain.FLOCK
}

@Composable
private fun InsightCard(
    insight: DashboardInsight,
    state: DashboardUiState,
    locale: Locale,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
) {
    var expanded by rememberSaveable(insight.id) { mutableStateOf(false) }
    val color = severityColor(insight.severity)
    val pct = insight.value?.let { Formatters.number(it, locale, 1) }
    val days = insight.value?.toInt()?.toString()
    val title = when (insight.kind) {
        InsightKind.NEONATAL_HIGH -> stringResource(R.string.insight_neonatal_title, pct ?: "—")
        InsightKind.MARGIN_NEGATIVE -> stringResource(R.string.insight_margin_title)
        InsightKind.FEED_SHARE_HIGH -> stringResource(R.string.insight_feedshare_title, pct ?: "—")
        InsightKind.STOCK_LOW -> stringResource(R.string.insight_stocklow_title, insight.count)
        InsightKind.STOCK_RUNOUT -> stringResource(R.string.insight_runout_title, days ?: "—")
        InsightKind.VACCINE_OVERDUE -> stringResource(R.string.insight_vaccine_title, insight.count)
        InsightKind.KINDLING_SOON -> stringResource(R.string.insight_kindling_title, insight.count)
        InsightKind.WITHDRAWAL_ACTIVE -> stringResource(R.string.insight_withdrawal_title, insight.count)
        InsightKind.QUARANTINE_OVERDUE -> stringResource(R.string.insight_quarantine_title, insight.count)
        InsightKind.WEIGHT_LOSS -> stringResource(R.string.insight_weightloss_title, insight.count)
        InsightKind.WEIGHING_STALE -> stringResource(R.string.insight_stale_title, insight.count)
        InsightKind.FERTILITY_LOW -> stringResource(R.string.insight_fertility_title, pct ?: "—")
        InsightKind.BIRTH_FUTURE -> stringResource(R.string.insight_birthfuture_title, insight.count)
        InsightKind.DEATH_BEFORE_BIRTH -> stringResource(R.string.insight_deathbefore_title, insight.count)
        InsightKind.COMMERCIAL_READY -> stringResource(R.string.insight_commercial_title, insight.count)
    }
    val reco = stringResource(
        when (insight.kind) {
            InsightKind.NEONATAL_HIGH -> R.string.insight_neonatal_reco
            InsightKind.MARGIN_NEGATIVE -> R.string.insight_margin_reco
            InsightKind.FEED_SHARE_HIGH -> R.string.insight_feedshare_reco
            InsightKind.STOCK_LOW -> R.string.insight_stocklow_reco
            InsightKind.STOCK_RUNOUT -> R.string.insight_runout_reco
            InsightKind.VACCINE_OVERDUE -> R.string.insight_vaccine_reco
            InsightKind.KINDLING_SOON -> R.string.insight_kindling_reco
            InsightKind.WITHDRAWAL_ACTIVE -> R.string.insight_withdrawal_reco
            InsightKind.QUARANTINE_OVERDUE -> R.string.insight_quarantine_reco
            InsightKind.WEIGHT_LOSS -> R.string.insight_weightloss_reco
            InsightKind.WEIGHING_STALE -> R.string.insight_stale_reco
            InsightKind.FERTILITY_LOW -> R.string.insight_fertility_reco
            InsightKind.BIRTH_FUTURE -> R.string.insight_birthfuture_reco
            InsightKind.DEATH_BEFORE_BIRTH -> R.string.insight_deathbefore_reco
            InsightKind.COMMERCIAL_READY -> R.string.insight_commercial_reco
        },
    )
    val subjectName = insight.subjectId?.let { id ->
        if (insight.kind == InsightKind.STOCK_RUNOUT) state.feedNames[state.stockFeedIds[id]]
        else state.codes[id]
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column {
            Surface(onClick = { expanded = !expanded }, color = Color.Transparent) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(40.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(10.dp))
                    Icon(insightIcon(insight.domain), null, tint = color, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                stringResource(severityLabel(insight.severity)),
                                subjectName,
                                if (insight.count > 0 && insight.kind != InsightKind.STOCK_RUNOUT) stringResource(R.string.dashboard_affected, insight.count) else null,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = title, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // CORRECTIF K2 — `insight.value` / `insight.threshold` sont des propriétés
                    // publiques d'un AUTRE module (core:zootech) : Kotlin 2 interdit leur
                    // smart cast après test de nullité (« public API property declared in
                    // different module », lignes 422/423 d'origine). Capture dans des val
                    // LOCALES stables : le smart cast redevient légal. Même condition
                    // d'affichage, mêmes valeurs formatées — aucune régression.
                    val value = insight.value
                    val threshold = insight.threshold
                    if (value != null && threshold != null) {
                        Text(
                            stringResource(
                                R.string.dashboard_value_vs_threshold,
                                Formatters.number(value, locale, 1),
                                Formatters.number(threshold, locale, 1),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.adviceEnabled) {
                        Text(
                            stringResource(R.string.dashboard_recommendation) + " : " + reco,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onOpenDomain(insightDomainTarget(insight.domain)) }) {
                            Text(stringResource(R.string.dashboard_action_open))
                        }
                        val subjectId = insight.subjectId
                        if (subjectId != null && insight.kind != InsightKind.STOCK_RUNOUT && state.codes[subjectId] != null) {
                            TextButton(onClick = { onOpenAnimal(subjectId) }) { Text(state.codes[subjectId] ?: "") }
                        }
                    }
                }
            }
        }
    }
}

private fun agendaLabel(kind: AgendaKind): Int = when (kind) {
    AgendaKind.KINDLING -> R.string.agenda_kindling
    AgendaKind.BOOSTER -> R.string.agenda_booster
    AgendaKind.QUARANTINE_END -> R.string.agenda_quarantine
    AgendaKind.WITHDRAWAL_MEAT -> R.string.agenda_withdrawal_meat
    AgendaKind.WITHDRAWAL_MILK -> R.string.agenda_withdrawal_milk
    AgendaKind.STOCK_RUNOUT -> R.string.agenda_runout
    AgendaKind.COMMERCIAL -> R.string.agenda_commercial
}

private fun agendaTarget(kind: AgendaKind): DashboardDomain = when (kind) {
    AgendaKind.KINDLING -> DashboardDomain.REPRODUCTION
    AgendaKind.BOOSTER, AgendaKind.QUARANTINE_END, AgendaKind.WITHDRAWAL_MEAT, AgendaKind.WITHDRAWAL_MILK -> DashboardDomain.HEALTH
    AgendaKind.STOCK_RUNOUT -> DashboardDomain.NUTRITION
    AgendaKind.COMMERCIAL -> DashboardDomain.GROWTH
}

@Composable
private fun AgendaRow(
    item: AgendaItem,
    state: DashboardUiState,
    today: LocalDate,
    locale: Locale,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
) {
    val daysLeft = ChronoUnit.DAYS.between(today, item.date)
    val overdue = daysLeft < 0
    val subject = item.subjectId?.let { id ->
        if (item.kind == AgendaKind.STOCK_RUNOUT) state.feedNames[state.stockFeedIds[id]] else state.codes[id]
    }
    Surface(
        onClick = {
            val id = item.subjectId
            if (id != null && item.kind != AgendaKind.STOCK_RUNOUT && state.codes[id] != null) onOpenAnimal(id)
            else onOpenDomain(agendaTarget(item.kind))
        },
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.width(48.dp).clip(MaterialTheme.shapes.small)
                    .background(if (overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    item.date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    item.date.month.getDisplayName(TextStyle.SHORT, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(agendaLabel(item.kind)) + (subject?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Formatters.date(item.date, locale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                when {
                    overdue -> stringResource(R.string.dashboard_overdue)
                    daysLeft == 0L -> stringResource(R.string.dashboard_today)
                    else -> "+$daysLeft " + stringResource(R.string.dashboard_days_short)
                },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun StockForecastRow(forecast: StockForecast, state: DashboardUiState, locale: Locale, onOpen: () -> Unit) {
    val days = forecast.daysOfCover
    val color = when {
        days == null -> MaterialTheme.colorScheme.outline
        days <= DashboardIntelligence.RUNOUT_CRITICAL_DAYS -> severityColor(InsightSeverity.CRITICAL)
        days <= DashboardIntelligence.RUNOUT_WARN_DAYS -> severityColor(InsightSeverity.WARNING)
        else -> severityColor(InsightSeverity.OPPORTUNITY)
    }
    val fraction by animateFloatAsState(
        targetValue = days?.let { (it / 30.0).coerceIn(0.0, 1.0).toFloat() } ?: 0f,
        animationSpec = tween(650), label = "cover-${forecast.stockId}",
    )
    val name = state.feedNames[state.stockFeedIds[forecast.stockId]] ?: "—"
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.small, color = Color.Transparent) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    Formatters.number(forecast.quantityKg, locale, 1) + " kg",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    days?.let { stringResource(R.string.dashboard_days_cover, Formatters.number(it, locale, 0)) }
                        ?: stringResource(R.string.dashboard_no_consumption),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = color,
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(color))
            }
            forecast.runOutDate?.let {
                Text(
                    stringResource(R.string.dashboard_runout_date, Formatters.date(it, locale)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}