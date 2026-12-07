@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.economics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import com.ovigest.feature.economics.R as EconR
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Module Économie : transactions (CRUD + vente animal), partenaires, synthèse de rentabilité,
 * E3 — Budget & Trésorerie (enveloppes mensuelles, ventes attendues, projection, carnet de prix).
 * E4 — donut de répartition des dépenses + tendance 12 mois dans la Synthèse (additif).
 * Les trois onglets historiques et leurs fonctions sont STRICTEMENT préservés.
 */
@Composable
fun EconomicsScreen(viewModel: EconomicsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val planning by viewModel.planning.collectAsStateWithLifecycle()
    // E4 : l'onglet survit à la rotation / au changement de langue (pattern ProductionScreen).
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(
        R.string.econ_tab_transactions,
        R.string.econ_tab_partners,
        R.string.econ_tab_summary,
        EconR.string.economics_tab_planning,
    )
    val effectiveTab = tab.coerceIn(0, titles.lastIndex)
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = effectiveTab) {
            titles.forEachIndexed { index, title ->
                Tab(selected = effectiveTab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (effectiveTab) {
            0 -> TransactionsTab(state, viewModel)
            1 -> PartnersTab(state, viewModel)
            2 -> SummaryTab(state, viewModel, planning)
            else -> EconomicsPlanningTab(planning, viewModel)
        }
    }
}

@Composable
private fun PeriodChips(state: EconomicsUiState, viewModel: EconomicsViewModel) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = viewModel::setMonth, label = { Text(stringResource(R.string.period_month)) })
            AssistChip(onClick = viewModel::setLast30Days, label = { Text(stringResource(R.string.period_30d)) })
            AssistChip(onClick = viewModel::setYear, label = { Text(stringResource(R.string.period_year)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DatePickerField(stringResource(R.string.label_from), state.period.from, { viewModel.setPeriod(it, state.period.to) }, Modifier.weight(1f), allowFutureDates = false)
            DatePickerField(stringResource(R.string.label_to), state.period.to, { viewModel.setPeriod(state.period.from, it) }, Modifier.weight(1f), allowFutureDates = false)
        }
    }
}

// ==================== Transactions (inchangé + état vide actionnable E4) ====================

@Composable
private fun TransactionsTab(state: EconomicsUiState, viewModel: EconomicsViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FinancialTransaction?>(null) }
    var deleting by remember { mutableStateOf<FinancialTransaction?>(null) }
    var selling by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            PeriodChips(state, viewModel)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.transaction_add)) }
                OutlinedButton(onClick = { selling = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.sale_animal_action)) }
            }
        }
        if (state.transactions.isEmpty()) {
            item {
                Column {
                    EmptyText(stringResource(R.string.transaction_empty))
                    // E4 : état vide actionnable (aucune donnée inventée, raccourci de saisie).
                    OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.transaction_add))
                    }
                }
            }
        }
        items(state.transactions, key = { it.id }) { tx ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(tx.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            (if (tx.type == TransactionType.INCOME) "+" else "−") + Formatters.money(tx.amount, tx.currency, locale),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (tx.type == TransactionType.INCOME) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        Formatters.date(tx.transactionDate, locale) + " · " + stringResource(transactionCategoryLabel(tx.category)) +
                            (state.partners.firstOrNull { it.id == tx.partnerId }?.let { " · ${it.name}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = tx }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = tx }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        TransactionDialog(editing, state,
            onSave = { id, type, category, date, amount, label, partner, notes ->
                viewModel.saveTransaction(id, type, category, date, amount, label, partner, notes)
            },
            onDismiss = { adding = false; editing = null })
    }
    if (selling) SaleDialog(state, onSave = viewModel::recordSale, onDismiss = { selling = false })
    deleting?.let { tx ->
        ConfirmDialog(stringResource(R.string.transaction_delete), stringResource(R.string.transaction_delete_message, tx.label),
            { viewModel.deleteTransaction(tx.id) }, { deleting = null })
    }
}

@Composable
private fun TransactionDialog(
    transaction: FinancialTransaction?,
    state: EconomicsUiState,
    onSave: (String?, TransactionType, TransactionCategory, LocalDate, String, String, String?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(transaction?.type ?: TransactionType.EXPENSE) }
    var category by remember { mutableStateOf(transaction?.category ?: TransactionCategory.FEED) }
    var date by remember { mutableStateOf(transaction?.transactionDate ?: LocalDate.now()) }
    var amount by remember { mutableStateOf(transaction?.amount?.toString() ?: "") }
    var label by remember { mutableStateOf(transaction?.label ?: "") }
    var partnerId by remember { mutableStateOf(transaction?.partnerId) }
    var notes by remember { mutableStateOf(transaction?.notes ?: "") }
    var partnerPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (transaction == null) R.string.transaction_add else R.string.transaction_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == TransactionType.INCOME, { type = TransactionType.INCOME }, { Text(stringResource(R.string.type_income)) })
                    FilterChip(type == TransactionType.EXPENSE, { type = TransactionType.EXPENSE }, { Text(stringResource(R.string.type_expense)) })
                }
                Text(stringResource(R.string.transaction_category), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionCategory.entries.forEach { c ->
                        FilterChip(category == c, { category = c }, { Text(stringResource(transactionCategoryLabel(c))) })
                    }
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.transaction_amount)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.transaction_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { partnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.transaction_partner) + " : " +
                        (state.partners.firstOrNull { it.id == partnerId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.label_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(transaction?.id, type, category, date, amount, label, partnerId, notes); onDismiss() },
                enabled = amount.isNotBlank() && label.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (partnerPicker) {
        SelectorDialog(stringResource(R.string.transaction_partner), state.partners.map { it.id to it.name }, partnerId, true, { partnerId = it }, { partnerPicker = false })
    }
}

@Composable
private fun SaleDialog(state: EconomicsUiState, onSave: (String, LocalDate, String) -> Unit, onDismiss: () -> Unit) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var amount by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sale_animal_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.transaction_amount)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { animalId?.let { onSave(it, date, amount) }; onDismiss() },
                enabled = animalId != null && amount.isNotBlank()) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (picker) SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = false })
}

// ==================== Partenaires (inchangé) ====================

@Composable
private fun PartnersTab(state: EconomicsUiState, viewModel: EconomicsViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Partner?>(null) }
    var deleting by remember { mutableStateOf<Partner?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.partner_add)) } }
        if (state.partners.isEmpty()) item { EmptyText(stringResource(R.string.partner_empty)) }
        items(state.partners, key = { it.id }) { partner ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(partner.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(partnerTypeLabel(partner.type))) })
                    }
                    partner.phone?.let { InfoRow(stringResource(R.string.partner_phone), it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = partner }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = partner }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        PartnerDialog(editing, onSave = { id, name, type, phone, address -> viewModel.savePartner(id, name, type, phone, address) },
            onDismiss = { creating = false; editing = null })
    }
    deleting?.let { partner ->
        ConfirmDialog(stringResource(R.string.partner_delete), stringResource(R.string.partner_delete_message, partner.name),
            { viewModel.deletePartner(partner.id) }, { deleting = null })
    }
}

@Composable
private fun PartnerDialog(
    partner: Partner?,
    onSave: (String?, String, PartnerType, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(partner?.name ?: "") }
    var type by remember { mutableStateOf(partner?.type ?: PartnerType.OTHER) }
    var phone by remember { mutableStateOf(partner?.phone ?: "") }
    var address by remember { mutableStateOf(partner?.address ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (partner == null) R.string.partner_add else R.string.partner_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.partner_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartnerType.entries.forEach { t ->
                        FilterChip(type == t, { type = t }, { Text(stringResource(partnerTypeLabel(t))) })
                    }
                }
                OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.partner_phone)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text(stringResource(R.string.partner_address)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(partner?.id, name, type, phone, address); onDismiss() }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ==================== Synthèse (existante + sections E4 additives) ====================

@Composable
private fun SummaryTab(state: EconomicsUiState, viewModel: EconomicsViewModel, planning: PlanningUiState) {
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            PeriodChips(state, viewModel)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.econ_income), Formatters.money(state.income, state.currencyCode, locale))
                    InfoRow(stringResource(R.string.econ_expense), Formatters.money(state.expenses, state.currencyCode, locale))
                    InfoRow(stringResource(R.string.econ_margin), state.margin?.let { Formatters.money(it, state.currencyCode, locale) })
                    InfoRow(stringResource(R.string.margin_percent), state.marginPercent?.let { Formatters.number(it, locale, 1) + " %" })
                }
            }
            SectionTitle(stringResource(R.string.econ_breakdown_income))
        }
        if (state.incomeByCategory.isEmpty()) item { EmptyText(stringResource(R.string.transaction_empty)) }
        items(state.incomeByCategory, key = { "in-${it.category}" }) { row ->
            InfoRow(stringResource(transactionCategoryLabel(row.category)), Formatters.money(row.total, state.currencyCode, locale))
        }
        item { SectionTitle(stringResource(R.string.econ_breakdown_expense)) }
        if (state.expensesByCategory.isEmpty()) item { EmptyText(stringResource(R.string.transaction_empty)) }
        items(state.expensesByCategory, key = { "out-${it.category}" }) { row ->
            InfoRow(stringResource(transactionCategoryLabel(row.category)), Formatters.money(row.total, state.currencyCode, locale))
        }
        // ---- E4 : donut de répartition des dépenses (période affichée) ----
        item { SectionTitle(stringResource(EconR.string.economics_expense_donut)) }
        item {
            if (state.expensesByCategory.isEmpty()) {
                EmptyText(stringResource(R.string.transaction_empty))
            } else {
                ExpenseDonutChart(
                    slices = state.expensesByCategory.mapIndexed { index, row ->
                        DonutSlice(
                            label = stringResource(transactionCategoryLabel(row.category)),
                            value = row.total,
                            color = econChartColor(index),
                        )
                    },
                    centerLabel = stringResource(R.string.econ_expense),
                    valueFormat = { Formatters.money(it, state.currencyCode, locale) },
                )
            }
        }
        // ---- E4 : tendance recettes / dépenses (12 mois glissants, indépendant de la période) ----
        item { SectionTitle(stringResource(EconR.string.economics_trend_title)) }
        item {
            if (planning.trend.all { it.income <= 0.0 && it.expense <= 0.0 }) {
                EmptyText(stringResource(R.string.transaction_empty))
            } else {
                IncomeExpenseTrendChart(
                    points = planning.trend.map { flow ->
                        DualBarPoint(
                            label = flow.month.month.getDisplayName(TextStyle.NARROW, locale),
                            fullLabel = flow.month.month.getDisplayName(TextStyle.SHORT, locale) + " " + flow.month.year,
                            income = flow.income,
                            expense = flow.expense,
                        )
                    },
                    labelIncome = stringResource(R.string.econ_income),
                    labelExpense = stringResource(R.string.econ_expense),
                    valueFormat = { Formatters.money(it, state.currencyCode, locale) },
                    hint = stringResource(EconR.string.economics_trend_hint),
                )
            }
        }
    }
}