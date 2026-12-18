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
 * E5 — onglet Rentabilité (moteur EconomicsAnalytics activé), filtres/recherche de la liste
 * (EconomicsFilters activé), ledger par partenaire, liaison animal/lot + paiement à la saisie.
 * E6 — onglet Créances & dettes (suivi des règlements, balance âgée, projection enrichie) ;
 * les encours par partenaire apparaissent aussi sur les cartes de l'onglet Partenaires.
 * E7 — intégrité multi-devises : totaux en devise active uniquement, bandeau et section
 * « Devises de la période » (détail par devise + conversion à taux saisis, ESTIMÉE),
 * choix de la devise à la CRÉATION d'une transaction (figée à l'édition).
 * E8 — onglet « Coûts & marges » (indice 6, AJOUTÉ en fin) : valorisation réelle du stock
 * et de la consommation (CMP des achats réels), marges brutes réelles par lot, coût
 * aliment/kg gain, prix plancher/kg gain, rapprochement achats ↔ consommation.
 * Les onglets historiques et leurs fonctions sont STRICTEMENT préservés (indices inchangés).
 */
@Composable
fun EconomicsScreen(viewModel: EconomicsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val planning by viewModel.planning.collectAsStateWithLifecycle()
    val profitability by viewModel.profitability.collectAsStateWithLifecycle()
    val settlements by viewModel.settlements.collectAsStateWithLifecycle()
    val costs by viewModel.costs.collectAsStateWithLifecycle()
    // E4 : l'onglet survit à la rotation / au changement de langue (pattern ProductionScreen).
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(
        R.string.econ_tab_transactions,
        R.string.econ_tab_partners,
        R.string.econ_tab_summary,
        EconR.string.economics_tab_profitability,
        EconR.string.economics_tab_planning,
        EconR.string.economics_tab_settlements,
        EconR.string.economics_tab_costs,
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
            1 -> PartnersTab(state, viewModel, settlements)
            2 -> SummaryTab(state, viewModel, planning)
            3 -> EconomicsProfitabilityTab(profitability, viewModel)
            4 -> EconomicsPlanningTab(planning, viewModel)
            5 -> EconomicsSettlementsTab(settlements, viewModel)
            else -> EconomicsCostsTab(costs, viewModel)
        }
    }
}

/** Sélecteur de période partagé (Synthèse, Transactions, Rentabilité — E5 : réutilisé, pas dupliqué). */
@Composable
internal fun PeriodChips(period: Period, viewModel: EconomicsViewModel) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = viewModel::setMonth, label = { Text(stringResource(R.string.period_month)) })
            AssistChip(onClick = viewModel::setLast30Days, label = { Text(stringResource(R.string.period_30d)) })
            AssistChip(onClick = viewModel::setYear, label = { Text(stringResource(R.string.period_year)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DatePickerField(stringResource(R.string.label_from), period.from, { viewModel.setPeriod(it, period.to) }, Modifier.weight(1f), allowFutureDates = false)
            DatePickerField(stringResource(R.string.label_to), period.to, { viewModel.setPeriod(period.from, it) }, Modifier.weight(1f), allowFutureDates = false)
        }
    }
}

// ==================== Transactions (inchangé + filtres E5 + liaison E5) ====================

@Composable
private fun TransactionsTab(state: EconomicsUiState, viewModel: EconomicsViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FinancialTransaction?>(null) }
    var deleting by remember { mutableStateOf<FinancialTransaction?>(null) }
    var selling by remember { mutableStateOf(false) }
    var categoryFilterPicker by remember { mutableStateOf(false) }
    var partnerFilterPicker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            PeriodChips(state.period, viewModel)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.transaction_add)) }
                OutlinedButton(onClick = { selling = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.sale_animal_action)) }
            }
            // ---- E5 : filtres combinables (moteur EconomicsFilters activé) ----
            OutlinedTextField(
                value = state.filter.query,
                onValueChange = { viewModel.setFilter(state.filter.copy(query = it)) },
                label = { Text(stringResource(EconR.string.economics_filter_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.filter.type == null, { viewModel.setFilter(state.filter.copy(type = null)) }, { Text(stringResource(R.string.all)) })
                FilterChip(state.filter.type == TransactionType.INCOME, { viewModel.setFilter(state.filter.copy(type = TransactionType.INCOME)) }, { Text(stringResource(R.string.type_income)) })
                FilterChip(state.filter.type == TransactionType.EXPENSE, { viewModel.setFilter(state.filter.copy(type = TransactionType.EXPENSE)) }, { Text(stringResource(R.string.type_expense)) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { categoryFilterPicker = true }, label = {
                    Text(
                        stringResource(R.string.transaction_category) + " : " +
                            (state.filter.category?.let { stringResource(transactionCategoryLabel(it)) } ?: stringResource(R.string.all)),
                    )
                })
                AssistChip(onClick = { partnerFilterPicker = true }, label = {
                    Text(
                        stringResource(R.string.partner_name) + " : " +
                            (state.partners.firstOrNull { it.id == state.filter.partnerId }?.name ?: stringResource(R.string.all)),
                    )
                })
                if (state.filter.isActive) {
                    TextButton(onClick = viewModel::resetFilter) { Text(stringResource(EconR.string.economics_filter_reset)) }
                }
            }
            if (state.filter.isActive) {
                Text(
                    stringResource(EconR.string.economics_filter_caption),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // ---- E7 : bandeau devises étrangères (totaux en devise active uniquement) ----
            if (state.foreignFlows.isNotEmpty()) {
                Text(
                    stringResource(
                        EconR.string.economics_transactions_foreign_note,
                        state.foreignFlows.sumOf { it.count },
                        state.currencyCode,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        if (state.filteredTransactions.isEmpty()) {
            item {
                Column {
                    EmptyText(
                        stringResource(
                            if (state.transactions.isEmpty()) R.string.transaction_empty else EconR.string.economics_filter_empty,
                        ),
                    )
                    // E4 : état vide actionnable (aucune donnée inventée, raccourci de saisie).
                    if (state.transactions.isEmpty()) {
                        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.transaction_add))
                        }
                    }
                }
            }
        }
        items(state.filteredTransactions, key = { it.id }) { tx ->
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
                    // ---- E5 : sujet lié (animal / lot) + mode de paiement ----
                    val linked = buildList {
                        tx.animalId?.let { id -> add(state.codes[id] ?: id) }
                        tx.lotId?.let { id -> add(state.lots.firstOrNull { it.first == id }?.second ?: id) }
                        tx.paymentMethod?.let { add(it) }
                    }
                    if (linked.isNotEmpty()) {
                        Text(
                            linked.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
            onSave = { id, type, category, date, amount, label, partner, notes, animal, lot, payment, currency ->
                viewModel.saveTransaction(id, type, category, date, amount, label, partner, notes, animal, lot, payment, currency)
            },
            onDismiss = { adding = false; editing = null })
    }
    if (selling) SaleDialog(state, onSave = viewModel::recordSale, onDismiss = { selling = false })
    deleting?.let { tx ->
        ConfirmDialog(stringResource(R.string.transaction_delete), stringResource(R.string.transaction_delete_message, tx.label),
            { viewModel.deleteTransaction(tx.id) }, { deleting = null })
    }
    if (categoryFilterPicker) {
        SelectorDialog(
            title = stringResource(R.string.transaction_category),
            options = TransactionCategory.entries.map { it.name to stringResource(transactionCategoryLabel(it)) },
            selectedId = state.filter.category?.name,
            allowNone = true,
            onSelect = { name ->
                viewModel.setFilter(state.filter.copy(category = name?.let { runCatching { TransactionCategory.valueOf(it) }.getOrNull() }))
            },
            onDismiss = { categoryFilterPicker = false },
        )
    }
    if (partnerFilterPicker) {
        SelectorDialog(
            title = stringResource(R.string.transaction_partner),
            options = state.partners.map { it.id to it.name },
            selectedId = state.filter.partnerId,
            allowNone = true,
            onSelect = { viewModel.setFilter(state.filter.copy(partnerId = it)) },
            onDismiss = { partnerFilterPicker = false },
        )
    }
}

@Composable
private fun TransactionDialog(
    transaction: FinancialTransaction?,
    state: EconomicsUiState,
    onSave: (String?, TransactionType, TransactionCategory, LocalDate, String, String, String?, String, String?, String?, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(transaction?.type ?: TransactionType.EXPENSE) }
    var category by remember { mutableStateOf(transaction?.category ?: TransactionCategory.FEED) }
    var date by remember { mutableStateOf(transaction?.transactionDate ?: LocalDate.now()) }
    var amount by remember { mutableStateOf(transaction?.amount?.toString() ?: "") }
    var label by remember { mutableStateOf(transaction?.label ?: "") }
    var partnerId by remember { mutableStateOf(transaction?.partnerId) }
    var notes by remember { mutableStateOf(transaction?.notes ?: "") }
    // E5 : liaison animal/lot + mode de paiement (initialisés depuis la transaction éditée).
    var animalId by remember { mutableStateOf(transaction?.animalId) }
    var lotId by remember { mutableStateOf(transaction?.lotId) }
    var paymentMethod by remember { mutableStateOf(transaction?.paymentMethod ?: "") }
    // E7 : devise choisie à la création (défaut = devise active) ; figée à l'édition.
    var currency by remember { mutableStateOf(transaction?.currency ?: state.currencyCode) }
    var currencyPicker by remember { mutableStateOf(false) }
    var partnerPicker by remember { mutableStateOf(false) }
    var animalPicker by remember { mutableStateOf(false) }
    var lotPicker by remember { mutableStateOf(false) }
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
                // ---- E7 : devise de la transaction (création : choix ; édition : figée) ----
                if (transaction == null) {
                    OutlinedButton(onClick = { currencyPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(EconR.string.economics_transaction_currency) + " : " + currency)
                    }
                } else {
                    Text(
                        stringResource(EconR.string.economics_transaction_currency_fixed, transaction.currency),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.transaction_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { partnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.transaction_partner) + " : " +
                        (state.partners.firstOrNull { it.id == partnerId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { animalPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(EconR.string.economics_transaction_animal) + " : " +
                        (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(EconR.string.economics_transaction_lot) + " : " +
                        (state.lots.firstOrNull { it.first == lotId }?.second ?: stringResource(R.string.none)))
                }
                OutlinedTextField(paymentMethod, { paymentMethod = it }, label = { Text(stringResource(EconR.string.economics_transaction_payment)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.label_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(transaction?.id, type, category, date, amount, label, partnerId, notes, animalId, lotId, paymentMethod, currency); onDismiss() },
                enabled = amount.isNotBlank() && label.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (partnerPicker) {
        SelectorDialog(stringResource(R.string.transaction_partner), state.partners.map { it.id to it.name }, partnerId, true, { partnerId = it }, { partnerPicker = false })
    }
    if (animalPicker) {
        SelectorDialog(stringResource(EconR.string.economics_transaction_animal), state.animals, animalId, true, { animalId = it }, { animalPicker = false })
    }
    if (lotPicker) {
        SelectorDialog(stringResource(EconR.string.economics_transaction_lot), state.lots, lotId, true, { lotId = it }, { lotPicker = false })
    }
    if (currencyPicker) {
        SelectorDialog(
            title = stringResource(EconR.string.economics_transaction_currency),
            options = CurrencyCatalog.supported.map { it.code to it.code },
            selectedId = currency,
            allowNone = false,
            onSelect = { code -> code?.let { currency = it } },
            onDismiss = { currencyPicker = false },
        )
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

// ==================== Partenaires (inchangé + ledger E5 + encours E6) ====================

@Composable
private fun PartnersTab(state: EconomicsUiState, viewModel: EconomicsViewModel, settlements: SettlementsUiState) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Partner?>(null) }
    var deleting by remember { mutableStateOf<Partner?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.partner_add)) }
            // E6 : caption honnête — flux cumulés ici ; créances/dettes dans l'onglet dédié.
            Text(
                stringResource(EconR.string.economics_ledger_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.partners.isEmpty()) item { EmptyText(stringResource(R.string.partner_empty)) }
        items(state.partners, key = { it.id }) { partner ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(partner.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(partnerTypeLabel(partner.type))) })
                    }
                    partner.phone?.let { InfoRow(stringResource(R.string.partner_phone), it) }
                    // ---- E5 : ledger des flux (historique complet, moteur E1 activé) ----
                    val ledger = state.partnerLedgers.firstOrNull { it.partnerId == partner.id }
                    if (ledger != null && ledger.transactionCount > 0) {
                        InfoRow(stringResource(R.string.econ_income), Formatters.money(ledger.income, state.currencyCode, locale))
                        InfoRow(stringResource(R.string.econ_expense), Formatters.money(ledger.expenses, state.currencyCode, locale))
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(
                                stringResource(EconR.string.economics_ledger_net),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                Formatters.money(ledger.net, state.currencyCode, locale),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (ledger.net < 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            stringResource(
                                EconR.string.economics_ledger_count,
                                ledger.transactionCount,
                                ledger.lastTransactionDate?.let { Formatters.date(it, locale) } ?: "—",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            stringResource(EconR.string.economics_ledger_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // ---- E6 : encours de règlements (créances/dettes non réglées) ----
                    val balance = settlements.summary?.partnerBalances?.firstOrNull { it.partnerId == partner.id }
                    if (balance != null && (balance.receivable > 0.0 || balance.payable > 0.0)) {
                        Text(
                            stringResource(
                                EconR.string.economics_partner_outstanding,
                                Formatters.money(balance.receivable, state.currencyCode, locale),
                                Formatters.money(balance.payable, state.currencyCode, locale),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (balance.overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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

// ==================== Synthèse (existante + sections E4 additives, inchangée) ====================

@Composable
private fun SummaryTab(state: EconomicsUiState, viewModel: EconomicsViewModel, planning: PlanningUiState) {
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            PeriodChips(state.period, viewModel)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.econ_income), Formatters.money(state.income, state.currencyCode, locale))
                    InfoRow(stringResource(R.string.econ_expense), Formatters.money(state.expenses, state.currencyCode, locale))
                    InfoRow(stringResource(R.string.econ_margin), state.margin?.let { Formatters.money(it, state.currencyCode, locale) })
                    InfoRow(stringResource(R.string.margin_percent), state.marginPercent?.let { Formatters.number(it, locale, 1) + " %" })
                }
            }
            // ---- E7 : détail des devises étrangères + conversion à taux saisis (estimée) ----
            CurrencyIntegritySection(state, viewModel)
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