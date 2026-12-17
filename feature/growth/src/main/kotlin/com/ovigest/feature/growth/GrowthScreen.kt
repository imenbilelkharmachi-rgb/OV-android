package com.ovigest.feature.growth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.weightKindLabel
import com.ovigest.core.designsystem.component.weightStageLabel
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.zootech.toWeightPoint
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT G1/G2/G3/G4/G5 — module Croissance & État corporel : quatre onglets (Animal, Lot,
 * État corporel, Objectifs). L'onglet Animal conserve TOUTES les fonctions historiques
 * (sélecteur, synthèse, courbe, ajout/suppression de pesée) et ajoute : notes, avertissement
 * doublon-jour, confirmation de suppression, édition (G3), encart objectif + GMQ requis (G2),
 * overlay courbe (G2). L'onglet État corporel (G4) ajoute la NEC sans toucher aux trois autres.
 * G5 : estimation du poids SANS balance (barymétrie, modèles documentés + étalonnage)
 * et fenêtre de vente du lot (dates prévisionnelles cliquables → fiche animal).
 *
 * LOT DECISION RACCOURCIS — paramètres ADDITIFS (défauts = comportement historique strict) :
 * [initialTab] onglet ouvert, [focusAnimalId] animal présélectionné (partagé par tous les
 * onglets via le ViewModel), [autoOpenWeighing] ouvre le dialogue de pesée existant dès que
 * l'animal est chargé (une seule fois). Aucun formulaire dupliqué.
 */
@Composable
fun GrowthScreen(
    viewModel: GrowthViewModel = hiltViewModel(),
    initialTab: Int = 0,
    focusAnimalId: String? = null,
    autoOpenWeighing: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    LaunchedEffect(focusAnimalId) {
        if (focusAnimalId != null) viewModel.select(focusAnimalId)
    }
    val effectiveTab = tab.coerceIn(0, 3)
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = effectiveTab) {
            listOf(DesignR.string.label_animal, DesignR.string.lot, R.string.growth_tab_bcs, R.string.growth_tab_targets)
                .forEachIndexed { index, title ->
                    Tab(
                        selected = effectiveTab == index,
                        onClick = { tab = index },
                        text = { Text(stringResource(title), maxLines = 1) },
                    )
                }
        }
        GrowthError(state.errorKey)
        state.messageKey?.let { key ->
            Text(
                growthMessage(key, state.messageArgs),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        LaunchedEffect(state.messageKey) {
            if (state.messageKey != null) { delay(4000); viewModel.clearMessage() }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (effectiveTab) {
            0 -> GrowthAnimalTab(state, viewModel, onOpenTargets = { tab = 3 }, autoOpenWeighing = autoOpenWeighing)
            1 -> GrowthLotTab(state, viewModel, onOpenAnimal = { id -> viewModel.select(id); tab = 0 })
            2 -> BodyConditionTab(state, viewModel)
            else -> GrowthTargetsTab(state, viewModel)
        }
    }
}

// ==================== Onglet Animal ====================

@Composable
private fun GrowthAnimalTab(
    state: GrowthUiState,
    viewModel: GrowthViewModel,
    onOpenTargets: () -> Unit,
    autoOpenWeighing: Boolean = false,
) {
    val locale = Locale.getDefault()
    val barymetry by viewModel.barymetry.collectAsStateWithLifecycle()
    var animalPicker by remember { mutableStateOf(false) }
    var addingWeighing by remember { mutableStateOf(false) }
    var barymetryOpen by remember { mutableStateOf(false) }
    var editingWeighing by remember { mutableStateOf<Weighing?>(null) }
    var deletingWeighing by remember { mutableStateOf<Weighing?>(null) }
    var autoOpened by rememberSaveable { mutableStateOf(false) }
    // Raccourci Décision : ouvre le dialogue de pesée existant dès que l'animal ciblé est chargé.
    LaunchedEffect(autoOpenWeighing, state.animal?.id) {
        if (autoOpenWeighing && !autoOpened && state.animal != null) {
            autoOpened = true
            addingWeighing = true
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(onClick = { animalPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.growth_animal) + " : " + (state.animal?.internalCode ?: stringResource(DesignR.string.none)))
            }
            if (state.animal == null) EmptyText(stringResource(DesignR.string.growth_no_animal))
        }
        val animal = state.animal
        if (animal != null) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(DesignR.string.growth_latest), state.summary.latestWeightKg?.let { Formatters.number(it, locale, 2) + " kg" })
                        InfoRow(stringResource(DesignR.string.growth_gmq_overall), state.summary.overallGmqKgPerDay?.let { Formatters.number(it, locale, 3) + " kg/j" })
                        InfoRow(stringResource(DesignR.string.growth_gmq_recent), state.summary.recentGmqKgPerDay?.let { Formatters.number(it, locale, 3) + " kg/j" })
                        InfoRow(stringResource(DesignR.string.growth_forecast), state.summary.commercialDate?.let { Formatters.date(it, locale) })
                        InfoRow(
                            stringResource(R.string.growth_commercial_target),
                            Formatters.number(state.commercialTargetKg, locale, 1) + " kg · " +
                                stringResource(
                                    if (state.commercialTargetIsDefault) R.string.growth_commercial_target_default
                                    else R.string.growth_commercial_target_user,
                                ),
                        )
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.growth_target_progress_title), style = MaterialTheme.typography.titleMedium)
                        if (state.targets.isEmpty()) {
                            Text(
                                stringResource(R.string.growth_target_none_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onOpenTargets) { Text(stringResource(R.string.growth_target_open)) }
                        } else if (animal.birthDate == null) {
                            Text(
                                stringResource(R.string.growth_target_no_birthdate),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val progress = state.targetProgress
                            if (progress == null) {
                                Text(
                                    stringResource(DesignR.string.calc_insufficient_data),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                InfoRow(stringResource(R.string.growth_target_expected), Formatters.number(progress.expectedWeightKg, locale, 2) + " kg")
                                Text(
                                    stringResource(R.string.growth_target_deviation, Formatters.number(progress.deviationPercent, locale, 1)),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (progress.alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    stringResource(if (progress.alert) R.string.growth_target_alert else R.string.growth_target_ok),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val required = state.requiredGmqKgPerDay
                            val targetDate = state.requiredGmqTargetDate
                            if (required != null && targetDate != null) {
                                InfoRow(
                                    stringResource(R.string.growth_required_gmq),
                                    stringResource(
                                        R.string.growth_required_gmq_value,
                                        Formatters.number(required, locale, 3),
                                        Formatters.number(state.commercialTargetKg, locale, 1),
                                        Formatters.date(targetDate, locale),
                                    ),
                                )
                            }
                            if (targetDate != null && targetDate.isBefore(state.today)) {
                                Text(
                                    stringResource(R.string.growth_required_gmq_overdue, Formatters.date(targetDate, locale)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle(stringResource(DesignR.string.growth_curve))
                if (state.weighings.size >= 2) {
                    WeightCurveChart(
                        points = state.weighings.map { it.toWeightPoint() },
                        targetCurve = state.targetCurve,
                        stageMarkers = state.stageMarkers,
                    )
                } else {
                    EmptyText(stringResource(DesignR.string.growth_curve_hint))
                }
                Button(onClick = { addingWeighing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.growth_add_weighing))
                }
                OutlinedButton(onClick = { barymetryOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.growth_barymetry_button))
                }
            }
            if (state.weighings.isEmpty()) {
                item { EmptyText(stringResource(DesignR.string.growth_weighings_empty)) }
            }
            items(state.weighings.sortedByDescending { it.weighingDate }, key = { it.id }) { weighing ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(Formatters.date(weighing.weighingDate, locale), style = MaterialTheme.typography.titleMedium)
                        Text(
                            Formatters.number(weighing.weightKg, locale, 2) + " kg · " +
                                stringResource(weightKindLabel(weighing.kind)) + " · " +
                                stringResource(weightStageLabel(weighing.stage)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        weighing.notes?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editingWeighing = weighing }) { Text(stringResource(DesignR.string.edit)) }
                            TextButton(onClick = { deletingWeighing = weighing }) { Text(stringResource(DesignR.string.delete)) }
                        }
                    }
                }
            }
        }
    }
    if (animalPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.growth_animal),
            options = state.animals.map { it.id to it.internalCode },
            selectedId = state.selectedId,
            allowNone = true,
            onSelect = viewModel::select,
            onDismiss = { animalPicker = false },
        )
    }
    if (addingWeighing || editingWeighing != null) {
        val existing = editingWeighing
        WeighingDialog(
            existing = existing,
            existingWeighings = state.weighings,
            onSave = { date, weight, kind, stage, notes ->
                if (existing == null) viewModel.addWeighing(date, weight, kind, stage, notes)
                else viewModel.saveWeighing(existing, date, weight, kind, stage, notes)
            },
            onDismiss = { addingWeighing = false; editingWeighing = null },
        )
    }
    if (barymetryOpen) {
        BarymetryDialog(state, barymetry, viewModel) { barymetryOpen = false }
    }
    deletingWeighing?.let { weighing ->
        ConfirmDialog(
            title = stringResource(R.string.growth_weighing_delete),
            message = stringResource(R.string.growth_weighing_delete_message),
            onConfirm = { viewModel.deleteWeighing(weighing.id) },
            onDismiss = { deletingWeighing = null },
        )
    }
}

/**
 * Dialogue de pesée (ajout ou édition G3). Champ notes (modèle existant, jamais exposé
 * jusque-là) ; avertissement NON bloquant si une pesée existe déjà ce jour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeighingDialog(
    existing: Weighing?,
    existingWeighings: List<Weighing>,
    onSave: (LocalDate, String, WeightKind, WeightStage, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = Locale.getDefault()
    var date by remember { mutableStateOf(existing?.weighingDate ?: LocalDate.now()) }
    var weight by remember { mutableStateOf(existing?.weightKg?.toString() ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: WeightKind.MEASURED) }
    var stage by remember { mutableStateOf(existing?.stage ?: WeightStage.GROWTH) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    val duplicate = existingWeighings
        .filter { it.weighingDate == date && it.id != existing?.id }
        .lastOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (existing == null) DesignR.string.growth_add_weighing else R.string.growth_weighing_edit))
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    weight, { weight = it },
                    label = { Text(stringResource(DesignR.string.label_weight_kg)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                duplicate?.let {
                    Text(
                        stringResource(R.string.growth_weighing_duplicate, Formatters.number(it.weightKg, locale, 2)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == WeightKind.MEASURED, { kind = WeightKind.MEASURED }, { Text(stringResource(DesignR.string.kind_measured)) })
                    FilterChip(kind == WeightKind.ESTIMATED, { kind = WeightKind.ESTIMATED }, { Text(stringResource(DesignR.string.kind_estimated)) })
                }
                Text(stringResource(DesignR.string.weighing_stage), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeightStage.entries.forEach { s ->
                        FilterChip(stage == s, { stage = s }, { Text(stringResource(weightStageLabel(s))) })
                    }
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
                onClick = { onSave(date, weight, kind, stage, notes); onDismiss() },
                enabled = weight.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}