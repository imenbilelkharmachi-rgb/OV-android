package com.ovigest.feature.growth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.weightStageLabel
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.zootech.GrowthMetrics
import java.util.Locale

/**
 * LOT G1/G2 — onglet Lot : sélecteur, KPI de pilotage (homogénéité, retardataires,
 * prêts-à-vendre, retard de pesée), feuille de pesée de session, IC estimatif.
 * Toutes les valeurs proviennent de l'état réactif ; un dénominateur nul reste « — ».
 *
 * LOT G5 (additif) : poids vif cumulé des animaux pesés (argument de négociation) et
 * fenêtre de vente ≤ 30 j avec date prévisionnelle PAR animal ; toucher une ligne
 * ouvre la fiche animal (onglet Animal recentré via [onOpenAnimal]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrowthLotTab(
    state: GrowthUiState,
    viewModel: GrowthViewModel,
    onOpenAnimal: (String) -> Unit = {},
) {
    val locale = Locale.getDefault()
    var lotPicker by remember { mutableStateOf(false) }
    var sessionOpen by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.lot) + " : " + (state.lot?.name ?: stringResource(DesignR.string.none)))
            }
            if (state.lot == null) EmptyText(stringResource(R.string.growth_lot_select))
        }
        val summary = state.lotSummary
        if (state.lot != null && summary != null) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.growth_lot_animals), summary.animalCount.toString())
                        InfoRow(stringResource(R.string.growth_lot_weighed), "${summary.weighedCount} / ${summary.animalCount}")
                        InfoRow(
                            stringResource(R.string.growth_lot_mean_weight),
                            summary.meanLatestWeightKg?.let { Formatters.number(it, locale, 1) + " kg" } ?: "—",
                        )
                        InfoRow(
                            stringResource(R.string.growth_lot_total_weight),
                            summary.totalLatestWeightKg?.let { Formatters.number(it, locale, 1) + " kg" } ?: "—",
                        )
                        InfoRow(
                            stringResource(R.string.growth_lot_mean_gmq),
                            summary.meanGmqKgPerDay?.let {
                                Formatters.number(it, locale, 3) + " kg/j · " + stringResource(R.string.growth_lot_sample, summary.gmqSample)
                            } ?: "—",
                        )
                        InfoRow(
                            stringResource(R.string.growth_lot_homogeneity),
                            summary.inBandPercent?.let { Formatters.number(it, locale, 0) + " %" } ?: "—",
                        )
                        InfoRow(stringResource(R.string.growth_lot_ready), summary.ready.size.toString())
                        if (summary.readySoonCount > 0) {
                            AssistChip(
                                onClick = {},
                                label = { Text(stringResource(R.string.growth_lot_ready_soon, summary.readySoonCount)) },
                            )
                        }
                    }
                }
                Button(
                    onClick = { sessionOpen = true },
                    enabled = state.lotAnimals.isNotEmpty() && !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.growth_session_title)) }
                if (state.lotAnimals.isEmpty()) EmptyText(stringResource(R.string.growth_lot_no_animals))
            }
            if (summary.laggards.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_lot_laggards))
                    Text(
                        stringResource(R.string.growth_lot_laggards_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GrowthLotTable(summary.laggards, state.codes, locale)
                }
            }
            if (summary.stale.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_lot_stale))
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            summary.stale.forEach { row ->
                                InfoRow(
                                    state.codes[row.animalId] ?: row.animalId.take(8),
                                    row.lastWeighingDate?.let { Formatters.date(it, locale) }
                                        ?: stringResource(R.string.growth_lot_never_weighed),
                                )
                            }
                        }
                    }
                }
            }
            if (summary.ready.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_lot_ready))
                    GrowthLotTable(summary.ready, state.codes, locale)
                }
            }
            if (summary.readySoon.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_lot_sale_window))
                    Text(
                        stringResource(R.string.growth_lot_sale_window_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            summary.readySoon.forEach { row ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenAnimal(row.animalId) }
                                        .padding(vertical = 6.dp),
                                ) {
                                    Text(
                                        state.codes[row.animalId] ?: row.animalId.take(8),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        stringResource(
                                            R.string.growth_lot_sale_window_row,
                                            Formatters.number(row.latestWeightKg ?: 0.0, locale, 1),
                                            Formatters.number(row.targetWeightKg, locale, 1),
                                            row.forecastSaleDate?.let { Formatters.date(it, locale) } ?: "—",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.growth_lot_detail))
                GrowthLotTable(summary.rows, state.codes, locale)
                if (summary.defaultTargetUsed) {
                    Text(
                        stringResource(
                            R.string.growth_lot_default_target,
                            Formatters.number(GrowthMetrics.DEFAULT_COMMERCIAL_WEIGHT_KG, locale, 0),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionTitle(stringResource(R.string.growth_fcr_title))
                Text(
                    stringResource(R.string.growth_fcr_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val fcr = state.lotFcr
                if (fcr == null) {
                    EmptyText(stringResource(R.string.growth_fcr_none))
                } else {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.estimated_badge)) })
                            InfoRow(
                                stringResource(R.string.growth_fcr_ratio),
                                fcr.ratio?.let { stringResource(R.string.growth_fcr_value, Formatters.number(it, locale, 2)) } ?: "—",
                            )
                            if (fcr.gainKg != null && fcr.gainKg <= 0.0) {
                                Text(
                                    stringResource(R.string.growth_fcr_no_gain),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            InfoRow(
                                stringResource(R.string.growth_fcr_gain),
                                fcr.gainKg?.let { Formatters.number(it, locale, 1) + " kg · " + stringResource(R.string.growth_lot_sample, fcr.animalSample) } ?: "—",
                            )
                            InfoRow(stringResource(R.string.growth_fcr_dm), Formatters.number(fcr.dryMatterKg, locale, 1) + " kg")
                            Text(
                                stringResource(R.string.growth_fcr_coverage, fcr.tracedDistributions, fcr.totalDistributions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.growth_fcr_window, Formatters.date(fcr.from, locale), Formatters.date(fcr.to, locale)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    if (lotPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.lot),
            options = state.lots.map { it.id to it.name },
            selectedId = state.selectedLotId,
            allowNone = true,
            onSelect = viewModel::selectLot,
            onDismiss = { lotPicker = false },
        )
    }
    if (sessionOpen) {
        GrowthSessionSheet(state, viewModel) { sessionOpen = false }
    }
}

/** Tableau de lot scrollable (pattern DashboardTable, réimplémenté localement). */
@Composable
private fun GrowthLotTable(rows: List<LotAnimalRow>, codes: Map<String, String>, locale: Locale) {
    val headers = listOf(
        stringResource(DesignR.string.col_animal) to 140.dp,
        stringResource(DesignR.string.col_weight) to 90.dp,
        stringResource(R.string.growth_col_gmq) to 100.dp,
        stringResource(R.string.growth_col_target) to 90.dp,
    )
    val minWidth = headers.fold(0.dp) { acc, h -> acc + h.second } + 16.dp
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Row(
            Modifier.widthIn(min = minWidth)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            headers.forEachIndexed { index, (label, width) ->
                Text(
                    label, Modifier.width(width),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                )
            }
        }
        rows.forEach { row ->
            val tint = when {
                row.laggard -> MaterialTheme.colorScheme.errorContainer
                row.ready -> MaterialTheme.colorScheme.secondaryContainer
                else -> Color.Transparent
            }
            Row(
                Modifier.widthIn(min = minWidth)
                    .background(tint, MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val cells = listOf(
                    codes[row.animalId] ?: row.animalId.take(8),
                    row.latestWeightKg?.let { Formatters.number(it, locale, 1) } ?: "—",
                    row.gmqKgPerDay?.let { Formatters.number(it, locale, 3) } ?: "—",
                    Formatters.number(row.targetWeightKg, locale, 1),
                )
                cells.forEachIndexed { index, cell ->
                    Text(
                        cell, Modifier.width(headers[index].second),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                    )
                }
            }
        }
    }
}

/**
 * Feuille de pesée de session (pattern MilkingSessionSheet) : date commune non future,
 * stade, nature mesuré/estimé, un champ kg par animal vivant du lot. Vide = ignoré,
 * invalide = signalé, déjà-saisi affiché. La feuille reste ouverte après enregistrement
 * (reprise honnête en cas d'échec partiel) ; les champs se réinitialisent via sessionVersion.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GrowthSessionSheet(state: GrowthUiState, viewModel: GrowthViewModel, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    val inputs = remember(state.sessionDate, state.selectedLotId, state.sessionVersion) {
        mutableStateMapOf<String, String>()
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.growth_session_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.growth_session_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DatePickerField(stringResource(DesignR.string.label_date), state.sessionDate, viewModel::setSessionDate, allowFutureDates = false)
            Text(stringResource(DesignR.string.weighing_stage), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightStage.entries.forEach { stage ->
                    FilterChip(
                        state.sessionStage == stage,
                        { viewModel.setSessionStage(stage) },
                        { Text(stringResource(weightStageLabel(stage))) },
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.sessionKind == WeightKind.MEASURED, { viewModel.setSessionKind(WeightKind.MEASURED) }, { Text(stringResource(DesignR.string.kind_measured)) })
                FilterChip(state.sessionKind == WeightKind.ESTIMATED, { viewModel.setSessionKind(WeightKind.ESTIMATED) }, { Text(stringResource(DesignR.string.kind_estimated)) })
            }
            if (state.lotAnimals.isEmpty()) {
                EmptyText(stringResource(R.string.growth_lot_no_animals))
            } else {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.lotAnimals, key = { it.id }) { animal ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(animal.internalCode, style = MaterialTheme.typography.bodyLarge)
                                state.sessionExisting[animal.id]?.let { existing ->
                                    Text(
                                        stringResource(R.string.growth_session_existing, Formatters.number(existing, locale, 2)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = inputs[animal.id] ?: "",
                                onValueChange = { inputs[animal.id] = it },
                                label = { Text(stringResource(DesignR.string.label_weight_kg)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(130.dp),
                            )
                        }
                    }
                }
            }
            GrowthError(state.errorKey)
            Button(
                onClick = { viewModel.saveSession(inputs.toMap()) },
                enabled = !state.busy && state.lotAnimals.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(if (state.busy) DesignR.string.saving else R.string.growth_session_save)) }
            Spacer(Modifier.height(16.dp))
        }
    }
}