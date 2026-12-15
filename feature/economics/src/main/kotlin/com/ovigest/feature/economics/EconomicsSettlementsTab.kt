@file:OptIn(ExperimentalLayoutApi::class)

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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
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
import com.ovigest.core.domain.model.TransactionType
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT E6 — onglet « Créances & dettes » : suivi des règlements attendus.
 * 1) encours (à recevoir / à payer / retards / exposition nette) sur TOUT le suivi ;
 * 2) balance âgée par jours de retard (les suivis réglés en sont exclus) ;
 * 3) liste filtrable (sens, statut, partenaire, recherche) avec règlements partiels,
 *    détail/history, édition et suppression — la transaction liée n'est JAMAIS touchée ;
 * 4) soldes par partenaire.
 * Pattern EconomicsPlanningTab / EconomicsProfitabilityTab : LazyColumn + ElevatedCard +
 * InfoRow, composants partagés du design system, RTL par miroir des alignements relatifs,
 * aucune dépendance inter-features. Les dialogues sont résolus VIVANTS depuis l'état
 * (après chaque écriture, restant/statut se recalculent sans fermer le dialogue).
 */
@Composable
internal fun EconomicsSettlementsTab(state: SettlementsUiState, viewModel: EconomicsViewModel) {
    val locale = Locale.getDefault()
    var creating by remember { mutableStateOf(false) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var payingId by remember { mutableStateOf<String?>(null) }
    var deletingId by remember { mutableStateOf<String?>(null) }
    var deletingPayment by remember { mutableStateOf<Pair<String, String>?>(null) }
    var partnerFilterPicker by remember { mutableStateOf(false) }

    fun money(value: Double?): String =
        value?.let { Formatters.money(it, state.currencyCode, locale) } ?: "—"

    val detailRow = detailId?.let { id -> state.rows.firstOrNull { it.id == id } }
    val editingRow = editingId?.let { id -> state.rows.firstOrNull { it.id == id } }
    val payingRow = payingId?.let { id -> state.rows.firstOrNull { it.id == id } }
    val deletingRow = deletingId?.let { id -> state.rows.firstOrNull { it.id == id } }

    LaunchedEffect(state.errorKey) {
        if (state.errorKey != null) { delay(4000); viewModel.clearSettlementsError() }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SettlementError(state.errorKey) }

        // ==================== 1. Encours ====================
        item {
            SectionTitle(stringResource(R.string.economics_settlements_kpi_title))
            Text(
                stringResource(R.string.economics_settlements_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val summary = state.summary
        if (summary == null) {
            item { EmptyText(stringResource(R.string.economics_settlements_loading)) }
        } else {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.economics_settlements_receivable), money(summary.receivableOutstanding))
                        InfoRow(stringResource(R.string.economics_settlements_payable), money(summary.payableOutstanding))
                        InfoRow(stringResource(R.string.economics_settlements_overdue_receivable), money(summary.overdueReceivable))
                        InfoRow(stringResource(R.string.economics_settlements_overdue_payable), money(summary.overduePayable))
                        InfoRow(stringResource(R.string.economics_settlements_net), money(summary.netExposure))
                        Text(
                            stringResource(
                                R.string.economics_settlements_counts,
                                summary.openCount, summary.overdueCount, summary.settledCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ==================== 2. Balance âgée ====================
            item {
                SectionTitle(stringResource(R.string.economics_settlements_aging_title))
                Text(
                    stringResource(R.string.economics_settlements_aging_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.economics_settlements_col_bucket), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.economics_settlements_receivable), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.economics_settlements_payable), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    }
                    summary.aging.forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(stringResource(agingLabel(row.bucket)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.number(row.receivable, locale, 0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.number(row.payable, locale, 0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // ==================== 3. Saisie + filtres + liste ====================
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.economics_settlements_add))
            }
            OutlinedTextField(
                value = state.filter.query,
                onValueChange = { viewModel.setSettlementFilter(state.filter.copy(query = it)) },
                label = { Text(stringResource(R.string.economics_settlements_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.filter.direction == null, { viewModel.setSettlementFilter(state.filter.copy(direction = null)) }, { Text(stringResource(DesignR.string.all)) })
                FilterChip(state.filter.direction == SettlementDirection.RECEIVABLE, { viewModel.setSettlementFilter(state.filter.copy(direction = SettlementDirection.RECEIVABLE)) }, { Text(stringResource(R.string.economics_settlement_receivable)) })
                FilterChip(state.filter.direction == SettlementDirection.PAYABLE, { viewModel.setSettlementFilter(state.filter.copy(direction = SettlementDirection.PAYABLE)) }, { Text(stringResource(R.string.economics_settlement_payable)) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.filter.status == null, { viewModel.setSettlementFilter(state.filter.copy(status = null)) }, { Text(stringResource(DesignR.string.all)) })
                FilterChip(state.filter.status == SettlementStatus.OVERDUE, { viewModel.setSettlementFilter(state.filter.copy(status = SettlementStatus.OVERDUE)) }, { Text(stringResource(R.string.economics_status_overdue)) })
                FilterChip(state.filter.status == SettlementStatus.DUE_SOON, { viewModel.setSettlementFilter(state.filter.copy(status = SettlementStatus.DUE_SOON)) }, { Text(stringResource(R.string.economics_status_due_soon)) })
                FilterChip(state.filter.status == SettlementStatus.OPEN, { viewModel.setSettlementFilter(state.filter.copy(status = SettlementStatus.OPEN)) }, { Text(stringResource(R.string.economics_status_open)) })
                FilterChip(state.filter.status == SettlementStatus.SETTLED, { viewModel.setSettlementFilter(state.filter.copy(status = SettlementStatus.SETTLED)) }, { Text(stringResource(R.string.economics_status_settled)) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { partnerFilterPicker = true }, label = {
                    Text(
                        stringResource(DesignR.string.partner_name) + " : " +
                            (state.partnerNames[state.filter.partnerId] ?: stringResource(DesignR.string.all)),
                    )
                })
                if (state.filter.isActive) {
                    TextButton(onClick = viewModel::resetSettlementFilter) { Text(stringResource(R.string.economics_filter_reset)) }
                }
            }
            if (state.filter.isActive) {
                Text(
                    stringResource(R.string.economics_settlements_filter_caption),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.filteredRows.isEmpty()) {
            item {
                EmptyText(
                    stringResource(
                        if (state.rows.isEmpty()) R.string.economics_settlements_empty
                        else R.string.economics_settlements_filter_empty,
                    ),
                )
            }
        }
        items(state.filteredRows, key = { it.id }) { row ->
            SettlementCard(
                row = row,
                state = state,
                locale = locale,
                onPay = { payingId = row.id },
                onDetail = { detailId = row.id },
            )
        }

        // ==================== 4. Soldes par partenaire ====================
        if (summary != null) {
            item { SectionTitle(stringResource(R.string.economics_settlements_balances_title)) }
            if (summary.partnerBalances.isEmpty()) {
                item { EmptyText(stringResource(R.string.economics_settlements_balances_empty)) }
            }
            items(summary.partnerBalances, key = { "bal-${it.partnerId}" }) { balance ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            state.partnerNames[balance.partnerId] ?: balance.partnerId,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(
                                R.string.economics_partner_outstanding,
                                money(balance.receivable),
                                money(balance.payable),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (balance.overdueCount > 0) {
                            Text(
                                stringResource(R.string.economics_settlements_balance_overdue, balance.overdueCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    // ==================== Dialogues ====================
    if (creating || editingRow != null) {
        SettlementDialog(
            existing = editingRow,
            state = state,
            onCreate = { direction, partner, transaction, label, amount, due, notes ->
                viewModel.addSettlement(direction, partner, transaction, label, amount, due, notes)
            },
            onUpdate = { id, label, amount, due, notes -> viewModel.updateSettlement(id, label, amount, due, notes) },
            onDismiss = { creating = false; editingId = null },
        )
    }
    detailRow?.let { row ->
        SettlementDetailDialog(
            row = row,
            state = state,
            locale = locale,
            onPay = { payingId = row.id },
            onEdit = { editingId = row.id },
            onDelete = { deletingId = row.id },
            onDeletePayment = { payment -> deletingPayment = row.id to payment.id },
            onDismiss = { detailId = null },
        )
    }
    payingRow?.let { row ->
        PaymentDialog(
            row = row,
            today = state.today,
            onSave = { date, amount, method, note -> viewModel.recordPayment(row.id, date, amount, method, note) },
            onDismiss = { payingId = null },
        )
    }
    deletingRow?.let { row ->
        ConfirmDialog(
            stringResource(R.string.economics_settlement_delete),
            stringResource(R.string.economics_settlement_delete_message, row.label),
            { viewModel.deleteSettlement(row.id); detailId = null },
            { deletingId = null },
        )
    }
    deletingPayment?.let { (settlementId, paymentId) ->
        val row = state.rows.firstOrNull { it.id == settlementId }
        val payment = row?.payments?.firstOrNull { it.id == paymentId }
        if (row != null && payment != null) {
            ConfirmDialog(
                stringResource(R.string.economics_settlement_payment_delete),
                stringResource(
                    R.string.economics_settlement_payment_delete_message,
                    Formatters.money(payment.amount, state.currencyCode, locale),
                    Formatters.date(payment.date, locale),
                ),
                { viewModel.deletePayment(settlementId, paymentId) },
                { deletingPayment = null },
            )
        } else {
            deletingPayment = null
        }
    }
    if (partnerFilterPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.partner_name),
            options = state.partners.map { it.id to it.name },
            selectedId = state.filter.partnerId,
            allowNone = true,
            onSelect = { viewModel.setSettlementFilter(state.filter.copy(partnerId = it)) },
            onDismiss = { partnerFilterPicker = false },
        )
    }
}

// ==================== Carte de suivi ====================

@Composable
private fun SettlementCard(
    row: SettlementRow,
    state: SettlementsUiState,
    locale: Locale,
    onPay: () -> Unit,
    onDetail: () -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(statusLabel(row.status)), color = statusColor(row.status)) },
                )
            }
            Text(
                (state.partnerNames[row.partnerId] ?: row.partnerId) + " · " +
                    stringResource(directionLabel(row.direction)) + " · " +
                    Formatters.date(row.dueDate, locale),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                row.daysOverdue != null -> Text(
                    stringResource(R.string.economics_settlement_overdue_days, row.daysOverdue),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                row.daysUntilDue == 0L -> Text(
                    stringResource(R.string.economics_settlement_due_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                row.daysUntilDue != null -> Text(
                    stringResource(R.string.economics_settlement_due_in, row.daysUntilDue),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { (row.paidAmount / row.totalAmount).coerceIn(0.0, 1.0).toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = if (row.status == SettlementStatus.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(
                    R.string.economics_settlement_progress,
                    Formatters.money(row.paidAmount, state.currencyCode, locale),
                    Formatters.money(row.totalAmount, state.currencyCode, locale),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InfoRow(
                stringResource(R.string.economics_settlement_remaining),
                Formatters.money(row.remainingAmount, state.currencyCode, locale),
            )
            row.transactionId?.let { id ->
                val tx = state.transactionsById[id]
                Text(
                    if (tx != null) {
                        stringResource(R.string.economics_settlement_linked, tx.label, Formatters.date(tx.transactionDate, locale))
                    } else {
                        stringResource(R.string.economics_settlement_link_missing)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (row.status != SettlementStatus.SETTLED) {
                    TextButton(onClick = onPay) {
                        Text(
                            stringResource(
                                if (row.direction == SettlementDirection.RECEIVABLE) R.string.economics_settlement_payment_receive
                                else R.string.economics_settlement_payment_pay,
                            ),
                        )
                    }
                }
                TextButton(onClick = onDetail) { Text(stringResource(R.string.economics_settlement_detail)) }
            }
        }
    }
}

// ==================== Dialogue création / édition ====================

@Composable
private fun SettlementDialog(
    existing: SettlementRow?,
    state: SettlementsUiState,
    onCreate: (SettlementDirection, String?, String?, String, String, LocalDate, String) -> Unit,
    onUpdate: (String, String, String, LocalDate, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = Locale.getDefault()
    var direction by remember { mutableStateOf(existing?.direction ?: SettlementDirection.RECEIVABLE) }
    var partnerId by remember { mutableStateOf(existing?.partnerId) }
    var transactionId by remember { mutableStateOf(existing?.transactionId) }
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var amount by remember { mutableStateOf(existing?.totalAmount?.toString() ?: "") }
    var dueDate by remember { mutableStateOf(existing?.dueDate ?: state.today) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var partnerPicker by remember { mutableStateOf(false) }
    var linkPicker by remember { mutableStateOf(false) }
    val linkOptions = state.linkableTransactions.filter { it.partnerId == partnerId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.economics_settlements_add else R.string.economics_settlement_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existing == null) {
                    Text(stringResource(R.string.economics_settlement_direction), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(direction == SettlementDirection.RECEIVABLE, { direction = SettlementDirection.RECEIVABLE }, { Text(stringResource(R.string.economics_settlement_receivable)) })
                        FilterChip(direction == SettlementDirection.PAYABLE, { direction = SettlementDirection.PAYABLE }, { Text(stringResource(R.string.economics_settlement_payable)) })
                    }
                    OutlinedButton(onClick = { partnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.economics_settlement_partner) + " : " +
                                (state.partnerNames[partnerId] ?: stringResource(DesignR.string.none)),
                        )
                    }
                    OutlinedButton(
                        onClick = { linkPicker = true },
                        enabled = partnerId != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.economics_settlement_link) + " : " +
                                (state.linkableTransactions.firstOrNull { it.id == transactionId }?.label
                                    ?: stringResource(DesignR.string.none)),
                        )
                    }
                } else {
                    InfoRow(stringResource(R.string.economics_settlement_partner), state.partnerNames[existing.partnerId] ?: existing.partnerId)
                    InfoRow(stringResource(R.string.economics_settlement_direction), stringResource(directionLabel(existing.direction)))
                }
                OutlinedTextField(
                    label, { label = it },
                    label = { Text(stringResource(R.string.economics_settlement_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(stringResource(R.string.economics_settlement_total)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DatePickerField(stringResource(R.string.economics_settlement_due), dueDate, { dueDate = it })
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text(stringResource(DesignR.string.label_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (existing == null) onCreate(direction, partnerId, transactionId, label, amount, dueDate, notes)
                    else onUpdate(existing.id, label, amount, dueDate, notes)
                    onDismiss()
                },
                enabled = label.isNotBlank() && amount.isNotBlank() && (existing != null || partnerId != null),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (partnerPicker) {
        SelectorDialog(
            title = stringResource(R.string.economics_settlement_partner),
            options = state.partners.map { it.id to it.name },
            selectedId = partnerId,
            allowNone = false,
            onSelect = { selected ->
                partnerId = selected
                val linked = state.linkableTransactions.firstOrNull { it.id == transactionId }
                if (linked != null && linked.partnerId != selected) transactionId = null
            },
            onDismiss = { partnerPicker = false },
        )
    }
    if (linkPicker) {
        SelectorDialog(
            title = stringResource(R.string.economics_settlement_link),
            options = linkOptions.map { tx ->
                tx.id to (tx.label + " · " + Formatters.date(tx.transactionDate, locale) + " · " + Formatters.money(tx.amount, state.currencyCode, locale))
            },
            selectedId = transactionId,
            allowNone = true,
            onSelect = { id ->
                transactionId = id
                val tx = id?.let { selected -> linkOptions.firstOrNull { it.id == selected } }
                if (tx != null) {
                    label = tx.label
                    amount = tx.amount.toString()
                    direction = if (tx.type == TransactionType.INCOME) SettlementDirection.RECEIVABLE else SettlementDirection.PAYABLE
                }
            },
            onDismiss = { linkPicker = false },
        )
    }
}

// ==================== Dialogue détail (historique des règlements) ====================

@Composable
private fun SettlementDetailDialog(
    row: SettlementRow,
    state: SettlementsUiState,
    locale: Locale,
    onPay: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDeletePayment: (SettlementPaymentUi) -> Unit,
    onDismiss: () -> Unit,
) {
    fun money(value: Double): String = Formatters.money(value, state.currencyCode, locale)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InfoRow(stringResource(R.string.economics_settlement_partner), state.partnerNames[row.partnerId] ?: row.partnerId)
                InfoRow(stringResource(R.string.economics_settlement_direction), stringResource(directionLabel(row.direction)))
                InfoRow(stringResource(R.string.economics_settlements_status), stringResource(statusLabel(row.status)))
                InfoRow(stringResource(R.string.economics_settlement_due), Formatters.date(row.dueDate, locale))
                row.createdDate?.let { InfoRow(stringResource(R.string.economics_settlement_created), Formatters.date(it, locale)) }
                InfoRow(stringResource(R.string.economics_settlement_total), money(row.totalAmount))
                InfoRow(stringResource(R.string.economics_settlement_paid), money(row.paidAmount))
                InfoRow(stringResource(R.string.economics_settlement_remaining), money(row.remainingAmount))
                row.notes?.let { InfoRow(stringResource(DesignR.string.label_notes), it) }
                row.transactionId?.let { id ->
                    val tx = state.transactionsById[id]
                    InfoRow(
                        stringResource(R.string.economics_settlement_link),
                        if (tx != null) tx.label + " · " + Formatters.date(tx.transactionDate, locale)
                        else stringResource(R.string.economics_settlement_link_missing),
                    )
                }
                SectionTitle(stringResource(R.string.economics_settlement_payments_title, row.payments.size))
                if (row.payments.isEmpty()) {
                    EmptyText(stringResource(R.string.economics_settlement_payments_empty))
                }
                row.payments.forEach { payment ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                Formatters.date(payment.date, locale) + " · " + money(payment.amount),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val detail = listOfNotNull(payment.method, payment.note).joinToString(" · ")
                            if (detail.isNotEmpty()) {
                                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = { onDeletePayment(payment) }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onEdit) { Text(stringResource(DesignR.string.edit)) }
                    TextButton(onClick = onDelete) { Text(stringResource(DesignR.string.delete)) }
                }
            }
        },
        confirmButton = {
            if (row.status != SettlementStatus.SETTLED) {
                TextButton(onClick = onPay) {
                    Text(
                        stringResource(
                            if (row.direction == SettlementDirection.RECEIVABLE) R.string.economics_settlement_payment_receive
                            else R.string.economics_settlement_payment_pay,
                        ),
                    )
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

// ==================== Dialogue règlement ====================

@Composable
private fun PaymentDialog(
    row: SettlementRow,
    today: LocalDate,
    onSave: (LocalDate, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(today) }
    var amount by remember { mutableStateOf(row.remainingAmount.toString()) }
    var method by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (row.direction == SettlementDirection.RECEIVABLE) R.string.economics_settlement_payment_receive
                    else R.string.economics_settlement_payment_pay,
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.label, style = MaterialTheme.typography.bodyMedium)
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(stringResource(R.string.economics_settlement_payment_amount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    method, { method = it },
                    label = { Text(stringResource(R.string.economics_settlement_payment_method)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    note, { note = it },
                    label = { Text(stringResource(R.string.economics_settlement_payment_note)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(date, amount, method, note); onDismiss() },
                enabled = amount.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

// ==================== Libellés / couleurs / erreurs ====================

@Composable
private fun statusLabel(status: SettlementStatus): Int = when (status) {
    SettlementStatus.OVERDUE -> R.string.economics_status_overdue
    SettlementStatus.DUE_SOON -> R.string.economics_status_due_soon
    SettlementStatus.OPEN -> R.string.economics_status_open
    SettlementStatus.SETTLED -> R.string.economics_status_settled
}

@Composable
private fun statusColor(status: SettlementStatus): Color = when (status) {
    SettlementStatus.OVERDUE -> MaterialTheme.colorScheme.error
    SettlementStatus.DUE_SOON -> MaterialTheme.colorScheme.tertiary
    SettlementStatus.OPEN -> MaterialTheme.colorScheme.onSurfaceVariant
    SettlementStatus.SETTLED -> MaterialTheme.colorScheme.primary
}

@Composable
private fun directionLabel(direction: SettlementDirection): Int = when (direction) {
    SettlementDirection.RECEIVABLE -> R.string.economics_settlement_receivable
    SettlementDirection.PAYABLE -> R.string.economics_settlement_payable
}

@Composable
private fun agingLabel(bucket: AgingBucket): Int = when (bucket) {
    AgingBucket.NOT_DUE -> R.string.economics_aging_not_due
    AgingBucket.DAYS_1_30 -> R.string.economics_aging_1_30
    AgingBucket.DAYS_31_60 -> R.string.economics_aging_31_60
    AgingBucket.DAYS_61_90 -> R.string.economics_aging_61_90
    AgingBucket.OVER_90 -> R.string.economics_aging_over_90
}

/** Erreurs du suivi (clés locales E6), sinon délégation au traducteur partagé (pattern PlanningError). */
@Composable
private fun SettlementError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "economics_error_amount" -> SettlementModuleError(R.string.economics_error_amount)
        "economics_error_label" -> SettlementModuleError(R.string.economics_error_label)
        "economics_error_partner_required" -> SettlementModuleError(R.string.economics_error_partner_required)
        "economics_error_settlement_exists" -> SettlementModuleError(R.string.economics_error_settlement_exists)
        "economics_error_payment_exceeds" -> SettlementModuleError(R.string.economics_error_payment_exceeds)
        "economics_error_payment_future" -> SettlementModuleError(R.string.economics_error_payment_future)
        "economics_error_already_settled" -> SettlementModuleError(R.string.economics_error_already_settled)
        "economics_error_total_below_paid" -> SettlementModuleError(R.string.economics_error_total_below_paid)
        "economics_error_settlement_limit" -> SettlementModuleError(R.string.economics_error_settlement_limit)
        "economics_error_payment_limit" -> SettlementModuleError(R.string.economics_error_payment_limit)
        else -> ErrorText(errorKey)
    }
}

@Composable
private fun SettlementModuleError(res: Int) {
    Text(
        stringResource(res),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}