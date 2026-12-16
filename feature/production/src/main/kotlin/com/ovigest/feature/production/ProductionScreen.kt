package com.ovigest.feature.production

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.woolQualityLabel
import com.ovigest.core.domain.model.AlertSeverity
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.WoolQuality
import com.ovigest.core.zootech.ProductionMetrics
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT FINAL — écran Production : période partagée, campagne laine (KPI, qualités, tendance,
 * tontes à prévoir, stock non vendu, vente liée), lait (KPI TB/TP, tendance, feuille de traite
 * par session, suivi par brebis, tarissement), registre des livraisons (prix modulé).
 * 100 % données réelles ; un dénominateur nul reste « — ». RTL natif.
 *
 * LOT PILOTAGE LAITIER — extensions ADDITIVES : vigilance traite (chutes de lait + rappel
 * santé), persistance et jour du pic, bilan lait de la période, onglet Performance
 * (classement des brebis), référence de séance et total live dans la feuille de traite,
 * reprise explicite du prix partenaire dans le dialogue de livraison.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductionScreen(viewModel: ProductionViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sessionOpen by remember { mutableStateOf(false) }
    var customPeriod by remember { mutableStateOf(false) }

    if (state.loading || state.period == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val tabs = buildList {
        add(DesignR.string.production_tab_wool)
        if (state.milkEnabled) {
            add(DesignR.string.production_tab_milk)
            add(R.string.production_tab_deliveries)
            add(R.string.production_tab_performance)
        }
    }
    val effectiveTab = tab.coerceIn(0, tabs.lastIndex)

    Column(Modifier.fillMaxSize()) {
        PeriodBar(state, viewModel) { customPeriod = true }
        if (tabs.size > 1) {
            ScrollableTabRow(selectedTabIndex = effectiveTab, edgePadding = 0.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = effectiveTab == index,
                        onClick = { tab = index },
                        text = { Text(stringResource(title), maxLines = 1) },
                    )
                }
            }
        }
        ProductionError(state.errorKey)
        state.messageKey?.let { key ->
            Text(
                productionMessage(key, state.messageArgs),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LaunchedEffect(state.errorKey) { if (state.errorKey != null) { delay(4000); viewModel.clearError() } }
        LaunchedEffect(state.messageKey) { if (state.messageKey != null) { delay(4000); viewModel.clearMessage() } }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (effectiveTab) {
            0 -> WoolTab(state, viewModel)
            1 -> MilkTab(state, viewModel) { sessionOpen = true }
            2 -> DeliveriesTab(state, viewModel)
            else -> ProductionPerformanceTab(state, viewModel)
        }
    }

    if (sessionOpen) MilkingSessionSheet(state, viewModel) { sessionOpen = false }
    if (customPeriod) {
        val period = state.period!!
        var from by remember { mutableStateOf(period.from) }
        var to by remember { mutableStateOf(period.to) }
        AlertDialog(
            onDismissRequest = { customPeriod = false },
            title = { Text(stringResource(R.string.production_custom_period)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerField(stringResource(DesignR.string.label_from), from, { from = it }, allowFutureDates = false)
                    DatePickerField(stringResource(DesignR.string.label_to), to, { to = it }, allowFutureDates = false)
                    if (to.isBefore(from)) {
                        Text(
                            stringResource(DesignR.string.error_date_range),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.setCustomPeriod(from, to); customPeriod = false },
                    enabled = !to.isBefore(from),
                ) { Text(stringResource(DesignR.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { customPeriod = false }) { Text(stringResource(DesignR.string.cancel)) } },
        )
    }
}

@Composable
private fun PeriodBar(state: ProductionUiState, viewModel: ProductionViewModel, onCustom: () -> Unit) {
    val period = state.period ?: return
    val locale = Locale.getDefault()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(period.preset == ProductionPeriod.Preset.MONTH, { viewModel.setPreset(ProductionPeriod.Preset.MONTH) }, { Text(stringResource(DesignR.string.period_month)) })
            FilterChip(period.preset == ProductionPeriod.Preset.DAYS30, { viewModel.setPreset(ProductionPeriod.Preset.DAYS30) }, { Text(stringResource(DesignR.string.period_30d)) })
            FilterChip(period.preset == ProductionPeriod.Preset.YEAR, { viewModel.setPreset(ProductionPeriod.Preset.YEAR) }, { Text(stringResource(DesignR.string.period_year)) })
            AssistChip(onClick = onCustom, label = { Text(stringResource(R.string.production_custom_period)) })
        }
        Text(
            stringResource(R.string.production_period_caption, Formatters.date(period.from, locale), Formatters.date(period.to, locale)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ==================== Laine ====================

@Composable
private fun WoolTab(state: ProductionUiState, viewModel: ProductionViewModel) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ShearingRecord?>(null) }
    var selling by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.production_wool_campaign_title), style = MaterialTheme.typography.titleMedium)
                    val wool = state.wool
                    InfoRow(stringResource(DesignR.string.wool_total), wool?.let { Formatters.number(it.totalKg, locale, 2) + " kg" } ?: "—")
                    InfoRow(stringResource(DesignR.string.wool_count), wool?.count?.toString() ?: "—")
                    InfoRow(stringResource(DesignR.string.wool_average), wool?.let { Formatters.number(it.averageKg, locale, 2) + " kg" } ?: "—")
                    InfoRow(stringResource(R.string.production_staple_avg), state.stapleAvgCm?.let { Formatters.number(it, locale, 1) + " cm" } ?: "—")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text(stringResource(DesignR.string.shearing_add)) }
                OutlinedButton(
                    onClick = { selling = true },
                    enabled = state.unsoldShearings.isNotEmpty() && !state.busy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.production_sell_wool)) }
            }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.production_unsold_title), style = MaterialTheme.typography.titleMedium)
                    if (state.unsoldShearings.isEmpty()) {
                        EmptyText(stringResource(R.string.production_unsold_none))
                    } else {
                        InfoRow(
                            stringResource(DesignR.string.wool_count),
                            state.unsoldShearings.size.toString(),
                        )
                        InfoRow(
                            stringResource(DesignR.string.wool_total),
                            stringResource(R.string.production_unsold_kg, Formatters.number(state.unsoldKg, locale, 2)),
                        )
                    }
                }
            }
        }
        if (state.woolByQuality.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.production_quality_table_title))
                QualityTable(state.woolByQuality)
            }
        }
        item {
            SectionTitle(stringResource(R.string.production_wool_trend_title))
            ProductionTrendChart(
                viewModel.trendPoints(state.woolSeries),
                MaterialTheme.colorScheme.primary,
                { Formatters.number(it, locale, 1) + " kg" },
                stringResource(R.string.production_hint_month),
            )
        }
        item {
            SectionTitle(stringResource(R.string.production_due_title))
            Text(
                stringResource(R.string.production_due_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.shearingDue.isEmpty()) EmptyText(stringResource(R.string.production_due_empty))
        }
        items(state.shearingDue, key = { "due-${it.animalId}" }) { due ->
            val reminded = state.activeShearingAlerts.any { it.animalId == due.animalId }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(state.codes[due.animalId] ?: "—", style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.production_due_last, Formatters.date(due.lastDate, locale)) + " · " +
                                stringResource(R.string.production_due_date, Formatters.date(due.dueDate, locale)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (due.overdue) {
                        AssistChip(onClick = {}, label = { Text(stringResource(R.string.production_due_overdue), color = MaterialTheme.colorScheme.error) })
                    }
                    if (reminded) {
                        AssistChip(onClick = {}, label = { Text(stringResource(R.string.production_reminder_active)) })
                    } else {
                        TextButton(onClick = { viewModel.createShearingReminder(due) }, enabled = !state.busy) {
                            Text(stringResource(R.string.production_due_remind))
                        }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(DesignR.string.production_tab_wool)) }
        if (state.shearings.isEmpty()) item { EmptyText(stringResource(DesignR.string.shearing_empty)) }
        items(state.shearings, key = { it.id }) { record ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.codes[record.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(woolQualityLabel(record.quality))) })
                    }
                    Text(
                        Formatters.date(record.shearingDate, locale) + " · " + Formatters.number(record.fleeceWeightKg, locale, 2) + " kg" +
                            (record.stapleLengthCm?.let { " · " + Formatters.number(it, locale, 1) + " cm" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (record.saleTransactionId != null) {
                            AssistChip(
                                onClick = {},
                                label = { Text(stringResource(R.string.production_sold_badge), color = MaterialTheme.colorScheme.primary) },
                            )
                            Spacer(Modifier.weight(1f))
                        } else {
                            TextButton(onClick = { deleting = record }) { Text(stringResource(DesignR.string.delete)) }
                        }
                    }
                }
            }
        }
    }
    if (adding) ShearingDialog(state, viewModel::addShearing) { adding = false }
    if (selling) {
        val period = state.period!!
        val label = stringResource(R.string.production_sale_wool_label, period.from.toString(), period.to.toString())
        SaleDialog(
            quantityInfo = stringResource(R.string.production_unsold_kg, Formatters.number(state.unsoldKg, locale, 2)),
            priceLabel = stringResource(R.string.production_sale_price_wool),
            partners = state.partners,
            onConfirm = { price, partner, date -> viewModel.sellWool(price, partner, date, label) },
            onDismiss = { selling = false },
        )
    }
    deleting?.let { record ->
        ConfirmDialog(
            stringResource(DesignR.string.shearing_delete),
            stringResource(DesignR.string.shearing_delete_message),
            { viewModel.deleteShearing(record.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun QualityTable(rows: List<WoolQualityStats>) {
    val locale = Locale.getDefault()
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.production_col_quality), Modifier.width(110.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_col_count), Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_col_kg), Modifier.width(80.dp), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.production_col_share), Modifier.width(70.dp), style = MaterialTheme.typography.labelMedium)
        }
        rows.forEach { row ->
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(woolQualityLabel(row.quality)), Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
                Text(row.count.toString(), Modifier.width(60.dp), style = MaterialTheme.typography.bodyMedium)
                Text(Formatters.number(row.totalKg, locale, 2), Modifier.width(80.dp), style = MaterialTheme.typography.bodyMedium)
                Text(row.sharePercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—", Modifier.width(70.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ==================== Lait ====================

@Composable
private fun MilkTab(state: ProductionUiState, viewModel: ProductionViewModel, onSession: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MilkRecord?>(null) }
    var ewePicker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.production_milk_kpi_title), style = MaterialTheme.typography.titleMedium)
                    val kpis = state.milkKpis
                    InfoRow(stringResource(DesignR.string.milk_total), kpis?.let { Formatters.number(it.totalLiters, locale, 2) + " L" } ?: "—")
                    InfoRow(stringResource(DesignR.string.milk_recorded_days), kpis?.recordedDays?.toString() ?: "—")
                    InfoRow(stringResource(DesignR.string.milk_avg_recorded_day), kpis?.let { Formatters.number(it.averagePerRecordedDayLiters, locale, 2) + " L" } ?: "—")
                    InfoRow(stringResource(R.string.production_milk_ewes_recorded), kpis?.recordedEwes?.toString() ?: "—")
                    InfoRow(stringResource(R.string.production_milk_fat_weighted), weightedText(kpis?.fat, locale))
                    InfoRow(stringResource(R.string.production_milk_protein_weighted), weightedText(kpis?.protein, locale))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSession, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.production_session_title)) }
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.production_milk_individual)) }
            }
        }
        item {
            SectionTitle(stringResource(R.string.production_watch_title))
            Text(
                stringResource(R.string.production_watch_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.milkWatch.isEmpty()) EmptyText(stringResource(R.string.production_watch_empty))
        }
        items(state.milkWatch, key = { "watch-${it.animalId}" }) { signal ->
            val reminded = state.activeMilkDropAlerts.any { it.animalId == signal.animalId }
            val tint = if (signal.severity == AlertSeverity.CRITICAL) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.tertiary
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.codes[signal.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    stringResource(R.string.production_watch_drop, Formatters.number(signal.dropPercent, locale, 0)),
                                    color = tint,
                                )
                            },
                        )
                    }
                    Text(
                        stringResource(
                            R.string.production_watch_detail,
                            Formatters.number(signal.lastLiters, locale, 2),
                            Formatters.date(signal.lastDate, locale),
                            Formatters.number(signal.baselineLiters, locale, 2),
                            signal.baselineDays,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (reminded) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.production_reminder_active)) })
                            TextButton(onClick = { viewModel.resolveMilkDropAlert(signal.animalId) }, enabled = !state.busy) {
                                Text(stringResource(R.string.production_watch_checked))
                            }
                        } else {
                            TextButton(onClick = { viewModel.createMilkDropAlert(signal) }, enabled = !state.busy) {
                                Text(stringResource(R.string.production_watch_alert))
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.production_milk_trend_title))
            ProductionTrendChart(
                viewModel.trendPoints(state.milkSeries),
                MaterialTheme.colorScheme.tertiary,
                { Formatters.number(it, locale, 1) + " L" },
                stringResource(R.string.production_hint_month),
            )
        }
        item {
            SectionTitle(stringResource(R.string.production_ewe_title))
            OutlinedButton(onClick = { ewePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.production_ewe_select) + " : " +
                        (state.codes[state.selectedEweId] ?: stringResource(DesignR.string.none)),
                )
            }
            if (state.selectedEweId == null) {
                EmptyText(stringResource(R.string.production_ewe_none))
            } else {
                val lactation = state.lactation
                if (lactation == null) {
                    EmptyText(stringResource(R.string.production_lactation_none))
                } else {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.production_lactation_title), style = MaterialTheme.typography.titleMedium)
                            InfoRow(stringResource(R.string.production_lactation_rank), lactation.rank.toString())
                            InfoRow(stringResource(R.string.production_lactation_start), Formatters.date(lactation.startDate, locale))
                            InfoRow(
                                stringResource(R.string.production_lactation_day_today),
                                lactation.dayToday?.let { stringResource(R.string.production_days_short, it) } ?: "—",
                            )
                            InfoRow(stringResource(R.string.production_lactation_total), Formatters.number(lactation.totalLiters, locale, 2) + " L")
                            InfoRow(
                                stringResource(R.string.production_lactation_avg),
                                lactation.averagePerRecordedDayLiters?.let { Formatters.number(it, locale, 2) + " L" } ?: "—",
                            )
                            InfoRow(
                                stringResource(R.string.production_lactation_peak),
                                lactation.peak?.let { Formatters.number(it.liters, locale, 2) + " L · " + Formatters.date(it.date, locale) } ?: "—",
                            )
                            InfoRow(
                                stringResource(R.string.production_lactation_peak_day),
                                lactation.peakDay?.let { stringResource(R.string.production_days_short, it) } ?: "—",
                            )
                            InfoRow(
                                stringResource(R.string.production_lactation_persistency),
                                lactation.persistencyPercent?.let { Formatters.number(it, locale, 0) + " %" } ?: "—",
                            )
                            InfoRow(stringResource(R.string.production_milk_fat_weighted), weightedText(lactation.fat, locale))
                            InfoRow(stringResource(R.string.production_milk_protein_weighted), weightedText(lactation.protein, locale))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.production_lactation_curve), style = MaterialTheme.typography.titleMedium)
                    if (lactation.curve.size >= 2) {
                        LactationCurveChart(lactation.curve)
                    } else {
                        EmptyText(stringResource(R.string.production_lactation_curve_hint))
                    }
                    if (state.lactationHistory.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.production_lactation_history), style = MaterialTheme.typography.titleMedium)
                        state.lactationHistory.forEach { summary ->
                            InfoRow(
                                "#" + summary.rank + " · " + Formatters.date(summary.startDate, locale),
                                Formatters.number(summary.totalLiters, locale, 2) + " L · " +
                                    stringResource(R.string.production_days_short, summary.recordedDays),
                            )
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.production_dryoff_title))
            Text(
                stringResource(R.string.production_dryoff_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.dryOff.isEmpty()) EmptyText(stringResource(R.string.production_dryoff_empty))
        }
        items(state.dryOff, key = { "dry-${it.animalId}" }) { candidate ->
            val reminded = state.activeDryOffAlerts.any { it.animalId == candidate.animalId }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.codes[candidate.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (candidate.overdue) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.production_due_overdue), color = MaterialTheme.colorScheme.error) })
                        }
                    }
                    Text(
                        stringResource(R.string.production_dryoff_date, Formatters.date(candidate.dryOffDate, locale)) + " · " +
                            stringResource(R.string.production_dryoff_expected, Formatters.date(candidate.expectedKindlingDate, locale)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { viewModel.markDry(candidate.animalId) }, enabled = !state.busy) {
                            Text(stringResource(R.string.production_dryoff_mark))
                        }
                        if (reminded) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.production_reminder_active)) })
                        } else {
                            TextButton(onClick = { viewModel.createDryOffReminder(candidate) }, enabled = !state.busy) {
                                Text(stringResource(R.string.production_due_remind))
                            }
                        }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(DesignR.string.production_tab_milk)) }
        if (state.milk.isEmpty()) item { EmptyText(stringResource(DesignR.string.milk_empty)) }
        items(state.milk, key = { it.id }) { record ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.codes[record.animalId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.date(record.recordDate, locale), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        Formatters.number(record.quantityLiters, locale, 2) + " L" +
                            (record.fatPct?.let { " · TB " + Formatters.number(it, locale, 1) + " %" } ?: "") +
                            (record.proteinPct?.let { " · TP " + Formatters.number(it, locale, 1) + " %" } ?: "") +
                            (record.lactationDay?.let { " · J$it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        record.session?.let {
                            AssistChip(onClick = {}, label = { Text(stringResource(sessionLabel(it))) })
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { deleting = record }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
            }
        }
    }
    if (adding) MilkDialog(state, viewModel::addMilk) { adding = false }
    if (ewePicker) {
        SelectorDialog(
            stringResource(R.string.production_ewe_select), state.eweOptions,
            state.selectedEweId, true, viewModel::selectEwe,
        ) { ewePicker = false }
    }
    deleting?.let { record ->
        ConfirmDialog(
            stringResource(DesignR.string.milk_delete),
            stringResource(DesignR.string.milk_delete_message),
            { viewModel.deleteMilk(record.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun weightedText(value: WeightedPct?, locale: Locale): String =
    value?.let {
        Formatters.number(it.percent, locale, 1) + " % · " +
            stringResource(R.string.production_weighted_sample, it.sampleCount)
    } ?: "—"

// ==================== Livraisons ====================

@Composable
private fun DeliveriesTab(state: ProductionUiState, viewModel: ProductionViewModel) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MilkDelivery?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.production_delivery_title), style = MaterialTheme.typography.titleMedium)
                    val kpis = state.deliveryKpis
                    InfoRow(stringResource(R.string.production_delivery_count), kpis?.count?.toString() ?: "—")
                    InfoRow(stringResource(R.string.production_delivery_liters), kpis?.let { Formatters.number(it.totalLiters, locale, 2) + " L" } ?: "—")
                    InfoRow(stringResource(R.string.production_delivery_amount), kpis?.let { Formatters.money(it.totalAmount, state.currencyCode, locale) } ?: "—")
                    InfoRow(
                        stringResource(R.string.production_delivery_avg_price),
                        kpis?.averagePricePerLiter?.let { Formatters.money(it, state.currencyCode, locale) } ?: "—",
                    )
                    InfoRow(stringResource(R.string.production_milk_fat_weighted), weightedText(kpis?.fat, locale))
                    InfoRow(stringResource(R.string.production_milk_protein_weighted), weightedText(kpis?.protein, locale))
                }
            }
            Button(onClick = { adding = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.production_delivery_add))
            }
        }
        state.milkBalance?.let { balance ->
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.production_balance_title), style = MaterialTheme.typography.titleMedium)
                        InfoRow(
                            stringResource(R.string.production_balance_recorded),
                            Formatters.number(balance.recordedLiters, locale, 2) + " L",
                        )
                        InfoRow(
                            stringResource(R.string.production_balance_delivered),
                            Formatters.number(balance.deliveredLiters, locale, 2) + " L",
                        )
                        InfoRow(
                            stringResource(R.string.production_balance_gap),
                            Formatters.number(balance.gapLiters, locale, 2) + " L",
                        )
                        InfoRow(
                            stringResource(R.string.production_balance_coverage),
                            balance.coveragePercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
                        )
                        Text(
                            stringResource(
                                if (balance.deliveredAboveRecorded) R.string.production_balance_excess
                                else R.string.production_balance_hint,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (balance.deliveredAboveRecorded) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (state.deliveries.isEmpty()) item { EmptyText(stringResource(R.string.production_delivery_empty)) }
        items(state.deliveries, key = { it.id }) { delivery ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.partners.firstOrNull { it.id == delivery.partnerId }?.name
                                ?: stringResource(DesignR.string.none),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(Formatters.date(delivery.deliveryDate, locale), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        Formatters.number(delivery.liters, locale, 2) + " L · " +
                            Formatters.money(delivery.pricePerLiter, delivery.currency, locale) + "/L · " +
                            Formatters.money(delivery.amount, delivery.currency, locale),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        listOfNotNull(
                            delivery.fatPct?.let { "TB " + Formatters.number(it, locale, 1) + " %" },
                            delivery.proteinPct?.let { "TP " + Formatters.number(it, locale, 1) + " %" },
                        ).joinToString(" · ").ifBlank { "—" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    stringResource(
                                        if (delivery.transactionId != null) R.string.production_delivery_income_badge
                                        else R.string.production_delivery_no_income,
                                    ),
                                )
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { deleting = delivery }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
            }
        }
    }
    if (adding) DeliveryDialog(state, viewModel, { adding = false })
    deleting?.let { delivery ->
        ConfirmDialog(
            stringResource(R.string.production_delivery_delete),
            stringResource(R.string.production_delivery_delete_message),
            { viewModel.deleteDelivery(delivery.id) },
            { deleting = null },
        )
    }
}

// ==================== Dialogues ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShearingDialog(
    state: ProductionUiState,
    onSave: (String, LocalDate, String, WoolQuality, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var weight by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(WoolQuality.MEDIUM) }
    var staple by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.shearing_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(DesignR.string.none)))
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(weight, { weight = it }, label = { Text(stringResource(DesignR.string.fleece_weight)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Text(stringResource(DesignR.string.wool_quality), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WoolQuality.entries.forEach { q -> FilterChip(quality == q, { quality = q }, { Text(stringResource(woolQualityLabel(q))) }) }
                }
                OutlinedTextField(staple, { staple = it }, label = { Text(stringResource(DesignR.string.staple_length)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { animalId?.let { onSave(it, date, weight, quality, staple) }; onDismiss() },
                enabled = animalId != null && weight.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(stringResource(DesignR.string.label_animal), state.animals, animalId, true, { animalId = it }) { picker = false }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MilkDialog(
    state: ProductionUiState,
    onSave: (String, LocalDate, String, String, String, MilkSession) -> Unit,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var liters by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var session by remember { mutableStateOf(state.session) }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.milk_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(DesignR.string.none)))
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                SessionChips(session) { session = it }
                OutlinedTextField(liters, { liters = it }, label = { Text(stringResource(DesignR.string.milk_quantity)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fat, { fat = it }, label = { Text(stringResource(DesignR.string.milk_fat)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(protein, { protein = it }, label = { Text(stringResource(DesignR.string.milk_protein)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { animalId?.let { onSave(it, date, liters, fat, protein, session) }; onDismiss() },
                enabled = animalId != null && liters.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(stringResource(DesignR.string.label_animal), state.animals, animalId, true, { animalId = it }) { picker = false }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionChips(selected: MilkSession, onSelect: (MilkSession) -> Unit) {
    Column {
        Text(stringResource(R.string.production_session), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MilkSession.entries.forEach { s ->
                FilterChip(selected == s, { onSelect(s) }, { Text(stringResource(sessionLabel(s))) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MilkingSessionSheet(state: ProductionUiState, viewModel: ProductionViewModel, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    val inputs = remember(state.sessionDate, state.session, state.sessionVersion) { mutableStateMapOf<String, String>() }
    var fat by remember(state.sessionVersion) { mutableStateOf("") }
    var protein by remember(state.sessionVersion) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.production_session_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.production_session_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DatePickerField(stringResource(DesignR.string.label_date), state.sessionDate, viewModel::setSessionDate, allowFutureDates = false)
            SessionChips(state.session, viewModel::setSession)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(fat, { fat = it }, label = { Text(stringResource(R.string.production_session_fat)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(protein, { protein = it }, label = { Text(stringResource(R.string.production_session_protein)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            if (state.lactatingEwes.isEmpty()) {
                EmptyText(stringResource(R.string.production_session_empty_ewes))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.lactatingEwes, key = { it.id }) { ewe ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(ewe.internalCode, style = MaterialTheme.typography.bodyLarge)
                                state.sessionExisting[ewe.id]?.let {
                                    Text(
                                        stringResource(R.string.production_session_existing, Formatters.number(it, locale, 2)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                                state.sessionReference[ewe.id]?.let { ref ->
                                    Text(
                                        stringResource(
                                            R.string.production_session_reference,
                                            Formatters.number(ref.liters, locale, 2),
                                            Formatters.date(ref.date, locale),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = inputs[ewe.id] ?: "",
                                onValueChange = { inputs[ewe.id] = it },
                                label = { Text(stringResource(DesignR.string.milk_quantity)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(130.dp),
                            )
                        }
                    }
                }
            }
            val draft = MilkingSessionLogic.buildDraft(inputs.toMap())
            if (draft.litersByEwe.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.production_session_total,
                        Formatters.number(draft.litersByEwe.values.sum(), locale, 2),
                        draft.litersByEwe.size,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (draft.invalidEweIds.isNotEmpty()) {
                Text(
                    stringResource(R.string.production_session_invalid_count, draft.invalidEweIds.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            ProductionError(state.errorKey)
            Button(
                onClick = { viewModel.saveSession(inputs.toMap(), fat, protein) },
                enabled = !state.busy && state.lactatingEwes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(if (state.busy) DesignR.string.saving else R.string.production_session_save)) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SaleDialog(
    quantityInfo: String,
    priceLabel: String,
    partners: List<Partner>,
    onConfirm: (String, String?, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var price by remember { mutableStateOf("") }
    var partnerId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.production_sell_wool)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(quantityInfo, style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(price, { price = it }, label = { Text(priceLabel) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.transaction_partner) + " : " +
                            (partners.firstOrNull { it.id == partnerId }?.name ?: stringResource(DesignR.string.none)),
                    )
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(price, partnerId, date); onDismiss() }, enabled = price.isNotBlank()) {
                Text(stringResource(DesignR.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(
            stringResource(DesignR.string.transaction_partner), partners.map { it.id to it.name },
            partnerId, true, { partnerId = it },
        ) { picker = false }
    }
}

@Composable
private fun DeliveryDialog(state: ProductionUiState, viewModel: ProductionViewModel, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    val context = LocalContext.current
    var date by remember { mutableStateOf(LocalDate.now()) }
    var liters by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var basePrice by remember { mutableStateOf("") }
    var fatBonus by remember { mutableStateOf("") }
    var proteinBonus by remember { mutableStateOf("") }
    var partnerId by remember { mutableStateOf<String?>(null) }
    var recordIncome by remember { mutableStateOf(true) }
    var picker by remember { mutableStateOf(false) }
    val preview = viewModel.previewPrice(basePrice, fat, protein, fatBonus, proteinBonus)
    val previewLiters = MilkingSessionLogic.parseLiters(liters)
    val lastForPartner = partnerId?.let { pid ->
        state.deliveries
            .filter { it.deletedAt == null && it.partnerId == pid }
            .maxByOrNull { it.deliveryDate }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.production_delivery_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.transaction_partner) + " : " +
                            (state.partners.firstOrNull { it.id == partnerId }?.name ?: stringResource(DesignR.string.none)),
                    )
                }
                if (lastForPartner != null) {
                    AssistChip(
                        onClick = {
                            basePrice = priceInputText(lastForPartner.basePricePerLiter)
                            fatBonus = lastForPartner.fatBonusPerPoint?.let { priceInputText(it) } ?: ""
                            proteinBonus = lastForPartner.proteinBonusPerPoint?.let { priceInputText(it) } ?: ""
                        },
                        label = {
                            Text(
                                stringResource(
                                    R.string.production_delivery_reuse_price,
                                    Formatters.money(lastForPartner.pricePerLiter, state.currencyCode, locale),
                                ),
                            )
                        },
                    )
                }
                OutlinedTextField(liters, { liters = it }, label = { Text(stringResource(R.string.production_delivery_liters_label)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(fat, { fat = it }, label = { Text(stringResource(DesignR.string.milk_fat)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(protein, { protein = it }, label = { Text(stringResource(DesignR.string.milk_protein)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(basePrice, { basePrice = it }, label = { Text(stringResource(R.string.production_delivery_base_price)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(fatBonus, { fatBonus = it }, label = { Text(stringResource(R.string.production_delivery_fat_bonus)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(proteinBonus, { proteinBonus = it }, label = { Text(stringResource(R.string.production_delivery_protein_bonus)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text(
                    stringResource(
                        R.string.production_reference_caption,
                        Formatters.number(ProductionMetrics.REFERENCE_FAT_PCT, locale, 1),
                        Formatters.number(ProductionMetrics.REFERENCE_PROTEIN_PCT, locale, 1),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow(
                    stringResource(R.string.production_delivery_final_price),
                    preview?.let { Formatters.money(it, state.currencyCode, locale) } ?: "—",
                )
                InfoRow(
                    stringResource(R.string.production_delivery_amount),
                    if (preview != null && previewLiters != null) {
                        Formatters.money(preview * previewLiters, state.currencyCode, locale)
                    } else {
                        "—"
                    },
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.production_delivery_record_income),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = recordIncome, onCheckedChange = { recordIncome = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.recordDelivery(
                        date, liters, fat, protein, basePrice, fatBonus, proteinBonus,
                        partnerId, recordIncome,
                        context.getString(R.string.production_delivery_label, date.toString()),
                    )
                    onDismiss()
                },
                enabled = liters.isNotBlank() && basePrice.isNotBlank() && preview != null && !state.busy,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(
            stringResource(DesignR.string.transaction_partner), state.partners.map { it.id to it.name },
            partnerId, true, { partnerId = it },
        ) { picker = false }
    }
}

/** Texte de saisie décimal stable (point, sans regroupement) pour préremplir sur action explicite. */
private fun priceInputText(value: Double): String =
    String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')

// ==================== Erreurs & messages ====================

@Composable
private fun ProductionError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "production_error_price_positive" -> ModuleError(R.string.production_error_price_positive)
        "production_error_no_unsold" -> ModuleError(R.string.production_error_no_unsold)
        "production_error_session_empty" -> ModuleError(R.string.production_error_session_empty)
        "production_error_session_invalid" -> ModuleError(R.string.production_error_session_invalid)
        "production_error_delivery_values" -> ModuleError(R.string.production_error_delivery_values)
        "production_error_bonus_invalid" -> ModuleError(R.string.production_error_bonus_invalid)
        else -> ErrorText(errorKey)
    }
}

@Composable
private fun ModuleError(res: Int) {
    Text(
        stringResource(res),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun productionMessage(key: String, args: List<Any>): String = when (key) {
    "production_session_saved" -> stringResource(R.string.production_session_saved, args.getOrElse(0) { 0 })
    "production_sale_created" -> stringResource(R.string.production_sale_created)
    "production_reminder_created" -> stringResource(R.string.production_reminder_created)
    "production_delivery_created" -> stringResource(R.string.production_delivery_created)
    "production_delivery_deleted" -> stringResource(R.string.production_delivery_deleted)
    "production_dry_marked" -> stringResource(R.string.production_dry_marked)
    "production_watch_resolved" -> stringResource(R.string.production_watch_resolved)
    else -> key
}

private fun sessionLabel(session: MilkSession): Int = when (session) {
    MilkSession.MORNING -> R.string.production_session_morning
    MilkSession.EVENING -> R.string.production_session_evening
    MilkSession.SINGLE -> R.string.production_session_single
}