package com.ovigest.feature.economics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT E7 — section « Devises de la période » de la Synthèse.
 *
 * Masquée si la période est mono-devise (cas nominal : aucun changement visuel).
 * Sinon :
 * 1) détail honnête des flux par devise ÉTRANGÈRE (montants dans leur devise d'origine,
 *    jamais additionnés à la devise active) ;
 * 2) conversion OPTIONNELLE à taux saisis et datés (EconomicsPreferences, artefacts
 *    locaux) : interrupteur persistant, détail transparent montant × taux = converti,
 *    totaux convertis badge « Estimé » — affichés UNIQUEMENT quand tous les taux sont
 *    saisis (jamais de total partiel présenté comme complet) ;
 * 3) édition/retrait des taux, erreurs locales auto-effacées (pattern PlanningError).
 *
 * Aucune écriture comptable : la conversion est une estimation indicative locale.
 * Pattern EconomicsProfitabilityTab : composants partagés du design system, RTL par
 * miroir des alignements relatifs, aucune dépendance inter-features.
 */
@Composable
internal fun CurrencyIntegritySection(state: EconomicsUiState, viewModel: EconomicsViewModel) {
    val flows = state.foreignFlows
    if (flows.isEmpty()) return
    val locale = Locale.getDefault()
    val currencyError by viewModel.currencyError.collectAsStateWithLifecycle()
    var rateDialogCurrency by remember { mutableStateOf<String?>(null) }
    var removingRate by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currencyError) {
        if (currencyError != null) { delay(4000); viewModel.clearCurrencyError() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.economics_currency_title))
        CurrencyError(currencyError)
        Text(
            stringResource(R.string.economics_currency_hint, state.currencyCode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        flows.forEach { flow ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(flow.currency, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(R.string.economics_currency_count, flow.count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    InfoRow(stringResource(DesignR.string.econ_income), Formatters.money(flow.income, flow.currency, locale))
                    InfoRow(stringResource(DesignR.string.econ_expense), Formatters.money(flow.expenses, flow.currency, locale))
                }
            }
        }

        val conversion = state.conversion
        if (conversion != null) {
            SectionTitle(stringResource(R.string.economics_currency_conversion_title))
            Text(
                stringResource(R.string.economics_currency_conversion_hint, state.currencyCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.economics_currency_show_converted),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = state.showConvertedTotals, onCheckedChange = viewModel::setShowConvertedTotals)
            }
            if (conversion.missingCurrencies.isNotEmpty()) {
                Text(
                    stringResource(R.string.economics_currency_missing_rates, conversion.missingCurrencies.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            conversion.lines.forEach { line ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(
                                R.string.economics_currency_rate_line,
                                line.rate.currency,
                                Formatters.number(line.rate.rate, locale, 4),
                                state.currencyCode,
                                Formatters.date(line.rate.date, locale),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        InfoRow(
                            stringResource(R.string.economics_currency_converted_income),
                            Formatters.money(line.convertedIncome, state.currencyCode, locale),
                        )
                        InfoRow(
                            stringResource(R.string.economics_currency_converted_expenses),
                            Formatters.money(line.convertedExpenses, state.currencyCode, locale),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { rateDialogCurrency = line.rate.currency }) {
                                Text(stringResource(R.string.economics_currency_rate_edit))
                            }
                            TextButton(onClick = { removingRate = line.rate.currency }) {
                                Text(stringResource(R.string.economics_currency_rate_remove))
                            }
                        }
                    }
                }
            }
            conversion.missingCurrencies.forEach { code ->
                OutlinedButton(onClick = { rateDialogCurrency = code }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.economics_currency_rate_set) + " : " + code)
                }
            }
            if (state.showConvertedTotals && conversion.isComplete) {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.economics_currency_converted_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.estimated_badge)) })
                        }
                        InfoRow(
                            stringResource(DesignR.string.econ_income),
                            conversion.convertedIncome?.let { Formatters.money(it, state.currencyCode, locale) },
                        )
                        InfoRow(
                            stringResource(DesignR.string.econ_expense),
                            conversion.convertedExpenses?.let { Formatters.money(it, state.currencyCode, locale) },
                        )
                        InfoRow(
                            stringResource(R.string.economics_currency_converted_margin),
                            conversion.convertedMargin?.let { Formatters.money(it, state.currencyCode, locale) },
                        )
                    }
                }
            }
        }
    }

    rateDialogCurrency?.let { code ->
        FxRateDialog(
            currency = code,
            activeCurrency = state.currencyCode,
            existing = state.fxRates.firstOrNull { it.currency == code },
            onSave = { rateText, date -> viewModel.setFxRate(code, rateText, date) },
            onDismiss = { rateDialogCurrency = null },
        )
    }
    removingRate?.let { code ->
        ConfirmDialog(
            stringResource(R.string.economics_currency_rate_remove_title),
            stringResource(R.string.economics_currency_rate_remove_message, code),
            { viewModel.removeFxRate(code) },
            { removingRate = null },
        )
    }
}

/** Saisie/édition d'un taux (fait daté ≤ aujourd'hui, montant fini > 0 — garde ViewModel). */
@Composable
private fun FxRateDialog(
    currency: String,
    activeCurrency: String,
    existing: FxRateUi?,
    onSave: (String, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var rate by remember { mutableStateOf(existing?.rate?.toString() ?: "") }
    var date by remember { mutableStateOf(existing?.date ?: LocalDate.now()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.economics_currency_rate_dialog_title, currency, activeCurrency)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    rate, { rate = it },
                    label = { Text(stringResource(R.string.economics_currency_rate_label, currency, activeCurrency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DatePickerField(
                    stringResource(R.string.economics_currency_rate_date),
                    date,
                    { date = it },
                    allowFutureDates = false,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(rate, date); onDismiss() }, enabled = rate.isNotBlank()) {
                Text(stringResource(DesignR.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

/** Erreurs locales de la section (clés E7), sinon délégation au traducteur partagé. */
@Composable
private fun CurrencyError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "economics_error_rate" -> Text(
            stringResource(R.string.economics_error_rate),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        "economics_error_rate_future" -> Text(
            stringResource(R.string.economics_error_rate_future),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        else -> ErrorText(errorKey)
    }
}