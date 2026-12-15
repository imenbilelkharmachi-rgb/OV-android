package com.ovigest.feature.lambing

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.kindlingEaseLabel
import com.ovigest.feature.lambing.R as LambingR
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT L5 — onglets de pilotage : Brebis (performance maternelle), Sevrage (échéancier +
 * sevrage groupé multi-portées), Pertes (Pareto des causes + ventilation par difficulté).
 * Aucun état métier dupliqué : tout vient de LambingPilotUiState (moteur pur testé).
 */

/** Erreurs du pilotage : clés locales L5, sinon délégation au traducteur du module. */
@Composable
internal fun PilotError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "lambing_error_no_selection" -> Text(
            stringResource(LambingR.string.lambing_error_no_selection),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        "lambing_error_age_invalid" -> Text(
            stringResource(LambingR.string.lambing_error_age_invalid),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        else -> LambingError(errorKey)
    }
}

/** Sélecteur de période partagé des trois onglets (mêmes presets que la liste). */
@Composable
private fun PilotPeriodChips(selected: LambingPeriod, onSelect: (LambingPeriod) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected == LambingPeriod.ALL,
            { onSelect(LambingPeriod.ALL) },
            { Text(stringResource(LambingR.string.lambing_period_all)) },
        )
        FilterChip(
            selected == LambingPeriod.MONTH,
            { onSelect(LambingPeriod.MONTH) },
            { Text(stringResource(DesignR.string.period_month)) },
        )
        FilterChip(
            selected == LambingPeriod.DAYS30,
            { onSelect(LambingPeriod.DAYS30) },
            { Text(stringResource(DesignR.string.period_30d)) },
        )
        FilterChip(
            selected == LambingPeriod.YEAR,
            { onSelect(LambingPeriod.YEAR) },
            { Text(stringResource(DesignR.string.period_year)) },
        )
    }
}

// ==================== Onglet Brebis ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LambingMothersTab(
    state: LambingPilotUiState,
    viewModel: LambingPilotViewModel,
    onOpenAnimal: (String) -> Unit,
) {
    val locale = Locale.getDefault()
    val context = LocalContext.current
    fun num(value: Int): String = Formatters.number(value.toDouble(), locale, 0)
    fun pct(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"
    fun kg(value: Double?): String = value?.let { Formatters.number(it, locale, 2) + " kg" } ?: "—"
    fun days(value: Double?): String =
        value?.let { context.getString(LambingR.string.lambing_days_short, it.toInt()) } ?: "—"

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "mothers-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PilotPeriodChips(state.period, viewModel::setPeriod)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        state.motherSort == MotherSort.WEANED,
                        { viewModel.setMotherSort(MotherSort.WEANED) },
                        { Text(stringResource(LambingR.string.lambing_sort_weaned)) },
                    )
                    FilterChip(
                        state.motherSort == MotherSort.WEANED_KG,
                        { viewModel.setMotherSort(MotherSort.WEANED_KG) },
                        { Text(stringResource(LambingR.string.lambing_sort_kg)) },
                    )
                    FilterChip(
                        state.motherSort == MotherSort.PROLIFICACY,
                        { viewModel.setMotherSort(MotherSort.PROLIFICACY) },
                        { Text(stringResource(LambingR.string.lambing_sort_prolificacy)) },
                    )
                }
                Text(
                    stringResource(LambingR.string.lambing_mothers_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PilotError(state.errorKey)
                LaunchedEffect(state.errorKey) {
                    if (state.errorKey != null) { delay(4000); viewModel.clearError() }
                }
            }
        }
        if (state.mothers.isEmpty()) {
            item(key = "mothers-empty") { EmptyText(stringResource(LambingR.string.lambing_mothers_empty)) }
        }
        items(state.mothers, key = { "mother-${it.motherId}" }) { mother ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.codes[mother.motherId] ?: mother.motherId,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!mother.alive) {
                            AssistChip(onClick = {}, label = { Text(stringResource(LambingR.string.lambing_ewe_left)) })
                        }
                        if (mother.review) {
                            AssistChip(onClick = {}, label = {
                                Text(
                                    stringResource(LambingR.string.lambing_review_badge),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            })
                        }
                    }
                    InfoRow(stringResource(LambingR.string.lambing_kpi_kindlings), num(mother.kindlingCount))
                    InfoRow(stringResource(DesignR.string.kindling_born_alive), num(mother.bornAlive))
                    InfoRow(
                        stringResource(DesignR.string.report_prolificacy),
                        mother.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
                    )
                    InfoRow(stringResource(LambingR.string.lambing_kpi_weaned), num(mother.weanedCount))
                    InfoRow(
                        stringResource(LambingR.string.lambing_weaning_rate),
                        pct(mother.weaningRatePercent) +
                            " (" + stringResource(LambingR.string.lambing_weaning_rate_cohort, mother.matureKindlingCount) + ")",
                    )
                    InfoRow(stringResource(LambingR.string.lambing_kpi_neonatal), pct(mother.neonatalMortalityPercent))
                    InfoRow(stringResource(LambingR.string.lambing_total_weaned_kg), kg(mother.totalWeanedKg))
                    InfoRow(stringResource(LambingR.string.lambing_kg_per_kindling), kg(mother.weanedKgPerKindling))
                    InfoRow(stringResource(LambingR.string.lambing_kpi_weaning_age), days(mother.meanWeaningAgeDays))
                    InfoRow(stringResource(LambingR.string.lambing_mean_interval), days(mother.meanLambingIntervalDays))
                    InfoRow(
                        stringResource(LambingR.string.lambing_last_kindling),
                        mother.lastKindlingDate?.let { Formatters.date(it, locale) } ?: "—",
                    )
                    TextButton(onClick = { onOpenAnimal(mother.motherId) }) {
                        Text(stringResource(LambingR.string.lambing_open_fiche))
                    }
                }
            }
        }
        if (state.mothers.any { it.review }) {
            item(key = "mothers-review-hint") {
                Text(
                    stringResource(LambingR.string.lambing_review_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ==================== Onglet Sevrage ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LambingWeaningTab(
    state: LambingPilotUiState,
    viewModel: LambingPilotViewModel,
    onKindlingClick: (String) -> Unit,
) {
    val locale = Locale.getDefault()
    val context = LocalContext.current
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    val weights = remember { mutableStateMapOf<String, String>() }
    var date by remember { mutableStateOf(state.today) }
    var confirming by remember { mutableStateOf(false) }
    var ageText by remember(state.weaningTargetAgeDays) {
        mutableStateOf(state.weaningTargetAgeDays.toString())
    }
    // Après un sevrage groupé (succès ou échec partiel), la sélection reflète l'état réel :
    // on vide sélection + poids (les agneaux sevrés ont quitté l'échéancier).
    LaunchedEffect(state.batchVersion) {
        selected.clear()
        weights.clear()
    }
    val selectedCount = selected.count { it.value }
    fun num(value: Int): String = Formatters.number(value.toDouble(), locale, 0)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "weaning-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PilotError(state.errorKey)
                LaunchedEffect(state.errorKey) {
                    if (state.errorKey != null) { delay(4000); viewModel.clearError() }
                }
                if (state.messageKey != null) {
                    Text(
                        when (state.messageKey) {
                            "lambing_batch_weaned" -> stringResource(
                                LambingR.string.lambing_batch_weaned,
                                state.messageArgs.getOrElse(0) { 0 },
                            )
                            else -> state.messageKey.orEmpty()
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LaunchedEffect(state.messageKey) {
                        delay(4000); viewModel.clearMessage()
                    }
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        item(key = "weaning-settings") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(LambingR.string.lambing_weaning_settings),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = ageText,
                            onValueChange = { ageText = it },
                            label = { Text(stringResource(LambingR.string.lambing_weaning_age_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = { viewModel.setWeaningTargetAge(ageText) }, enabled = !state.busy) {
                            Text(stringResource(DesignR.string.save))
                        }
                    }
                    if (state.weaningTargetIsDefault) {
                        AssistChip(onClick = {}, label = {
                            Text(stringResource(LambingR.string.lambing_weaning_age_default))
                        })
                    }
                    Text(
                        stringResource(LambingR.string.lambing_weaning_age_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "weaning-summary") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(LambingR.string.lambing_weaning_summary),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    InfoRow(stringResource(LambingR.string.lambing_count_overdue), num(state.weaningCounts.overdue))
                    InfoRow(stringResource(LambingR.string.lambing_count_soon), num(state.weaningCounts.dueSoon))
                    InfoRow(stringResource(LambingR.string.lambing_count_growing), num(state.weaningCounts.growing))
                    InfoRow(stringResource(LambingR.string.lambing_count_total), num(state.weaningCounts.total))
                    Text(
                        stringResource(LambingR.string.lambing_weaning_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "weaning-actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(
                    stringResource(DesignR.string.label_date),
                    date,
                    { date = it },
                    allowFutureDates = false,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            state.weaningLitters.flatMap { it.rows }
                                .filter { it.status != WeaningStatus.GROWING }
                                .forEach { selected[it.lambId] = true }
                        },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(LambingR.string.lambing_select_due)) }
                    TextButton(onClick = { selected.clear() }, enabled = !state.busy) {
                        Text(stringResource(LambingR.string.lambing_clear_selection))
                    }
                }
            }
        }
        if (state.weaningLitters.isEmpty()) {
            item(key = "weaning-empty") { EmptyText(stringResource(LambingR.string.lambing_weaning_empty)) }
        }
        items(state.weaningLitters, key = { "litter-${it.kindlingId}" }) { litter ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.codes[litter.motherId] ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onKindlingClick(litter.kindlingId) }) {
                            Text(stringResource(LambingR.string.lambing_open_kindling))
                        }
                    }
                    Text(
                        Formatters.date(litter.kindlingDate, locale),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    litter.rows.forEach { row ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = selected[row.lambId] == true,
                                onCheckedChange = { selected[row.lambId] = it },
                                enabled = !state.busy,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    row.animalId?.let { state.codes[it] }
                                        ?: stringResource(DesignR.string.lamb_label),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    context.getString(LambingR.string.lambing_days_short, row.ageDays) +
                                        " · " + stringResource(LambingR.string.lambing_target_date) +
                                        " " + Formatters.date(row.targetDate, locale),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    stringResource(
                                        when (row.status) {
                                            WeaningStatus.OVERDUE -> LambingR.string.lambing_status_overdue
                                            WeaningStatus.DUE_SOON -> LambingR.string.lambing_status_soon
                                            WeaningStatus.GROWING -> LambingR.string.lambing_status_growing
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when (row.status) {
                                        WeaningStatus.OVERDUE -> MaterialTheme.colorScheme.error
                                        WeaningStatus.DUE_SOON -> MaterialTheme.colorScheme.tertiary
                                        WeaningStatus.GROWING -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                row.indicativeTargetWeightKg?.let { target ->
                                    Text(
                                        stringResource(
                                            LambingR.string.lambing_indicative_weight,
                                            Formatters.number(target, locale, 1),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = weights[row.lambId] ?: "",
                            onValueChange = { weights[row.lambId] = it },
                            label = { Text(stringResource(LambingR.string.lambing_weaning_weight_optional)) },
                            singleLine = true,
                            enabled = selected[row.lambId] == true && !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        item(key = "weaning-save") {
            Button(
                onClick = { confirming = true },
                enabled = selectedCount > 0 && !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(LambingR.string.lambing_wean_selection, selectedCount)) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (confirming) {
        ConfirmDialog(
            title = stringResource(LambingR.string.lambing_wean_selection, selectedCount),
            message = stringResource(
                LambingR.string.lambing_batch_confirm,
                selectedCount,
                Formatters.date(date, locale),
            ),
            onConfirm = {
                viewModel.weanBatch(date, selected.filterValues { it }.keys.toSet(), weights.toMap())
            },
            onDismiss = { confirming = false },
        )
    }
}

// ==================== Onglet Pertes ====================

@Composable
internal fun LambingLossesTab(state: LambingPilotUiState, viewModel: LambingPilotViewModel) {
    val locale = Locale.getDefault()
    fun num(value: Int): String = Formatters.number(value.toDouble(), locale, 0)
    fun pct(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"
    val losses = state.losses

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "losses-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PilotPeriodChips(state.period, viewModel::setPeriod)
                Text(
                    stringResource(LambingR.string.lambing_losses_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PilotError(state.errorKey)
                LaunchedEffect(state.errorKey) {
                    if (state.errorKey != null) { delay(4000); viewModel.clearError() }
                }
            }
        }
        if (losses == null || (losses.bornAlive == 0 && losses.totalDeaths == 0 && losses.stillborn == 0)) {
            item(key = "losses-empty") { EmptyText(stringResource(LambingR.string.lambing_losses_empty)) }
            return@LazyColumn
        }
        item(key = "losses-summary") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(LambingR.string.lambing_kpi_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    InfoRow(stringResource(DesignR.string.kindling_born_alive), num(losses.bornAlive))
                    InfoRow(stringResource(DesignR.string.kindling_stillborn), num(losses.stillborn))
                    InfoRow(stringResource(DesignR.string.outcome_mummified), num(losses.mummified))
                    InfoRow(stringResource(LambingR.string.lambing_litter_neonatal_deaths), num(losses.neonatalDeaths))
                    InfoRow(stringResource(LambingR.string.lambing_kpi_neonatal), pct(losses.neonatalMortalityPercent))
                    InfoRow(stringResource(LambingR.string.lambing_late_deaths), num(losses.lateDeaths))
                    InfoRow(stringResource(LambingR.string.lambing_total_deaths), num(losses.totalDeaths))
                }
            }
        }
        item(key = "losses-causes") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(LambingR.string.lambing_causes_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (losses.causes.isEmpty()) {
                        EmptyText(stringResource(LambingR.string.lambing_causes_empty))
                    } else {
                        losses.causes.forEach { cause ->
                            InfoRow(
                                cause.label.ifBlank { stringResource(LambingR.string.lambing_cause_unknown) },
                                num(cause.count) + " · " + pct(cause.percent),
                            )
                            Text(
                                stringResource(LambingR.string.lambing_cause_neonatal, cause.neonatalCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        stringResource(LambingR.string.lambing_causes_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (losses.byEase.isNotEmpty()) {
            item(key = "losses-ease-title") { SectionTitle(stringResource(LambingR.string.lambing_ease_title)) }
            items(losses.byEase, key = { "ease-${it.ease.name}" }) { ease ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(kindlingEaseLabel(ease.ease)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        InfoRow(stringResource(LambingR.string.lambing_kpi_kindlings), num(ease.kindlingCount))
                        InfoRow(stringResource(DesignR.string.kindling_born_alive), num(ease.bornAlive))
                        InfoRow(stringResource(LambingR.string.lambing_litter_neonatal_deaths), num(ease.neonatalDeaths))
                        InfoRow(stringResource(LambingR.string.lambing_kpi_neonatal), pct(ease.neonatalMortalityPercent))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}