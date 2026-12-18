package com.ovigest.feature.economics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.zootech.FeedCostValuation
import java.util.Locale
import kotlin.math.abs

/**
 * LOT E8 — onglet « Coûts & marges » : comptabilité analytique RÉELLE (lecture seule).
 *  - valeur du stock d'aliments aux achats réels (CMP) — capital immobilisé rendu visible ;
 *  - dérive du dernier prix d'achat vs prix catalogue (alerte de mise à jour, indicative) ;
 *  - rapprochement achats (journal) ↔ consommation valorisée ↔ variation de stock ;
 *  - marge brute RÉELLE par lot (recettes liées − charges directes − aliment valorisé),
 *    triée pires d'abord ; une perte est un résultat VALIDE ; aliment non tracé → marge
 *    partielle signalée, jamais un zéro inventé ;
 *  - coût aliment / kg gain et prix plancher / kg gain par lot (convention affichée) ;
 *  - lacunes de données + raccourcis vers les modules de saisie EXISTANTS (Nutrition :
 *    achats/distributions ; Croissance : pesées) — aucune duplication d'écran de saisie.
 * Pattern EconomicsProfitabilityTab : LazyColumn + ElevatedCard + InfoRow, alignements
 * relatifs → miroir RTL automatique, aucune dépendance inter-features.
 */
@Composable
internal fun EconomicsCostsTab(state: CostAccountingUiState, viewModel: EconomicsViewModel) {
    val locale = Locale.getDefault()
    fun money(value: Double?): String? = value?.let { Formatters.money(it, state.currencyCode, locale) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PeriodChips(state.period, viewModel) }

        if (state.foreignCount > 0) {
            item {
                Text(
                    stringResource(
                        R.string.economics_costs_foreign_note,
                        state.foreignCount,
                        state.foreignCurrencies.joinToString(", "),
                        state.currencyCode,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        val summary = state.summary
        val feed = state.feedSummary
        if (summary == null || feed == null) {
            item { EmptyText(stringResource(R.string.economics_costs_loading)) }
            return@LazyColumn
        }

        // ==================== 1. Valeur du stock (capital immobilisé) ====================
        item {
            SectionTitle(stringResource(R.string.economics_costs_stock_title))
            Text(
                stringResource(R.string.economics_costs_stock_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.economics_costs_stock_value), money(summary.stockValue))
                    if (summary.unpricedStockCount > 0) {
                        Text(
                            stringResource(R.string.economics_costs_stock_partial, summary.unpricedStockCount, money(feed.valuedStockValue) ?: "—"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
        if (feed.stockValuations.isEmpty()) {
            item { EmptyText(stringResource(R.string.economics_costs_stock_empty)) }
        }
        items(feed.stockValuations, key = { "sv-${it.feedstuffId}" }) { sv ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sv.feedName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(basisLabel(sv.basis))) })
                    }
                    InfoRow(stringResource(R.string.economics_costs_qty), Formatters.number(sv.quantityKg, locale, 1) + " kg")
                    InfoRow(stringResource(R.string.economics_costs_unit_cost), money(sv.unitCost))
                    InfoRow(stringResource(R.string.economics_costs_value), money(sv.value))
                }
            }
        }

        // ==================== 2. Achats réels & dérive catalogue ====================
        item {
            SectionTitle(stringResource(R.string.economics_costs_purchases_title))
            Text(
                stringResource(R.string.economics_costs_purchases_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (feed.purchases.isEmpty()) {
            item { EmptyText(stringResource(R.string.economics_costs_purchases_empty)) }
        }
        items(feed.purchases, key = { "pc-${it.feedstuffId}" }) { p ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.feedName, style = MaterialTheme.typography.titleMedium)
                    InfoRow(stringResource(R.string.economics_costs_cmp), money(p.averageCostPerKg))
                    InfoRow(
                        stringResource(R.string.economics_costs_last_price),
                        money(p.lastCostPerKg)?.let { it + " · " + Formatters.date(p.lastPurchaseDate, locale) },
                    )
                    InfoRow(stringResource(R.string.economics_costs_catalog_price), money(p.catalogPricePerKg))
                    p.driftPercent?.let { drift ->
                        Text(
                            stringResource(R.string.economics_costs_drift, Formatters.number(drift, locale, 1)),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (abs(drift) > DRIFT_ALERT_PERCENT) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.economics_costs_purchase_sample, p.purchaseCount, Formatters.number(p.purchasedKg, locale, 1)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ==================== 3. Achats vs consommation (période) ====================
        item {
            SectionTitle(stringResource(R.string.economics_costs_reconciliation_title))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.economics_costs_feed_purchases), money(summary.feedPurchasesInPeriod))
                    InfoRow(stringResource(R.string.economics_costs_consumption), money(summary.consumptionCost))
                    InfoRow(stringResource(R.string.economics_costs_stock_change), money(summary.stockChangeIndicator))
                    InfoRow(stringResource(R.string.economics_costs_actual_share), money(summary.consumptionActualCost))
                    InfoRow(stringResource(R.string.economics_costs_catalog_share), money(summary.consumptionCatalogCost))
                }
            }
            Text(
                stringResource(R.string.economics_costs_reconciliation_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ==================== 4. Marges réelles par lot ====================
        item {
            SectionTitle(stringResource(R.string.economics_costs_lots_title))
            Text(
                stringResource(R.string.economics_costs_lots_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (summary.rows.isEmpty()) {
            item { EmptyText(stringResource(R.string.economics_costs_lots_empty)) }
        }
        items(summary.rows, key = { "lot-${it.lotId}" }) { row ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.lotName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            money(row.margin ?: row.partialMargin) ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            color = if ((row.margin ?: row.partialMargin) < 0.0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        stringResource(R.string.economics_costs_lot_heads, row.headCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InfoRow(stringResource(R.string.economics_costs_income), money(row.income))
                    InfoRow(stringResource(R.string.economics_costs_direct), money(row.directCosts))
                    InfoRow(stringResource(R.string.economics_costs_feed), money(row.feedCost))
                    if (row.feedFromLedger) {
                        Text(
                            stringResource(R.string.economics_costs_feed_ledger_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    } else if (row.feedTraced) {
                        Text(
                            stringResource(
                                R.string.economics_costs_feed_traced_note,
                                row.distributionsTraced,
                                row.feedActualSharePercent?.let { Formatters.number(it, locale, 0) + " %" } ?: "—",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (row.unpricedDistributions > 0) {
                            Text(
                                stringResource(R.string.economics_costs_feed_unpriced_note, row.unpricedDistributions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    if (row.margin == null) {
                        Text(
                            stringResource(R.string.economics_costs_partial_margin_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    InfoRow(
                        stringResource(R.string.economics_costs_gain),
                        row.gainKg?.let { Formatters.number(it, locale, 1) + " kg" },
                    )
                    InfoRow(stringResource(R.string.economics_costs_feed_per_kg), money(row.feedCostPerKgGain))
                    InfoRow(stringResource(R.string.economics_costs_break_even), money(row.breakEvenPerKgGain))
                    Text(
                        stringResource(R.string.economics_costs_gain_sample, row.gainSample),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ==================== 5. Lacunes & raccourcis de saisie ====================
        if (summary.dataGapKeys.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.economics_costs_gaps_title)) }
            items(summary.dataGapKeys, key = { "gap-$it" }) { key ->
                Text(
                    stringResource(gapLabel(key)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

/** Seuil INDICATIF d'alerte de dérive prix catalogue (%), affiché comme tel. */
private const val DRIFT_ALERT_PERCENT = 10.0

@Composable
private fun basisLabel(basis: FeedCostValuation.CostBasis): Int = when (basis) {
    FeedCostValuation.CostBasis.ACTUAL -> R.string.economics_costs_basis_actual
    FeedCostValuation.CostBasis.CATALOG -> R.string.economics_costs_basis_catalog
    FeedCostValuation.CostBasis.UNPRICED -> R.string.economics_costs_basis_unpriced
    FeedCostValuation.CostBasis.UNRESOLVED -> R.string.economics_costs_basis_unresolved
}

private fun gapLabel(key: String): Int = when (key) {
    "gap_purchases" -> R.string.economics_costs_gap_purchases
    "gap_feed_prices" -> R.string.economics_costs_gap_prices
    "gap_distributions" -> R.string.economics_costs_gap_distributions
    "gap_weighings" -> R.string.economics_costs_gap_weighings
    else -> R.string.economics_costs_gap_unresolved
}