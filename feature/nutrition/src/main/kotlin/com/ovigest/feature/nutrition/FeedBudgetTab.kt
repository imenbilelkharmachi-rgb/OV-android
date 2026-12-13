@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.feature.nutrition.R as NutritionR
import java.util.Locale
import kotlin.math.ceil

/**
 * LOT N3 — onglet « Prévisions » : bilan d'une ration sur un horizon (taux constant).
 * Besoins par aliment, stock disponible, jours de couverture, rupture estimée DANS
 * l'horizon, quantité à acheter et coût. Le bouton « Commander » ouvre l'achat N2
 * existant (PurchaseDialog) PRÉREMPLI du déficit — aucune écriture automatique.
 */
@Composable
internal fun FeedBudgetTab(state: NutritionUiState, viewModel: NutritionViewModel) {
    val form by viewModel.budgetForm.collectAsStateWithLifecycle()
    val summary by viewModel.budget.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf<String?>(null) }
    var ordering by remember { mutableStateOf<FeedStock?>(null) }
    var orderQty by remember { mutableStateOf("") }
    val locale = Locale.getDefault()
    val noneLabel = stringResource(R.string.none)
    val current = summary
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(stringResource(NutritionR.string.nutrition_budget_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(NutritionR.string.nutrition_budget_disclaimer),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker = "ration" }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(NutritionR.string.nutrition_budget_ration) + " : " +
                                (state.rations.firstOrNull { it.id == form.rationId }?.name ?: noneLabel),
                        )
                    }
                    OutlinedButton(onClick = { picker = "lot" }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.lot) + " : " +
                                (state.lots.firstOrNull { it.id == form.lotId }?.name ?: noneLabel),
                        )
                    }
                    OutlinedTextField(
                        form.headCountText, { v -> viewModel.updateBudgetForm { it.copy(headCountText = v) } },
                        label = { Text(stringResource(NutritionR.string.nutrition_batch_head_count)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        form.daysText, { v -> viewModel.updateBudgetForm { it.copy(daysText = v) } },
                        label = { Text(stringResource(NutritionR.string.nutrition_budget_days)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (form.rationId == null) {
            item { EmptyText(stringResource(NutritionR.string.nutrition_budget_choose_ration)) }
        } else if (current == null) {
            item { EmptyText(stringResource(NutritionR.string.nutrition_budget_invalid)) }
        } else {
            items(current.lines, key = { it.feedstuffId }) { line ->
                BudgetLineCard(
                    line = line,
                    state = state,
                    locale = locale,
                    onOrder = { stock, qty -> ordering = stock; orderQty = qty },
                )
            }
            item { BudgetTotalsCard(current, state.currencyCode, locale) }
        }
    }
    when (picker) {
        "ration" -> SelectorDialog(
            stringResource(NutritionR.string.nutrition_budget_ration),
            state.rations.map { it.id to it.name }, form.rationId, true,
            { id -> viewModel.selectBudgetRation(id) }, { picker = null },
        )
        "lot" -> SelectorDialog(
            stringResource(R.string.lot),
            state.lots.map { it.id to it.name }, form.lotId, true,
            { id -> viewModel.selectBudgetLot(id) }, { picker = null },
        )
    }
    ordering?.let { stock ->
        PurchaseDialog(
            stock = stock,
            state = state,
            onSave = { qty, unitCost, date, partnerId, recordExpense ->
                viewModel.recordPurchase(stock.id, qty, unitCost, date, partnerId, recordExpense)
            },
            onDismiss = { ordering = null },
            initialQtyText = orderQty,
        )
    }
}

/** Ligne de bilan par aliment : besoins, couverture, rupture, déficit, commande préremplie. */
@Composable
private fun BudgetLineCard(
    line: FeedBudgetLine,
    state: NutritionUiState,
    locale: Locale,
    onOrder: (FeedStock, String) -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(line.feedName, style = MaterialTheme.typography.titleMedium)
            InfoRow(
                stringResource(NutritionR.string.nutrition_budget_per_head),
                Formatters.number(line.perHeadKgPerDay, locale, 2) + " " +
                    stringResource(NutritionR.string.nutrition_unit_kg_per_day),
            )
            InfoRow(stringResource(NutritionR.string.nutrition_budget_daily), Formatters.number(line.dailyNeedKg, locale, 1) + " kg")
            InfoRow(stringResource(NutritionR.string.nutrition_budget_need), Formatters.number(line.horizonNeedKg, locale, 1) + " kg")
            InfoRow(stringResource(NutritionR.string.nutrition_budget_available), Formatters.number(line.availableKg, locale, 1) + " kg")
            line.coverageDays?.let {
                InfoRow(
                    stringResource(NutritionR.string.nutrition_budget_coverage),
                    stringResource(NutritionR.string.nutrition_stock_autonomy_days, Formatters.number(it, locale, 0)),
                )
            }
            line.shortageDate?.let {
                Text(
                    stringResource(NutritionR.string.nutrition_budget_shortage) + " : " + Formatters.date(it, locale),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            if (line.deficitKg > 0.0) {
                InfoRow(stringResource(NutritionR.string.nutrition_budget_deficit), Formatters.number(line.deficitKg, locale, 0) + " kg")
                line.deficitCost?.let {
                    InfoRow(stringResource(NutritionR.string.nutrition_budget_deficit_cost), Formatters.money(it, state.currencyCode, locale))
                }
                val stock = NutritionPlanning.bestStockFor(line.feedstuffId, state.stocks)
                if (stock != null) {
                    val orderQuantity = ceil(line.deficitKg)
                    Button(
                        onClick = { onOrder(stock, orderQuantity.toLong().toString()) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(NutritionR.string.nutrition_budget_order, Formatters.number(orderQuantity, locale, 0)))
                    }
                } else {
                    Text(
                        stringResource(NutritionR.string.nutrition_budget_no_stock),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** Totaux du bilan : MS (moteur zootechnique), couverture, coût des achats (honnête). */
@Composable
private fun BudgetTotalsCard(summary: FeedBudgetSummary, currencyCode: String, locale: Locale) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.total), style = MaterialTheme.typography.titleMedium)
            InfoRow(stringResource(NutritionR.string.nutrition_budget_dm_need), Formatters.number(summary.totalDmNeedKg, locale, 1) + " kg")
            InfoRow(stringResource(NutritionR.string.nutrition_budget_dm_available), Formatters.number(summary.totalDmAvailableKg, locale, 1) + " kg")
            summary.dmCoveragePercent?.let {
                InfoRow(stringResource(NutritionR.string.nutrition_budget_dm_coverage), Formatters.number(it, locale, 0) + " %")
            }
            if (!summary.dmResolved) {
                Text(
                    stringResource(NutritionR.string.nutrition_budget_dm_partial),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            summary.totalDeficitCost?.let {
                InfoRow(stringResource(NutritionR.string.nutrition_budget_total_cost), Formatters.money(it, currencyCode, locale))
            }
            if (summary.deficitLineCount > 0 && summary.pricedDeficitCount < summary.deficitLineCount) {
                Text(
                    stringResource(NutritionR.string.nutrition_budget_partial_cost, summary.pricedDeficitCount, summary.deficitLineCount),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.fullyCovered) {
                AssistChip(onClick = {}, label = { Text(stringResource(NutritionR.string.nutrition_budget_covered)) })
            }
        }
    }
}