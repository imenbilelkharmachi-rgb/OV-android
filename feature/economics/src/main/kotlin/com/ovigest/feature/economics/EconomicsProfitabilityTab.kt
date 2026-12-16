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
import java.util.Locale

/**
 * E5 — onglet Rentabilité : ACTIVE le moteur pur EconomicsAnalytics (E1/E2, testé JVM)
 * jusque-là sans appelant UI. Toutes les valeurs proviennent d'enregistrements réels :
 *  - supprimés logiques exclus, dénominateur nul → « — » (jamais de zéro inventé) ;
 *  - prix réalisés : UNIQUEMENT depuis des ventes réellement liées (tontes vendues,
 *    livraisons vendues) — badge Calculé ;
 *  - prix /kg des ventes d'animaux : ESTIMÉ via la pesée la plus proche ≤ 30 jours
 *    (fenêtre documentée dans EconomicsAnalytics) — badge Estimé ;
 *  - planchers : convention explicite de répartition 100 % des charges de la période,
 *    affichée comme telle (indicatif) ;
 *  - marges liées : recettes − dépenses des transactions référençant l'animal ou le lot,
 *    triées pires d'abord ; une marge négative est un résultat VALIDE (perte).
 * E6 : part de l'alimentation dans les charges + revenu par tête (effectif vivant actuel,
 * convention indicative) — EconomicsMetrics.feedCostSharePercent / revenuePerHead activés.
 * E7 : calculs en DEVISE ACTIVE uniquement — les transactions en autres devises sont
 * exclues et signalées honnêtement (jamais de prix /kg ni de plancher multi-devises).
 * Pattern EconomicsPlanningTab : LazyColumn + ElevatedCard + InfoRow, RTL par miroir
 * automatique des alignements relatifs, aucune dépendance inter-features.
 */
@Composable
internal fun EconomicsProfitabilityTab(state: ProfitabilityUiState, viewModel: EconomicsViewModel) {
    val locale = Locale.getDefault()
    fun money(value: Double?): String? = value?.let { Formatters.money(it, state.currencyCode, locale) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PeriodChips(state.period, viewModel) }

        // ---- E7 : transparence du périmètre — transactions étrangères exclues des calculs ----
        if (state.foreignCount > 0) {
            item {
                Text(
                    stringResource(
                        R.string.economics_profitability_foreign_note,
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
        if (summary == null) {
            item { EmptyText(stringResource(R.string.economics_profitability_loading)) }
        } else {
            // ==================== 1. Efficacité alimentaire ====================
            item {
                SectionTitle(stringResource(R.string.economics_profitability_kpi_title))
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.economics_profitability_feed_cost), money(summary.feedCost))
                        InfoRow(
                            stringResource(R.string.economics_profitability_gain),
                            summary.gain.totalGainKg?.let { Formatters.number(it, locale, 1) + " kg" },
                        )
                        Text(
                            stringResource(R.string.economics_profitability_gain_sample, summary.gain.animalSample),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        InfoRow(stringResource(R.string.economics_profitability_feed_per_kg), money(summary.feedCostPerKgGain))
                        // ---- E6 : KPI activés (moteurs gardés, dénominateur nul → « — ») ----
                        InfoRow(
                            stringResource(R.string.economics_profitability_feed_share),
                            summary.feedCostSharePercent?.let { Formatters.number(it, locale, 1) + " %" },
                        )
                        InfoRow(
                            stringResource(R.string.economics_profitability_revenue_per_head),
                            money(summary.revenuePerHead),
                        )
                    }
                }
                Text(
                    stringResource(R.string.economics_profitability_gain_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.economics_profitability_heads_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ==================== 2. Production & prix planchers ====================
            item {
                SectionTitle(stringResource(R.string.economics_profitability_production_title))
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.economics_profitability_wool_kg), Formatters.number(summary.woolKg, locale, 1))
                        InfoRow(stringResource(R.string.economics_profitability_milk_l), Formatters.number(summary.milkLiters, locale, 1))
                    }
                }
                SectionTitle(stringResource(R.string.economics_profitability_breakeven_title))
                Text(
                    stringResource(R.string.economics_profitability_breakeven_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.economics_profitability_be_live), money(summary.breakEvenLivePerKg))
                        InfoRow(stringResource(R.string.economics_profitability_be_wool), money(summary.breakEvenWoolPerKg))
                        InfoRow(stringResource(R.string.economics_profitability_be_milk), money(summary.breakEvenMilkPerLiter))
                    }
                }
            }

            // ==================== 3. Prix réalisés (ventes liées) ====================
            item {
                SectionTitle(stringResource(R.string.economics_profitability_realized_title))
                Text(
                    stringResource(R.string.economics_profitability_realized_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                if (summary.realizedWool == null && summary.realizedMilk == null) {
                    EmptyText(stringResource(R.string.economics_profitability_realized_empty))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        summary.realizedWool?.let {
                            RealizedPriceCard(
                                title = stringResource(R.string.economics_profitability_realized_wool),
                                realized = it, unit = "kg", currency = state.currencyCode, locale = locale,
                            )
                        }
                        summary.realizedMilk?.let {
                            RealizedPriceCard(
                                title = stringResource(R.string.economics_profitability_realized_milk),
                                realized = it, unit = "L", currency = state.currencyCode, locale = locale,
                            )
                        }
                    }
                }
            }

            // ==================== 4. Prix /kg estimé des ventes d'animaux ====================
            item {
                SectionTitle(stringResource(R.string.economics_profitability_estimates_title))
                AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.estimated_badge)) })
                Text(
                    stringResource(R.string.economics_profitability_estimates_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.saleEstimates.isEmpty()) {
                item { EmptyText(stringResource(R.string.economics_profitability_estimates_empty)) }
            }
            items(summary.saleEstimates, key = { "est-${it.transactionId}" }) { estimate ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                state.codes[estimate.animalId] ?: estimate.animalId,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                Formatters.money(estimate.amount, state.currencyCode, locale),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            Formatters.date(estimate.saleDate, locale) + " · " +
                                Formatters.number(estimate.pricePerKg, locale, 2) + " /kg",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(
                                R.string.economics_profitability_estimate_line,
                                Formatters.number(estimate.weightKg, locale, 1),
                                Formatters.date(estimate.weighingDate, locale),
                                estimate.daysBeforeSale,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ==================== 5. Marges par animal lié ====================
            item {
                SectionTitle(stringResource(R.string.economics_profitability_margins_animal_title))
                Text(
                    stringResource(R.string.economics_profitability_margins_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.animalMargins.isEmpty()) {
                item { EmptyText(stringResource(R.string.economics_profitability_margins_animal_empty)) }
            }
            items(summary.animalMargins, key = { "am-${it.subjectId}" }) { row ->
                MarginCard(
                    subjectLabel = state.codes[row.subjectId] ?: row.subjectId,
                    row = row, currency = state.currencyCode, locale = locale,
                )
            }

            // ==================== 6. Marges par lot lié ====================
            item { SectionTitle(stringResource(R.string.economics_profitability_margins_lot_title)) }
            if (summary.lotMargins.isEmpty()) {
                item { EmptyText(stringResource(R.string.economics_profitability_margins_lot_empty)) }
            }
            items(summary.lotMargins, key = { "lm-${it.subjectId}" }) { row ->
                MarginCard(
                    subjectLabel = state.lotNames[row.subjectId] ?: row.subjectId,
                    row = row, currency = state.currencyCode, locale = locale,
                )
            }
        }
    }
}

/** Prix réalisé CALCULÉ (montant / quantité d'opérations réellement vendues et liées). */
@Composable
private fun RealizedPriceCard(
    title: String,
    realized: RealizedPrice,
    unit: String,
    currency: String,
    locale: Locale,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.kind_calculated)) })
            }
            InfoRow(stringResource(DesignR.string.col_amount), Formatters.money(realized.amount, currency, locale))
            InfoRow(stringResource(DesignR.string.col_quantity), Formatters.number(realized.quantity, locale, 1) + " " + unit)
            InfoRow(
                stringResource(R.string.economics_profitability_unit_price),
                Formatters.money(realized.pricePerUnit, currency, locale) + " /" + unit,
            )
            InfoRow(stringResource(R.string.economics_profitability_operations), realized.operationCount.toString())
        }
    }
}

/** Marge liée (recettes − dépenses des transactions référençant le sujet). Perte = résultat valide. */
@Composable
private fun MarginCard(subjectLabel: String, row: LinkedMargin, currency: String, locale: Locale) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(subjectLabel, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    Formatters.money(row.margin, currency, locale),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (row.margin < 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                stringResource(
                    R.string.economics_profitability_margin_line,
                    Formatters.money(row.income, currency, locale),
                    Formatters.money(row.expenses, currency, locale),
                    row.transactionCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}