package com.ovigest.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.healthRecordTypeLabel
import com.ovigest.core.designsystem.component.transactionCategoryLabel
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.MonthlyPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * LOT 2 — Sections par domaine du tableau de bord : reproduction, santé, croissance,
 * alimentation, économie & production. Composants partagés : tableau de synthèse
 * scrollable et badge de comparaison périodique.
 *
 * CORRECTIFS INTÉGRÉS :
 * 1. `when (domain)` EXHAUSTIF : l'enum a gagné PILOT au LOT 3. PILOT est rendu par
 *    pilotItems() et FLOCK par DashboardScreen ; ce fichier ne traite que les 5 domaines
 *    à statistiques (branche groupée -> Unit).
 * 2. Import `com.ovigest.core.zootech.valueOrNull` (extension top-level du moteur).
 * 3. Suppression de la ressource inexistante `dashboard_farm_level_placeholder` :
 *    le KPI « délais d'attente » utilise DesignR.string.report_active_withdrawals.
 * 4. Seuil de mortalité néonatale centralisé (DashboardIntelligence.NEONATAL_WARN_PCT).
 * 5. Delta nul → « 0,0 % vs préc. » sans flèche (couleur neutre).
 *
 * API publique inchangée : dashboardDomainItems, DashboardTable, TableBodyRow, DeltaBadge.
 * Toutes les valeurs proviennent de l'état réactif du ViewModel (données réelles uniquement) ;
 * un pourcentage non calculable reste « — », jamais un zéro inventé.
 */
internal fun LazyListScope.dashboardDomainItems(
    domain: DashboardDomain,
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    when (domain) {
        // PILOT (Lot 3) et FLOCK (Lot 1) sont rendus ailleurs par DashboardScreen.
        DashboardDomain.PILOT, DashboardDomain.FLOCK -> Unit
        DashboardDomain.REPRODUCTION -> reproductionItems(state, collapsed, onToggle, locale)
        DashboardDomain.HEALTH -> healthItems(state, collapsed, onToggle, locale)
        DashboardDomain.GROWTH -> growthItems(state, collapsed, onToggle, locale)
        DashboardDomain.NUTRITION -> nutritionItems(state, collapsed, onToggle, locale)
        DashboardDomain.ECONOMICS -> economicsItems(state, collapsed, onToggle, locale)
    }
}

// ==================== Helpers partagés ====================

private fun count(value: Int, locale: Locale): String = Formatters.number(value.toDouble(), locale, 0)

private fun pct(value: Double?, locale: Locale): String =
    value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"

/** Rappel de la période active (les KPI de flux portent sur cette plage). */
@Composable
private fun PeriodCaption(state: DashboardUiState, locale: Locale) {
    val period = state.period ?: return
    Text(
        stringResource(
            R.string.dashboard_period_caption,
            Formatters.date(period.from, locale),
            Formatters.date(period.to, locale),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/** Série mensuelle → points de tendance : axe court, légende complète au tap. */
private fun monthPoints(series: List<MonthlyPoint>, locale: Locale): List<TrendPoint> = series.map { point ->
    TrendPoint(
        label = point.month.month.getDisplayName(TextStyle.NARROW, locale),
        fullLabel = point.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + point.month.year,
        value = point.value,
    )
}

/**
 * Badge de comparaison périodique. Le % n'est calculé que sur une base STRICTEMENT positive ;
 * base nulle avec activité → « nouveau » ; sinon « — ». La couleur traduit le sens métier
 * (hausse des dépenses = défavorable, hausse des recettes = favorable).
 */
@Composable
internal fun DeltaBadge(delta: DeltaSpec) {
    val locale = Locale.getDefault()
    val change = DashboardDomainMetrics.deltaPercent(delta.current, delta.previous).valueOrNull()
    val (text, color) = when {
        delta.previous <= 0.0 && delta.current > 0.0 ->
            stringResource(R.string.dashboard_delta_new) to MaterialTheme.colorScheme.tertiary

        change == null ->
            ("— " + stringResource(R.string.dashboard_vs_prev)) to MaterialTheme.colorScheme.onSurfaceVariant

        else -> {
            val arrow = when {
                change > 0.0 -> "↑ +"
                change < 0.0 -> "↓ −"
                else -> ""
            }
            val tint = when {
                change == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
                (change >= 0.0) == delta.higherIsBetter -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.error
            }
            (arrow + Formatters.number(abs(change), locale, 1) + " % " + stringResource(R.string.dashboard_vs_prev)) to tint
        }
    }
    Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
}

/** Ligne de tableau : teinte optionnelle (stock bas, GMQ négatif), clic optionnel. */
internal data class TableBodyRow(
    val cells: List<String>,
    val tint: Color? = null,
    val onClick: (() -> Unit)? = null,
)

/**
 * Tableau de synthèse à défilement horizontal. Largeur minimale = somme des colonnes :
 * aucune troncature sur petit écran, aucun `weight()` sous contrainte infinie.
 * Première colonne alignée au début, suivantes à la fin (nombres) — miroir automatique en RTL.
 * Les lignes sans action sont NON cliquables (pas de retour tactile trompeur).
 */
@Composable
internal fun DashboardTable(
    headers: List<Pair<String, Dp>>,
    rows: List<TableBodyRow>,
    modifier: Modifier = Modifier,
) {
    val minWidth = headers.fold(0.dp) { acc, header -> acc + header.second } + 16.dp
    Column(modifier.horizontalScroll(rememberScrollState())) {
        Row(
            Modifier.widthIn(min = minWidth)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            headers.forEachIndexed { index, (label, width) ->
                Text(
                    label,
                    Modifier.width(width),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                )
            }
        }
        rows.forEach { row ->
            Surface(
                onClick = { row.onClick?.invoke() },
                enabled = row.onClick != null,
                color = row.tint ?: Color.Transparent,
                shape = MaterialTheme.shapes.small,
            ) {
                Row(
                    Modifier.widthIn(min = minWidth).padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.cells.forEachIndexed { index, cell ->
                        Text(
                            cell,
                            Modifier.width(headers.getOrNull(index)?.second ?: 80.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

// ==================== Reproduction ====================

private fun LazyListScope.reproductionItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    val repro = state.repro ?: return
    val previous = state.reproPrev
    item(key = "repro-kpis") {
        Column(Modifier.animateItem()) {
            PeriodCaption(state, locale)
            val accent = domainColor(DashboardDomain.REPRODUCTION)
            val neonatalAlert = (repro.neonatalMortalityPercent ?: 0.0) > DashboardIntelligence.NEONATAL_WARN_PCT
            KpiGridOf(
                listOf(
                    KpiSpec(
                        key = "r-gest",
                        label = stringResource(R.string.dashboard_repro_gestant),
                        value = count(state.pregnantCount, locale),
                        sub = stringResource(DesignR.string.status_alive),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "r-upcoming",
                        label = stringResource(DesignR.string.upcoming_title),
                        value = count(state.upcomingCount, locale),
                        sub = state.upcomingNext?.let { Formatters.date(it, locale) } ?: "—",
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "r-kindlings",
                        label = stringResource(R.string.dashboard_repro_kindlings),
                        value = count(repro.kindlingCount, locale),
                        sub = stringResource(DesignR.string.report_births_period),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(repro.kindlingCount.toDouble(), it.kindlingCount.toDouble(), higherIsBetter = true)
                        },
                    ),
                    KpiSpec(
                        key = "r-born",
                        label = stringResource(R.string.dashboard_repro_births),
                        value = count(repro.bornAlive, locale),
                        sub = "+${repro.stillborn} " + stringResource(DesignR.string.kindling_stillborn),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(repro.bornAlive.toDouble(), it.bornAlive.toDouble(), higherIsBetter = true)
                        },
                    ),
                    KpiSpec(
                        key = "r-fertility",
                        label = stringResource(DesignR.string.report_fertility),
                        value = pct(repro.fertilityPercent, locale),
                        sub = "${repro.lambedEwes} / ${repro.exposedEwes}",
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "r-prolificacy",
                        label = stringResource(DesignR.string.report_prolificacy),
                        value = repro.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
                        sub = "${repro.bornAlive} / ${repro.lambedEwes}",
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "r-weaned",
                        label = stringResource(R.string.dashboard_repro_weaned),
                        value = count(repro.weanedCount, locale),
                        sub = stringResource(DesignR.string.stage_weaning),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "r-neonatal",
                        label = stringResource(R.string.dashboard_repro_neonatal),
                        value = pct(repro.neonatalMortalityPercent, locale),
                        sub = "${repro.neonatalDeaths} / ${repro.bornAlive}",
                        accent = if (neonatalAlert) MaterialTheme.colorScheme.error else accent,
                    ),
                    KpiSpec(
                        key = "r-productivity",
                        label = stringResource(R.string.dashboard_repro_productivity),
                        value = pct(repro.numericalProductivityPercent, locale),
                        sub = "${repro.weanedCount} / ${repro.exposedEwes}",
                        accent = accent,
                    ),
                ),
            )
        }
    }
    item(key = "repro-births-chart") {
        SectionCard(
            stringResource(R.string.dashboard_repro_births_chart),
            "repro-births-chart" in collapsed,
            { onToggle("repro-births-chart") },
            Modifier.animateItem(),
            stringResource(R.string.dashboard_repro_fertility_hint),
        ) {
            if (state.birthsSeries.all { it.value <= 0.0 }) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                TrendColumnChart(
                    monthPoints(state.birthsSeries, locale),
                    domainColor(DashboardDomain.REPRODUCTION),
                    { Formatters.number(it, locale, 0) },
                    stringResource(R.string.dashboard_hint_month),
                )
            }
        }
    }
}

// ==================== Santé ====================

private fun LazyListScope.healthItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    val health = state.health ?: return
    val previous = state.healthPrev
    item(key = "health-kpis") {
        Column(Modifier.animateItem()) {
            PeriodCaption(state, locale)
            val accent = domainColor(DashboardDomain.HEALTH)
            KpiGridOf(
                listOf(
                    KpiSpec(
                        key = "h-treatments",
                        label = stringResource(DesignR.string.treatments),
                        value = count(health.treatmentCount, locale),
                        sub = stringResource(DesignR.string.report_treatments_period),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(health.treatmentCount.toDouble(), it.treatmentCount.toDouble(), higherIsBetter = false)
                        },
                    ),
                    KpiSpec(
                        key = "h-records",
                        label = stringResource(DesignR.string.health_records),
                        value = count(health.recordCount, locale),
                        sub = stringResource(DesignR.string.report_records_period),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "h-coprology",
                        label = stringResource(DesignR.string.health_tab_coprology),
                        value = count(health.coprologyCount, locale),
                        sub = stringResource(DesignR.string.report_coprology_period),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "h-vaccinations",
                        label = stringResource(DesignR.string.health_tab_vaccines),
                        value = count(health.vaccinationCount, locale),
                        sub = stringResource(DesignR.string.period),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(health.vaccinationCount.toDouble(), it.vaccinationCount.toDouble(), higherIsBetter = true)
                        },
                    ),
                    KpiSpec(
                        key = "h-withdrawals",
                        label = stringResource(DesignR.string.withdrawal_active_title),
                        value = count(state.withdrawalsCount, locale),
                        sub = stringResource(DesignR.string.report_active_withdrawals),
                        accent = if (state.withdrawalsCount > 0) MaterialTheme.colorScheme.error else accent,
                    ),
                    KpiSpec(
                        key = "h-quarantines",
                        label = stringResource(DesignR.string.report_active_quarantines),
                        value = count(state.quarantinesCount, locale),
                        sub = stringResource(DesignR.string.quarantine_active),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "h-boosters",
                        label = stringResource(DesignR.string.vaccination_due_title),
                        value = count(state.vaccinesDueCount, locale),
                        sub = stringResource(DesignR.string.vaccination_next_due),
                        accent = if (state.vaccinesDueCount > 0) MaterialTheme.colorScheme.tertiary else accent,
                    ),
                ),
            )
        }
    }
    item(key = "health-types") {
        SectionCard(
            stringResource(R.string.dashboard_health_types_chart),
            "health-types" in collapsed,
            { onToggle("health-types") },
            Modifier.animateItem(),
        ) {
            if (health.recordsByType.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.record_type) to 220.dp,
                        stringResource(DesignR.string.col_count) to 90.dp,
                    ),
                    rows = health.recordsByType.entries
                        .sortedByDescending { it.value }
                        .map { (type, n) ->
                            TableBodyRow(
                                cells = listOf(stringResource(healthRecordTypeLabel(type)), count(n, locale)),
                            )
                        },
                )
            }
        }
    }
    item(key = "health-medications") {
        SectionCard(
            stringResource(R.string.dashboard_health_meds_table),
            "health-medications" in collapsed,
            { onToggle("health-medications") },
            Modifier.animateItem(),
        ) {
            if (health.topMedications.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.treatment_name) to 220.dp,
                        stringResource(DesignR.string.col_count) to 90.dp,
                    ),
                    rows = health.topMedications.map { medication ->
                        TableBodyRow(cells = listOf(medication.name, count(medication.count, locale)))
                    },
                )
            }
        }
    }
    item(key = "health-trend") {
        SectionCard(
            stringResource(R.string.dashboard_health_trend_chart),
            "health-trend" in collapsed,
            { onToggle("health-trend") },
            Modifier.animateItem(),
        ) {
            if (state.treatmentsSeries.all { it.value <= 0.0 }) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                TrendColumnChart(
                    monthPoints(state.treatmentsSeries, locale),
                    domainColor(DashboardDomain.HEALTH),
                    { Formatters.number(it, locale, 0) },
                    stringResource(R.string.dashboard_hint_month),
                )
            }
        }
    }
}

// ==================== Croissance ====================

private fun LazyListScope.growthItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    val growth = state.growth ?: return
    val previous = state.growthPrev
    item(key = "growth-kpis") {
        Column(Modifier.animateItem()) {
            PeriodCaption(state, locale)
            val accent = domainColor(DashboardDomain.GROWTH)
            KpiGridOf(
                listOf(
                    KpiSpec(
                        key = "g-weighings",
                        label = stringResource(R.string.dashboard_growth_weighings),
                        value = count(growth.weighingCount, locale),
                        sub = stringResource(DesignR.string.period),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(growth.weighingCount.toDouble(), it.weighingCount.toDouble(), higherIsBetter = true)
                        },
                    ),
                    KpiSpec(
                        key = "g-adg",
                        label = stringResource(R.string.dashboard_growth_gmq),
                        value = growth.meanGmqKgPerDay?.let { Formatters.number(it, locale, 3) + " kg/j" } ?: "—",
                        sub = stringResource(R.string.dashboard_growth_sample, growth.gmqSample),
                        accent = if ((growth.meanGmqKgPerDay ?: 0.0) < 0.0) MaterialTheme.colorScheme.error else accent,
                    ),
                    KpiSpec(
                        key = "g-weight",
                        label = stringResource(R.string.dashboard_growth_weight),
                        value = growth.meanLatestWeightKg?.let { Formatters.number(it, locale, 1) + " kg" } ?: "—",
                        sub = stringResource(R.string.dashboard_growth_sample, growth.latestSample),
                        accent = accent,
                    ),
                ),
            )
        }
    }
    item(key = "growth-best") {
        SectionCard(
            stringResource(R.string.dashboard_growth_best),
            "growth-best" in collapsed,
            { onToggle("growth-best") },
            Modifier.animateItem(),
        ) {
            if (growth.best.isEmpty()) {
                EmptyText(stringResource(DesignR.string.growth_curve_hint))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.col_animal) to 180.dp,
                        stringResource(R.string.dashboard_growth_gmq) to 130.dp,
                    ),
                    rows = growth.best.map { row ->
                        TableBodyRow(
                            cells = listOf(
                                state.codes[row.animalId] ?: row.animalId.take(8),
                                Formatters.number(row.gmqKgPerDay, locale, 3) + " kg/j",
                            ),
                        )
                    },
                )
            }
        }
    }
    item(key = "growth-watch") {
        SectionCard(
            stringResource(R.string.dashboard_growth_watch),
            "growth-watch" in collapsed,
            { onToggle("growth-watch") },
            Modifier.animateItem(),
        ) {
            if (growth.watch.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.col_animal) to 180.dp,
                        stringResource(R.string.dashboard_growth_gmq) to 130.dp,
                    ),
                    rows = growth.watch.map { row ->
                        TableBodyRow(
                            cells = listOf(
                                state.codes[row.animalId] ?: row.animalId.take(8),
                                Formatters.number(row.gmqKgPerDay, locale, 3) + " kg/j",
                            ),
                            tint = if (row.gmqKgPerDay < 0.0) MaterialTheme.colorScheme.errorContainer else null,
                        )
                    },
                )
            }
        }
    }
    item(key = "growth-trend") {
        SectionCard(
            stringResource(R.string.dashboard_growth_trend_chart),
            "growth-trend" in collapsed,
            { onToggle("growth-trend") },
            Modifier.animateItem(),
        ) {
            if (state.weighingsSeries.all { it.value <= 0.0 }) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                TrendColumnChart(
                    monthPoints(state.weighingsSeries, locale),
                    domainColor(DashboardDomain.GROWTH),
                    { Formatters.number(it, locale, 0) },
                    stringResource(R.string.dashboard_hint_month),
                )
            }
        }
    }
}

// ==================== Alimentation ====================

private fun LazyListScope.nutritionItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    val nutrition = state.nutrition ?: return
    val previous = state.nutritionPrev
    val requirements = state.herdRequirements
    item(key = "nutrition-kpis") {
        Column(Modifier.animateItem()) {
            PeriodCaption(state, locale)
            val accent = domainColor(DashboardDomain.NUTRITION)
            // Total stock recalculé depuis les lignes réelles (kg tel quel).
            val stockTotalKg = state.stocks.sumOf { it.quantityKg }
            KpiGridOf(
                listOf(
                    KpiSpec(
                        key = "n-stock",
                        label = stringResource(R.string.dashboard_nutrition_stock),
                        value = Formatters.number(stockTotalKg, locale, 1) + " kg",
                        sub = stringResource(DesignR.string.nutrition_tab_stocks),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "n-low",
                        label = stringResource(DesignR.string.stock_low_title),
                        value = count(state.lowStockIds.size, locale),
                        sub = stringResource(DesignR.string.stock_threshold),
                        accent = if (state.lowStockIds.isNotEmpty()) MaterialTheme.colorScheme.error else accent,
                    ),
                    KpiSpec(
                        key = "n-distributed",
                        label = stringResource(R.string.dashboard_nutrition_distributed),
                        value = Formatters.number(nutrition.distributedKg, locale, 1) + " kg",
                        sub = stringResource(DesignR.string.period),
                        accent = accent,
                        delta = previous?.let {
                            DeltaSpec(nutrition.distributedKg, it.distributedKg, higherIsBetter = true)
                        },
                    ),
                    KpiSpec(
                        key = "n-need-dm",
                        label = stringResource(R.string.dashboard_nutrition_need_dm),
                        value = requirements?.let { Formatters.number(it.dailyDmKg, locale, 2) + " kg" } ?: "—",
                        sub = requirements?.let {
                            stringResource(R.string.dashboard_nutrition_coverage, it.sampleSize, it.eligibleCount)
                        } ?: stringResource(DesignR.string.calc_insufficient_data),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "n-need-me",
                        label = stringResource(R.string.dashboard_nutrition_need_me),
                        value = requirements?.let { Formatters.number(it.dailyMeMj, locale, 1) + " MJ" } ?: "—",
                        sub = stringResource(DesignR.string.estimated_badge),
                        accent = accent,
                    ),
                ),
            )
        }
    }
    item(key = "nutrition-stocks") {
        SectionCard(
            stringResource(R.string.dashboard_nutrition_stocks_table),
            "nutrition-stocks" in collapsed,
            { onToggle("nutrition-stocks") },
            Modifier.animateItem(),
        ) {
            if (state.stocks.isEmpty()) {
                EmptyText(stringResource(DesignR.string.stock_empty))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.stock_feed) to 180.dp,
                        stringResource(DesignR.string.stock_quantity) to 110.dp,
                        stringResource(DesignR.string.stock_threshold) to 110.dp,
                    ),
                    rows = state.stocks.map { stock ->
                        TableBodyRow(
                            cells = listOf(
                                state.feedNames[stock.feedstuffId] ?: "—",
                                Formatters.number(stock.quantityKg, locale, 1),
                                stock.minThresholdKg?.let { Formatters.number(it, locale, 1) } ?: "—",
                            ),
                            tint = if (stock.id in state.lowStockIds) MaterialTheme.colorScheme.errorContainer else null,
                        )
                    },
                )
            }
        }
    }
    item(key = "nutrition-trend") {
        SectionCard(
            stringResource(R.string.dashboard_nutrition_trend_chart),
            "nutrition-trend" in collapsed,
            { onToggle("nutrition-trend") },
            Modifier.animateItem(),
        ) {
            if (state.distributedSeries.all { it.value <= 0.0 }) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                TrendColumnChart(
                    monthPoints(state.distributedSeries, locale),
                    domainColor(DashboardDomain.NUTRITION),
                    { Formatters.number(it, locale, 1) },
                    stringResource(R.string.dashboard_hint_month),
                )
            }
        }
    }
}

// ==================== Économie & production ====================

private fun LazyListScope.economicsItems(
    state: DashboardUiState,
    collapsed: SnapshotStateList<String>,
    onToggle: (String) -> Unit,
    locale: Locale,
) {
    val economics = state.economics ?: return
    val previous = state.economicsPrev
    item(key = "econ-kpis") {
        Column(Modifier.animateItem()) {
            PeriodCaption(state, locale)
            val accent = domainColor(DashboardDomain.ECONOMICS)
            fun money(value: Double?): String =
                value?.let { Formatters.money(it, state.currencyCode, locale) } ?: "—"
            KpiGridOf(
                listOf(
                    KpiSpec(
                        key = "e-income",
                        label = stringResource(DesignR.string.econ_income),
                        value = money(economics.income),
                        sub = stringResource(DesignR.string.period),
                        accent = accent,
                        delta = previous?.let { DeltaSpec(economics.income, it.income, higherIsBetter = true) },
                    ),
                    KpiSpec(
                        key = "e-expenses",
                        label = stringResource(DesignR.string.econ_expense),
                        value = money(economics.expenses),
                        sub = stringResource(DesignR.string.period),
                        accent = accent,
                        delta = previous?.let { DeltaSpec(economics.expenses, it.expenses, higherIsBetter = false) },
                    ),
                    KpiSpec(
                        key = "e-margin",
                        label = stringResource(DesignR.string.econ_margin),
                        value = money(economics.margin),
                        sub = pct(economics.marginPercent, locale),
                        accent = if ((economics.margin ?: 0.0) < 0.0) MaterialTheme.colorScheme.error else accent,
                    ),
                    KpiSpec(
                        key = "e-feed-share",
                        label = stringResource(R.string.dashboard_econ_feedshare),
                        value = pct(economics.feedCostSharePercent, locale),
                        sub = stringResource(DesignR.string.cat_feed),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "e-per-head",
                        label = stringResource(R.string.dashboard_econ_perhead),
                        value = money(economics.revenuePerHead),
                        sub = stringResource(DesignR.string.report_flock_alive),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "e-sales",
                        label = stringResource(R.string.dashboard_econ_sales),
                        value = count(economics.salesCount, locale),
                        sub = stringResource(DesignR.string.cat_animal_sale),
                        accent = accent,
                    ),
                    KpiSpec(
                        key = "e-purchases",
                        label = stringResource(R.string.dashboard_econ_purchases),
                        value = count(economics.purchasesCount, locale),
                        sub = stringResource(DesignR.string.cat_animal_purchase),
                        accent = accent,
                    ),
                ),
            )
        }
    }
    item(key = "econ-trend") {
        SectionCard(
            stringResource(R.string.dashboard_econ_trend_chart),
            "econ-trend" in collapsed,
            { onToggle("econ-trend") },
            Modifier.animateItem(),
        ) {
            if (state.incomeSeries.all { it.value <= 0.0 } && state.expenseSeries.all { it.value <= 0.0 }) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                // Les deux séries sont bâties sur la même liste de mois (ViewModel) : alignement garanti.
                val points = state.incomeSeries.zip(state.expenseSeries).map { (income, expense) ->
                    DualPoint(
                        label = income.month.month.getDisplayName(TextStyle.NARROW, locale),
                        fullLabel = income.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + income.month.year,
                        a = income.value,
                        b = expense.value,
                    )
                }
                DualTrendChart(
                    points = points,
                    colorA = MaterialTheme.colorScheme.primary,
                    colorB = MaterialTheme.colorScheme.error,
                    labelA = stringResource(DesignR.string.econ_income),
                    labelB = stringResource(DesignR.string.econ_expense),
                    valueFormat = { Formatters.money(it, state.currencyCode, locale) },
                    hint = stringResource(R.string.dashboard_hint_month),
                )
            }
        }
    }
    item(key = "econ-categories") {
        SectionCard(
            stringResource(DesignR.string.econ_breakdown_expense),
            "econ-categories" in collapsed,
            { onToggle("econ-categories") },
            Modifier.animateItem(),
        ) {
            if (economics.expenseByCategory.isEmpty()) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                DashboardTable(
                    headers = listOf(
                        stringResource(DesignR.string.transaction_category) to 210.dp,
                        stringResource(DesignR.string.col_amount) to 140.dp,
                    ),
                    rows = economics.expenseByCategory.map { row ->
                        TableBodyRow(
                            cells = listOf(
                                stringResource(transactionCategoryLabel(row.category)),
                                Formatters.money(row.total, state.currencyCode, locale),
                            ),
                        )
                    },
                )
            }
        }
    }
    item(key = "econ-production") {
        SectionCard(
            stringResource(R.string.dashboard_production_title),
            "econ-production" in collapsed,
            { onToggle("econ-production") },
            Modifier.animateItem(),
        ) {
            val wool = state.production?.wool
            val milk = state.production?.milk
            val showMilk = state.milkEnabled && milk != null
            if (wool == null && !showMilk) {
                EmptyText(stringResource(R.string.dashboard_no_period_data))
            } else {
                wool?.let {
                    InfoRow(stringResource(DesignR.string.wool_total), Formatters.number(it.totalKg, locale, 2) + " kg")
                    InfoRow(stringResource(DesignR.string.wool_average), Formatters.number(it.averageKg, locale, 2) + " kg")
                    InfoRow(stringResource(DesignR.string.wool_count), count(it.count, locale))
                }
                if (showMilk) {
                    milk?.let {
                        InfoRow(stringResource(DesignR.string.milk_total), Formatters.number(it.totalLiters, locale, 2) + " L")
                        InfoRow(
                            stringResource(DesignR.string.milk_avg_recorded_day),
                            Formatters.number(it.averagePerRecordedDayLiters, locale, 2) + " L",
                        )
                        InfoRow(stringResource(DesignR.string.milk_recorded_days), count(it.recordedDays, locale))
                    }
                }
            }
        }
    }
}