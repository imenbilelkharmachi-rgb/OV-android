package com.ovigest.feature.decision

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.decision.DecisionReport
import com.ovigest.core.decision.FeedPlan
import com.ovigest.core.decision.FeedStockStatus
import com.ovigest.core.decision.GroupRationAdvice
import com.ovigest.core.decision.StockRiskKind
import java.util.Locale

/**
 * LOT DECISION+ — onglet Alimentation : bilan du troupeau, stocks & ruptures, commandes,
 * rations conseillées par groupe (besoins, quantités, couvertures, coûts, transitions),
 * comparaison des aliments et lacunes de données. Lecture seule : les achats et distributions
 * se font dans le module Nutrition (aucune écriture ici, aucun doublon fonctionnel).
 */
@Composable
internal fun DecisionFeedTab(report: DecisionReport, onOpenTarget: (DecisionTarget) -> Unit) {
    val plan = report.feedPlan
    if (plan == null) {
        Column(Modifier.fillMaxWidth().padding(32.dp)) { Text(stringResource(R.string.dec_missing)) }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "summary") { FeedSummaryCard(plan, report) }
        item(key = "open-nutrition") {
            TextButton(onClick = { onOpenTarget(DecisionTarget.NUTRITION) }) { Text(stringResource(R.string.decplus_open_nutrition)) }
        }
        if (plan.stocks.isEmpty() && plan.comparisons.isEmpty()) {
            item(key = "feed-empty") { Text(stringResource(R.string.decplus_feed_empty), style = MaterialTheme.typography.bodyMedium) }
        } else {
            item(key = "stocks-head") { Text(stringResource(R.string.decplus_feed_stocks), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(plan.stocks, key = { "stock-" + it.feedstuffId }) { s -> StockCard(s, report.currency, onOpenTarget) }
        }
        if (report.groupRations.isNotEmpty()) {
            item(key = "rations-head") { Text(stringResource(R.string.decplus_feed_rations), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(report.groupRations, key = { "ration-" + it.groupKey }) { g -> RationCard(g, report.currency, onOpenTarget) }
        }
        if (plan.comparisons.isNotEmpty()) {
            item(key = "compare-head") { Text(stringResource(R.string.decplus_feed_compare), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(plan.comparisons, key = { "cmp-" + it.feedstuffId }) { c ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(c.feedName + " · " + stringResource(feedCategoryLabel(c.category)), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(
                            R.string.decplus_feed_compare_row,
                            f1(c.dryMatterPct), f1(c.energyMeMjPerKgDm), f1(c.crudeProteinPctDm),
                        ), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(
                            R.string.decplus_feed_compare_cost,
                            c.pricePerKgAsFed?.let { f2(it) } ?: "—", report.currency,
                            c.costPerMjMe?.let { f2(it) } ?: "—",
                            c.costPerKgProtein?.let { f2(it) } ?: "—",
                            f0(c.availableKg),
                        ), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (plan.dataGapKeys.isNotEmpty()) {
            item(key = "feed-gaps") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.decplus_feed_gaps), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        plan.dataGapKeys.forEach { Text("• " + stringResource(gapLabel(it)), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        item(key = "feed-disclaimer") {
            Text(stringResource(R.string.dec_final_decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeedSummaryCard(plan: FeedPlan, report: DecisionReport) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.decplus_feed_summary), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            KpiRow(R.string.decplus_feed_dm_need, plan.herdDailyDmNeedKg?.let { f1(it) + " kg MS" })
            KpiRow(R.string.decplus_feed_projected, plan.herdProjectedDailyAsFedKg?.let { f1(it) + " kg" })
            KpiRow(R.string.decplus_feed_observed, plan.herdObservedDailyAsFedKg?.let { f1(it) + " kg" })
            KpiRow(R.string.decplus_feed_cost_projected, plan.herdDailyFeedCost?.let { f2(it) + " " + report.currency })
            KpiRow(R.string.decplus_feed_cost_observed, plan.herdObservedDailyFeedCost?.let { f2(it) + " " + report.currency })
            KpiRow(R.string.decplus_feed_water, plan.waterLitersPerDay?.let { f0(it) + " L" })
            val autonomy = plan.minAutonomyDays
            if (autonomy != null && autonomy <= 7.0) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.decplus_feed_autonomy) + " : " + f0(autonomy) + " j",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            } else {
                KpiRow(R.string.decplus_feed_autonomy, autonomy?.let { f0(it) + " j" })
            }
            plan.totalOrderCost?.let {
                Text(stringResource(R.string.decplus_feed_order_cost, f2(it), report.currency),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (plan.unpricedFeedCount > 0) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.decplus_feed_unpriced, plan.unpricedFeedCount.toString()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StockCard(s: FeedStockStatus, currency: String, onOpenTarget: (DecisionTarget) -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(s.feedName + " · " + stringResource(feedCategoryLabel(s.category)), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.decplus_feed_available, f0(s.availableKg)), style = MaterialTheme.typography.bodyMedium)
            s.observedDaysLeft?.let {
                Text(stringResource(R.string.decplus_feed_obs_days, f0(it)), style = MaterialTheme.typography.bodySmall)
            }
            s.projectedDaysLeft?.let {
                Text(stringResource(R.string.decplus_feed_proj_days, f0(it)), style = MaterialTheme.typography.bodySmall)
            }
            (s.observedRunOutDate ?: s.projectedRunOutDate)?.let {
                Text(stringResource(R.string.decplus_feed_runout, it.toString()), style = MaterialTheme.typography.bodySmall)
            }
            if (s.observedDaysLeft == null && s.projectedDaysLeft == null) {
                Text(stringResource(R.string.decplus_feed_no_use), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.risks.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.risks.take(3).forEach { r ->
                        AssistChip(onClick = {}, label = { Text(stringResource(r.label())) })
                    }
                }
            }
            if (s.orderQuantityKg != null && s.orderByDate != null) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.decplus_feed_order, f0(s.orderQuantityKg!!), s.orderByDate!!.toString()),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                s.orderCost?.let { Text(stringResource(R.string.decplus_feed_order_cost, f2(it), currency), style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = { onOpenTarget(DecisionTarget.NUTRITION) }) { Text(stringResource(R.string.decplus_open_nutrition)) }
            }
            Spacer(Modifier.height(4.dp))
            val storageText = if (s.storageLocationNames.isNotEmpty()) s.storageLocationNames.joinToString(" · ")
            else stringResource(R.string.decplus_feed_storage_unknown)
            Text(stringResource(R.string.decplus_feed_storage, storageText),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (StockRiskKind.EXPIRY_UNKNOWN in s.risks) {
                Text(stringResource(R.string.decplus_risk_expiry), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RationCard(g: GroupRationAdvice, currency: String, onOpenTarget: (DecisionTarget) -> Unit) {
    var expanded by rememberSaveable(g.groupKey) { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(g.stage.label()) + " · " + stringResource(animalCategoryLabel(g.category)),
                        style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.decplus_feed_group_heads, g.headCount) + " · " + stringResource(g.evidence.label()),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                g.costPerHeadDay?.let {
                    Text(f2(it) + " " + currency, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (g.issues.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.issues.take(3).forEach { i -> AssistChip(onClick = {}, label = { Text(stringResource(i.label())) }) }
                }
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                g.representativeWeightKg?.let { w ->
                    val suffix = when {
                        g.weightEvidence == com.ovigest.core.decision.EvidenceLevel.ESTIMATED -> " · " + stringResource(R.string.decplus_feed_weight_est)
                        g.weightStale -> " · " + stringResource(R.string.decplus_feed_weight_stale)
                        else -> ""
                    }
                    Text(stringResource(R.string.decplus_feed_weight, f1(w)) + suffix, style = MaterialTheme.typography.bodySmall)
                }
                g.requirements?.let { r ->
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.decplus_feed_req_dm, f2(r.dryMatterIntakeKg)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.decplus_feed_req_me, f1(r.energyMeMjPerDay)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.decplus_feed_req_cp, f0(r.crudeProteinGPerDay)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.decplus_feed_req_ca, f1(r.calciumGPerDay)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.decplus_feed_req_p, f1(r.phosphorusGPerDay)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.decplus_feed_req_water, f1(r.waterLitersPerDay)), style = MaterialTheme.typography.bodySmall)
                }
                if (g.ingredients.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.decplus_feed_no_ration), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Spacer(Modifier.height(8.dp))
                    g.ingredients.forEach { i ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(stringResource(R.string.decplus_feed_ingredient, i.feedName, f3(i.quantityKgPerHeadDay)),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(i.costPerHeadDay?.let { f2(it) + " " + currency } ?: "—", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    g.energyCoveragePercent?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.decplus_feed_energy_cov, f0(it)), style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { (it / 100.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    g.proteinCoveragePercent?.let {
                        Text(stringResource(R.string.decplus_feed_protein_cov, f0(it)), style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { (it / 100.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    g.caPRatio?.let { Text(stringResource(R.string.decplus_feed_cap, f2(it)), style = MaterialTheme.typography.bodySmall) }
                    g.forageSharePercent?.let { Text(stringResource(R.string.decplus_feed_forage_share, f0(it)), style = MaterialTheme.typography.bodySmall) }
                    g.costPerHeadDay?.let { Text(stringResource(R.string.decplus_feed_cost_head, f2(it), currency), style = MaterialTheme.typography.bodySmall) }
                    g.costPerDayTotal?.let { Text(stringResource(R.string.decplus_feed_cost_total, f2(it), currency), style = MaterialTheme.typography.bodySmall) }
                    g.observedCostPerHeadDay?.let {
                        Text(stringResource(R.string.decplus_feed_cost_observed_head, f2(it), currency),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (g.transitionNewFeedNames.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.decplus_feed_transition, g.transitionNewFeedNames.joinToString(" · ")),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                if (g.dataGapKeys.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    g.dataGapKeys.forEach { Text("• " + stringResource(gapLabel(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { onOpenTarget(DecisionTarget.NUTRITION) }) { Text(stringResource(R.string.decplus_feed_open_optimizer)) }
            }
        }
    }
}

private fun f0(v: Double): String = String.format(Locale.getDefault(), "%.0f", v)
private fun f1(v: Double): String = String.format(Locale.getDefault(), "%.1f", v)
private fun f2(v: Double): String = String.format(Locale.getDefault(), "%.2f", v)
private fun f3(v: Double): String = String.format(Locale.getDefault(), "%.3f", v)