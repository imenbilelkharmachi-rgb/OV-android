package com.ovigest.feature.economics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.transactionCategoryLabel
import com.ovigest.core.domain.model.TransactionCategory
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Catégories éligibles à une enveloppe de DÉPENSE (les catégories de vente sont exclues). */
private val budgetCategories = listOf(
    TransactionCategory.ANIMAL_PURCHASE, TransactionCategory.FEED, TransactionCategory.VETERINARY,
    TransactionCategory.REPRODUCTION, TransactionCategory.FATTENING, TransactionCategory.INVESTMENT,
    TransactionCategory.MAINTENANCE, TransactionCategory.OTHER,
)

private data class BudgetDraft(val category: TransactionCategory?, val amountText: String)

/**
 * E3 — Budget & Trésorerie :
 * 1) enveloppes mensuelles par catégorie vs réel du MOIS EN COURS (dépassement signalé) ;
 * 2) trésorerie prévisionnelle : trésorerie saisie + ventes attendues − enveloppes, sur 6 mois
 *    (badge Estimé, garde-fou : aucune projection sans saisie) ;
 * 3) carnet de prix marché (référence saisonnière personnelle — conseil econ_price_record).
 * Toutes les valeurs non saisies restent « — » ; rien n'est inventé.
 * E6 : la projection intègre les règlements attendus (créances/dettes non réglées) — le
 * nombre de règlements intégrés est affiché sous la projection (transparence du périmètre).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EconomicsPlanningTab(state: PlanningUiState, viewModel: EconomicsViewModel) {
    val locale = Locale.getDefault()
    var budgetDraft by remember { mutableStateOf<BudgetDraft?>(null) }
    var cashDialog by remember { mutableStateOf(false) }
    var saleDialog by remember { mutableStateOf(false) }
    var priceDialog by remember { mutableStateOf(false) }
    var deletingSale by remember { mutableStateOf<ExpectedSaleUi?>(null) }
    var deletingPrice by remember { mutableStateOf<PriceEntryUi?>(null) }

    fun money(value: Double?): String =
        value?.let { Formatters.money(it, state.currencyCode, locale) } ?: "—"

    LaunchedEffect(state.errorKey) {
        if (state.errorKey != null) { delay(4000); viewModel.clearPlanningError() }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PlanningError(state.errorKey) }

        // ==================== 1. Budget mensuel ====================
        item {
            SectionTitle(stringResource(R.string.economics_budget_title))
            Text(
                stringResource(R.string.economics_budget_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { budgetDraft = BudgetDraft(null, "") }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.economics_budget_set))
            }
            state.monthlyBudgetTotal?.let {
                InfoRow(stringResource(R.string.economics_budget_total), money(it))
            }
            if (state.budgetRows.isEmpty()) EmptyText(stringResource(R.string.economics_budget_empty))
        }
        items(state.budgetRows, key = { "budget-${it.category.name}" }) { row ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(transactionCategoryLabel(row.category)),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (row.overBudget) {
                            AssistChip(
                                onClick = {},
                                label = { Text(stringResource(R.string.economics_budget_over), color = MaterialTheme.colorScheme.error) },
                            )
                        }
                    }
                    Text(
                        if (row.monthlyBudget != null) {
                            stringResource(
                                R.string.economics_budget_spent,
                                Formatters.money(row.spent, state.currencyCode, locale),
                                Formatters.money(row.monthlyBudget, state.currencyCode, locale),
                            )
                        } else {
                            Formatters.money(row.spent, state.currencyCode, locale) + " · " +
                                stringResource(R.string.economics_budget_none)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    row.usagePercent?.let { usage ->
                        LinearProgressIndicator(
                            progress = { (usage / 100.0).coerceIn(0.0, 1.0).toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                            color = if (row.overBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                    InfoRow(stringResource(R.string.economics_budget_remaining), money(row.remaining))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            budgetDraft = BudgetDraft(row.category, row.monthlyBudget?.toString() ?: "")
                        }) { Text(stringResource(DesignR.string.edit)) }
                        if (row.monthlyBudget != null) {
                            TextButton(onClick = { viewModel.setBudget(row.category, "") }) {
                                Text(stringResource(R.string.economics_budget_remove))
                            }
                        }
                    }
                }
            }
        }

        // ==================== 2. Trésorerie ====================
        item {
            SectionTitle(stringResource(R.string.economics_cash_title))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(
                        stringResource(R.string.economics_cash_on_hand),
                        state.cashOnHand?.let { money(it) } ?: stringResource(R.string.economics_cash_none),
                    )
                    OutlinedButton(onClick = { cashDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.economics_cash_set))
                    }
                }
            }
            SectionTitle(stringResource(R.string.economics_sales_title))
            OutlinedButton(onClick = { saleDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.economics_sale_add))
            }
            if (state.expectedSales.isEmpty()) EmptyText(stringResource(R.string.economics_sale_empty))
        }
        items(state.expectedSales, key = { "sale-${it.id}" }) { sale ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sale.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            Formatters.date(sale.date, locale),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(money(sale.amount), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { deletingSale = sale }) { Text(stringResource(DesignR.string.delete)) }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.economics_projection_title))
            Text(
                stringResource(R.string.economics_projection_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // E6 : transparence du périmètre — règlements attendus intégrés à la projection.
            if (state.settlementFlowCount > 0) {
                Text(
                    stringResource(R.string.economics_projection_settlements, state.settlementFlowCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val projection = state.projection
            if (projection == null) {
                EmptyText(stringResource(R.string.economics_projection_insufficient))
            } else {
                AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.estimated_badge)) })
                CashFlowChart(
                    months = projection,
                    axisFormat = { Formatters.number(it, locale, 0) },
                )
                val trough = projection.firstOrNull { it.balance < 0.0 }
                if (trough != null) {
                    Text(
                        stringResource(
                            R.string.economics_projection_trough,
                            trough.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + trough.month.year,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.economics_col_month), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.economics_col_income), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.economics_col_expense), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.economics_col_balance), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    }
                    projection.forEach { month ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(
                                month.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + month.month.year,
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            )
                            Text(Formatters.number(month.expectedIncome, locale, 0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.number(month.plannedExpense, locale, 0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(
                                Formatters.number(month.balance, locale, 0),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (month.balance < 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // ==================== 3. Carnet de prix ====================
        item {
            SectionTitle(stringResource(R.string.economics_prices_title))
            Text(
                stringResource(R.string.economics_prices_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { priceDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.economics_price_add))
            }
        }
        items(state.priceStats, key = { "stat-${it.product}-${it.unit}" }) { stat ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${stat.product} · ${stat.unit}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(
                            R.string.economics_price_latest,
                            Formatters.money(stat.latestPrice, state.currencyCode, locale),
                            Formatters.date(stat.latestDate, locale),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(
                            R.string.economics_price_mean,
                            Formatters.money(stat.meanPrice, state.currencyCode, locale),
                            stat.count,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (state.prices.isEmpty()) {
            item { EmptyText(stringResource(R.string.economics_price_empty)) }
        }
        items(state.prices, key = { "price-${it.id}" }) { entry ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${entry.product} · ${entry.unit}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        Formatters.date(entry.date, locale),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Formatters.money(entry.price, state.currencyCode, locale), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { deletingPrice = entry }) { Text(stringResource(DesignR.string.delete)) }
            }
        }
    }

    // ==================== Dialogues ====================
    budgetDraft?.let { draft ->
        BudgetDialog(
            draft = draft,
            onSave = { category, amount -> viewModel.setBudget(category, amount) },
            onDismiss = { budgetDraft = null },
        )
    }
    if (cashDialog) {
        CashDialog(
            initial = state.cashOnHand,
            onSave = viewModel::setCashOnHand,
            onDismiss = { cashDialog = false },
        )
    }
    if (saleDialog) {
        ExpectedSaleDialog(
            today = state.today,
            onSave = viewModel::addExpectedSale,
            onDismiss = { saleDialog = false },
        )
    }
    if (priceDialog) {
        PriceDialog(
            onSave = viewModel::addPrice,
            onDismiss = { priceDialog = false },
        )
    }
    deletingSale?.let { sale ->
        ConfirmDialog(
            stringResource(R.string.economics_sale_delete),
            stringResource(R.string.economics_sale_delete_message, sale.label),
            { viewModel.deleteExpectedSale(sale.id) },
            { deletingSale = null },
        )
    }
    deletingPrice?.let { entry ->
        ConfirmDialog(
            stringResource(R.string.economics_price_delete),
            stringResource(R.string.economics_price_delete_message, entry.product),
            { viewModel.deletePrice(entry.id) },
            { deletingPrice = null },
        )
    }
}

@Composable
private fun BudgetDialog(
    draft: BudgetDraft,
    onSave: (TransactionCategory, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var category by remember { mutableStateOf(draft.category) }
    var amount by remember { mutableStateOf(draft.amountText) }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (draft.category == null) R.string.economics_budget_set else R.string.economics_budget_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.transaction_category) + " : " +
                            (category?.let { stringResource(transactionCategoryLabel(it)) }
                                ?: stringResource(DesignR.string.none)),
                    )
                }
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(stringResource(R.string.economics_budget_amount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { category?.let { onSave(it, amount) }; onDismiss() },
                enabled = category != null && amount.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(
            title = stringResource(DesignR.string.transaction_category),
            options = budgetCategories.map { it.name to stringResource(transactionCategoryLabel(it)) },
            selectedId = category?.name,
            allowNone = false,
            onSelect = { name -> category = name?.let { runCatching { TransactionCategory.valueOf(it) }.getOrNull() } },
            onDismiss = { picker = false },
        )
    }
}

@Composable
private fun CashDialog(initial: Double?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(initial?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.economics_cash_set)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.economics_cash_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(stringResource(R.string.economics_cash_on_hand)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(amount); onDismiss() }) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

@Composable
private fun ExpectedSaleDialog(today: LocalDate, onSave: (LocalDate, String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(today) }
    var label by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.economics_sale_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it })
                OutlinedTextField(
                    label, { label = it },
                    label = { Text(stringResource(R.string.economics_sale_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(stringResource(R.string.economics_sale_amount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(date, label, amount); onDismiss() },
                enabled = label.isNotBlank() && amount.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

@Composable
private fun PriceDialog(onSave: (LocalDate, String, String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var product by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.economics_price_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    product, { product = it },
                    label = { Text(stringResource(R.string.economics_price_product)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    unit, { unit = it },
                    label = { Text(stringResource(R.string.economics_price_unit)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    price, { price = it },
                    label = { Text(stringResource(R.string.economics_price_amount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(date, product, unit, price); onDismiss() },
                enabled = product.isNotBlank() && unit.isNotBlank() && price.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

/** Erreurs du module (clés locales), sinon délégation au traducteur partagé. */
@Composable
private fun PlanningError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "economics_error_amount" -> ModuleError(R.string.economics_error_amount)
        "economics_error_label" -> ModuleError(R.string.economics_error_label)
        "economics_error_sale_past" -> ModuleError(R.string.economics_error_sale_past)
        "economics_error_price_future" -> ModuleError(R.string.economics_error_price_future)
        else -> ErrorText(errorKey)
    }
}

@Composable
private fun ModuleError(res: Int) {
    Text(
        stringResource(res),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}