package com.ovigest.feature.growth

import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.zootech.BcsAnimalSnapshot
import com.ovigest.core.zootech.BcsGroupSummary
import com.ovigest.core.zootech.BcsStatus
import java.time.LocalDate
import java.util.Locale

/**
 * LOT G4 — onglet « État corporel » (NEC). Conserve les sélections animal/lot des onglets
 * historiques (mêmes clés SavedStateHandle) : vue d'ensemble du troupeau, fiche individuelle
 * (dernière note, cible du stade, tendance, historique éditable) et pilotage de lot (session
 * de notation, synthèses maigres/grasses, table par animal). Toutes les valeurs proviennent
 * de l'état réactif ; un dénominateur nul reste « — », jamais de valeur inventée.
 *
 * NOTE smart-cast : les propriétés nullables issues d'autres modules (BodyConditionScore?,
 * BcsAssessment.deviation?) sont capturées dans des val locales ou appelées via ?. —
 * jamais de smart-cast direct sur une propriété publique cross-module.
 */
@Composable
internal fun BodyConditionTab(state: GrowthUiState, viewModel: GrowthViewModel) {
    val locale = Locale.getDefault()
    var animalPicker by remember { mutableStateOf(false) }
    var lotPicker by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BodyConditionScore?>(null) }
    var deleting by remember { mutableStateOf<BodyConditionScore?>(null) }
    var sessionOpen by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(stringResource(R.string.growth_bcs_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.growth_bcs_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { animalPicker = true }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(DesignR.string.label_animal) + " : " + (state.animal?.internalCode ?: stringResource(DesignR.string.none)))
                }
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(DesignR.string.lot) + " : " + (state.lot?.name ?: stringResource(DesignR.string.none)))
                }
            }
            if (state.animal == null && state.lot == null) {
                EmptyText(stringResource(R.string.growth_bcs_select))
            }
        }

        // ---- Vue d'ensemble du troupeau (toujours visible) ----
        val herd = state.bcsHerd
        if (herd != null && herd.animalCount > 0) {
            item {
                SectionTitle(stringResource(R.string.growth_bcs_herd))
                BcsSummaryCard(herd, locale)
            }
        }

        // ---- Fiche individuelle ----
        val animal = state.animal
        val snapshot = state.bcsAnimalSnapshot
        if (animal != null) {
            item {
                SectionTitle(stringResource(DesignR.string.label_animal) + " · " + animal.internalCode)
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        val latest = snapshot?.latest
                        if (latest == null) {
                            EmptyText(stringResource(R.string.growth_bcs_empty_history))
                        } else {
                            InfoRow(
                                stringResource(R.string.growth_bcs_latest),
                                Formatters.number(latest.score, locale, 2) + " · " + Formatters.date(latest.scoreDate, locale),
                            )
                            val assessment = snapshot?.assessment
                            val band = assessment?.band
                            if (band != null) {
                                InfoRow(
                                    stringResource(R.string.growth_bcs_target),
                                    stringResource(bcsStageLabel(band.stageKey)) + " · " +
                                        stringResource(R.string.growth_bcs_band_value, Formatters.number(band.min, locale, 2), Formatters.number(band.max, locale, 2)),
                                )
                                val status = assessment?.status
                                Text(
                                    stringResource(bcsStatusLabel(status)),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = bcsStatusColor(status),
                                )
                                val deviation = assessment?.deviation
                                if (deviation != null && status != BcsStatus.IN_BAND) {
                                    Text(
                                        stringResource(R.string.growth_bcs_deviation, Formatters.number(deviation, locale, 2)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    stringResource(R.string.growth_bcs_target_none),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val delta = snapshot?.delta
                            if (delta != null) {
                                val sign = if (delta > 0.0) "+" else ""
                                InfoRow(
                                    stringResource(R.string.growth_bcs_delta),
                                    sign + Formatters.number(delta, locale, 2) + " pt",
                                )
                            }
                            if (snapshot?.stale == true) {
                                Text(
                                    stringResource(R.string.growth_bcs_stale_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                    }
                }
                Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.growth_bcs_add))
                }
            }
            if (state.bcsAnimalHistory.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.growth_bcs_history)) }
                items(state.bcsAnimalHistory, key = { it.id }) { score ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(Formatters.date(score.scoreDate, locale), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.growth_bcs_score_value, Formatters.number(score.score, locale, 2)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            score.notes?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { editing = score }) { Text(stringResource(DesignR.string.edit)) }
                                TextButton(onClick = { deleting = score }) { Text(stringResource(DesignR.string.delete)) }
                            }
                        }
                    }
                }
            }
        }

        // ---- Pilotage de lot ----
        val lotSummary = state.bcsLotSummary
        if (state.lot != null && lotSummary != null) {
            item {
                SectionTitle(stringResource(R.string.growth_bcs_lot_summary) + " · " + state.lot.name)
                BcsSummaryCard(lotSummary, locale)
                Button(
                    onClick = { sessionOpen = true },
                    enabled = state.lotAnimals.isNotEmpty() && !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.growth_bcs_session_title)) }
                if (state.lotAnimals.isEmpty()) EmptyText(stringResource(R.string.growth_lot_no_animals))
            }
            if (lotSummary.thin.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_bcs_below))
                    Text(
                        stringResource(R.string.growth_bcs_thin_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BcsSnapshotTable(lotSummary.thin, locale)
                }
            }
            if (lotSummary.fat.isNotEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.growth_bcs_above))
                    Text(
                        stringResource(R.string.growth_bcs_fat_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BcsSnapshotTable(lotSummary.fat, locale)
                }
            }
            item {
                SectionTitle(stringResource(R.string.growth_bcs_lot_detail))
                BcsSnapshotTable(lotSummary.rows, locale)
            }
        }
    }

    if (animalPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.label_animal),
            options = state.animals.map { it.id to it.internalCode },
            selectedId = state.selectedId,
            allowNone = true,
            onSelect = viewModel::select,
            onDismiss = { animalPicker = false },
        )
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
    if (adding || editing != null) {
        val existing = editing
        BcsDialog(
            existing = existing,
            existingScores = state.bcsAnimalHistory,
            onSave = { date, scoreText, notes ->
                if (existing == null) viewModel.addBcs(date, scoreText, notes)
                else viewModel.saveBcs(existing, date, scoreText, notes)
            },
            onDismiss = { adding = false; editing = null },
        )
    }
    deleting?.let { score ->
        ConfirmDialog(
            title = stringResource(R.string.growth_bcs_delete),
            message = stringResource(R.string.growth_bcs_delete_message),
            onConfirm = { viewModel.deleteBcs(score.id) },
            onDismiss = { deleting = null },
        )
    }
    if (sessionOpen) {
        BcsSessionSheet(state, viewModel) { sessionOpen = false }
    }
}

/** Carte de synthèse réutilisée (troupeau et lot) : comptes + moyenne/médiane honnêtes. */
@Composable
private fun BcsSummaryCard(summary: BcsGroupSummary, locale: Locale) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            InfoRow(stringResource(R.string.growth_bcs_scored), "${summary.scoredCount} / ${summary.animalCount}")
            InfoRow(
                stringResource(R.string.growth_bcs_mean),
                summary.meanScore?.let { Formatters.number(it, locale, 2) } ?: "—",
            )
            InfoRow(
                stringResource(R.string.growth_bcs_median),
                summary.medianScore?.let { Formatters.number(it, locale, 2) } ?: "—",
            )
            InfoRow(stringResource(R.string.growth_bcs_below), summary.belowCount.toString())
            InfoRow(stringResource(R.string.growth_bcs_in_band), summary.inBandCount.toString())
            InfoRow(stringResource(R.string.growth_bcs_above), summary.aboveCount.toString())
            InfoRow(stringResource(R.string.growth_bcs_stale), summary.staleCount.toString())
        }
    }
}

/** Table scrollable par animal (pattern GrowthLotTable) : code, NEC, date, état, Δ. */
@Composable
private fun BcsSnapshotTable(rows: List<BcsAnimalSnapshot>, locale: Locale) {
    val headers = listOf(
        stringResource(DesignR.string.col_animal) to 130.dp,
        stringResource(R.string.growth_bcs_col_score) to 70.dp,
        stringResource(DesignR.string.label_date) to 110.dp,
        stringResource(R.string.growth_bcs_col_status) to 120.dp,
        stringResource(R.string.growth_bcs_col_delta) to 70.dp,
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
            val status = row.assessment?.status
            val tint = when (status) {
                BcsStatus.BELOW -> MaterialTheme.colorScheme.errorContainer
                BcsStatus.ABOVE -> MaterialTheme.colorScheme.tertiaryContainer
                else -> Color.Transparent
            }
            Row(
                Modifier.widthIn(min = minWidth)
                    .background(tint, MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val delta = row.delta
                val cells = listOf(
                    row.internalCode,
                    row.latest?.let { Formatters.number(it.score, locale, 2) } ?: "—",
                    row.latest?.let { Formatters.date(it.scoreDate, locale) } ?: "—",
                    stringResource(bcsStatusLabel(status)),
                    delta?.let { (if (it > 0.0) "+" else "") + Formatters.number(it, locale, 2) } ?: "—",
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
 * Dialogue de note (ajout ou édition). Date non future, NEC 0–5 (virgule ou point),
 * raccourcis de terrain, notes. Avertissement NON bloquant si une note existe déjà ce jour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BcsDialog(
    existing: BodyConditionScore?,
    existingScores: List<BodyConditionScore>,
    onSave: (LocalDate, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = Locale.getDefault()
    var date by remember { mutableStateOf(existing?.scoreDate ?: LocalDate.now()) }
    var scoreText by remember { mutableStateOf(existing?.score?.toString() ?: "") }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    val duplicate = existingScores
        .filter { it.scoreDate == date && it.id != existing?.id }
        .maxByOrNull { it.createdAt }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.growth_bcs_add else R.string.growth_bcs_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    scoreText, { scoreText = it },
                    label = { Text(stringResource(R.string.growth_bcs_score_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("2.0", "2.5", "3.0", "3.5", "4.0").forEach { quick ->
                        FilterChip(scoreText == quick, { scoreText = quick }, { Text(quick) })
                    }
                }
                duplicate?.let {
                    Text(
                        stringResource(R.string.growth_bcs_session_existing, Formatters.number(it.score, locale, 2)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text(stringResource(DesignR.string.label_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(date, scoreText, notes); onDismiss() },
                enabled = scoreText.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

/**
 * Feuille de notation de lot (pattern GrowthSessionSheet) : date commune non future, un champ
 * NEC par animal vivant du lot. Vide = ignoré, invalide = signalé, déjà-saisi affiché. La
 * feuille reste ouverte après enregistrement (reprise honnête en cas d'échec partiel) ; les
 * champs se réinitialisent via bcsSessionVersion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BcsSessionSheet(state: GrowthUiState, viewModel: GrowthViewModel, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    val inputs = remember(state.bcsSessionDate, state.selectedLotId, state.bcsSessionVersion) {
        mutableStateMapOf<String, String>()
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.growth_bcs_session_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.growth_bcs_session_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DatePickerField(stringResource(DesignR.string.label_date), state.bcsSessionDate, viewModel::setBcsSessionDate, allowFutureDates = false)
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
                                state.bcsSessionExisting[animal.id]?.let { existing ->
                                    Text(
                                        stringResource(R.string.growth_bcs_session_existing, Formatters.number(existing, locale, 2)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = inputs[animal.id] ?: "",
                                onValueChange = { inputs[animal.id] = it },
                                label = { Text(stringResource(R.string.growth_bcs_score_label)) },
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
                onClick = { viewModel.saveBcsSession(inputs.toMap()) },
                enabled = !state.busy && state.lotAnimals.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(if (state.busy) DesignR.string.saving else R.string.growth_bcs_session_save)) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Libellé du stade cible (clé stable du moteur pur → ressource trilingue du module). */
@StringRes
internal fun bcsStageLabel(stageKey: String): Int = when (stageKey) {
    "ram" -> R.string.bcs_stage_ram
    "ram_growing" -> R.string.bcs_stage_ram_growing
    "open" -> R.string.bcs_stage_open
    "mid_gestation" -> R.string.bcs_stage_mid_gestation
    "late_gestation" -> R.string.bcs_stage_late_gestation
    "lactation" -> R.string.bcs_stage_lactation
    "dry" -> R.string.bcs_stage_dry
    "resting" -> R.string.bcs_stage_resting
    "growing" -> R.string.bcs_stage_growing
    else -> R.string.bcs_stage_unknown
}

/** Libellé de position par rapport à la cible (null = non évalué → inconnu). */
@StringRes
internal fun bcsStatusLabel(status: BcsStatus?): Int = when (status) {
    BcsStatus.BELOW -> R.string.bcs_status_below
    BcsStatus.IN_BAND -> R.string.bcs_status_in_band
    BcsStatus.ABOVE -> R.string.bcs_status_above
    else -> R.string.bcs_status_unknown
}

@Composable
private fun bcsStatusColor(status: BcsStatus?): Color = when (status) {
    BcsStatus.BELOW -> MaterialTheme.colorScheme.error
    BcsStatus.ABOVE -> MaterialTheme.colorScheme.tertiary
    BcsStatus.IN_BAND -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}