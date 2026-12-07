package com.ovigest.feature.lambing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.kindlingEaseLabel
import com.ovigest.core.designsystem.component.lambOutcomeLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.Sex
import com.ovigest.feature.lambing.R as LambingR
import java.util.Locale

/**
 * Saisie d'agnelage :
 * LOT 1 — saillie liée (suggestion automatique) et père déduit ; avertissements non bloquants.
 * LOT 2 — soins néonatals par agneau (uniquement né vivant).
 * LOT 4 — stepper du nombre d'agneaux et section néonatale repliable (ouverte par défaut).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LambingRecordScreen(onDone: () -> Unit, viewModel: LambingRecordViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    val locale = Locale.getDefault()
    val fosterOptions = state.fosterCandidates.map { it.id to it.internalCode }
    var motherPicker by remember { mutableStateOf(false) }
    var matingPicker by remember { mutableStateOf(false) }
    var ramPicker by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = { motherPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(DesignR.string.kindling_mother) + " : " +
                    (state.mothers.firstOrNull { it.id == state.motherId }?.internalCode
                        ?: stringResource(DesignR.string.none)),
            )
        }
        DatePickerField(stringResource(DesignR.string.kindling_date), state.date, viewModel::setDate, allowFutureDates = false)
        Text(stringResource(DesignR.string.kindling_ease), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KindlingEase.entries.forEach { ease ->
                FilterChip(state.ease == ease, { viewModel.setEase(ease) }, { Text(stringResource(kindlingEaseLabel(ease))) })
            }
        }

        // ---- LOT 1 : saillie liée & père ----
        if (state.motherId != null) {
            SectionTitle(stringResource(LambingR.string.lambing_mating_section))
            Text(
                stringResource(LambingR.string.lambing_mating_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { matingPicker = true }, modifier = Modifier.fillMaxWidth()) {
                val selected = state.selectedMating
                Text(
                    stringResource(LambingR.string.lambing_mating_label) + " : " +
                        (selected?.let { matingLabel(it, state.codes, locale) }
                            ?: stringResource(LambingR.string.lambing_mating_none)),
                )
            }
            if (state.matings.isEmpty()) {
                Text(
                    stringResource(LambingR.string.lambing_no_mating_candidates),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.selectedMating?.ramId != null) {
                InfoRow(
                    stringResource(LambingR.string.lambing_father_derived),
                    state.codes[state.effectiveFatherId] ?: stringResource(DesignR.string.none),
                )
            } else {
                OutlinedButton(onClick = { ramPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(LambingR.string.lambing_father_manual) + " : " +
                            (state.codes[state.fatherId] ?: stringResource(DesignR.string.none)),
                    )
                }
            }
            if (state.warnings.isNotEmpty()) {
                SectionTitle(stringResource(LambingR.string.lambing_warnings_title))
                state.warnings.forEach { warning ->
                    Text(
                        stringResource(warningLabel(warning)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            OutlinedTextField(
                value = state.notes,
                onValueChange = viewModel::setNotes,
                label = { Text(stringResource(LambingR.string.lambing_notes)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
        }

        // ---- Agneaux : stepper (LOT 4) ----
        SectionTitle(stringResource(DesignR.string.lambs_title))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(LambingR.string.lambing_lamb_count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { viewModel.setLambCount(state.lambs.size - 1) },
                enabled = state.lambs.size > LambingRecordViewModel.MIN_LAMBS,
            ) { Text("−") }
            Text(
                Formatters.number(state.lambs.size.toDouble(), locale, 0),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            OutlinedButton(
                onClick = { viewModel.setLambCount(state.lambs.size + 1) },
                enabled = state.lambs.size < LambingRecordViewModel.MAX_LAMBS,
            ) { Text("+") }
        }

        state.lambs.forEachIndexed { index, lamb ->
            // Identité stable : l'état d'ouverture suit l'agneau, pas l'index (retrait sans décalage).
            var careExpanded by rememberSaveable(lamb.key) { mutableStateOf(true) }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${stringResource(DesignR.string.lamb_label)} ${index + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.removeLamb(index) }) {
                            Text(stringResource(DesignR.string.lamb_remove))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Sex.entries.forEach { sex ->
                            FilterChip(
                                lamb.sex == sex,
                                { viewModel.updateLamb(index) { it.copy(sex = sex) } },
                                { Text(stringResource(sexLabel(sex))) },
                            )
                        }
                    }
                    Text(stringResource(DesignR.string.lamb_outcome), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LambOutcome.entries.forEach { outcome ->
                            FilterChip(
                                lamb.outcome == outcome,
                                { viewModel.setOutcome(index, outcome) },
                                { Text(stringResource(lambOutcomeLabel(outcome))) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = lamb.weightText,
                        onValueChange = { v -> viewModel.updateLamb(index) { it.copy(weightText = v) } },
                        label = { Text(stringResource(DesignR.string.lamb_birth_weight)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // ---- LOT 2 : soins néonatals (agneau né vivant uniquement) ----
                    if (lamb.outcome == LambOutcome.LIVE) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(LambingR.string.lambing_neonatal_section),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { careExpanded = !careExpanded }) {
                                Icon(
                                    if (careExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(LambingR.string.lambing_neonatal_section),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (careExpanded) {
                            NeonatalCareFields(
                                vitality = lamb.vitality,
                                colostrumReceived = lamb.colostrumReceived,
                                adoption = lamb.adoption,
                                fosterMotherId = lamb.fosterMotherId,
                                artificialRearing = lamb.artificialRearing,
                                notes = lamb.notes,
                                fosterOptions = fosterOptions,
                                codes = state.codes,
                                onVitality = { v -> viewModel.updateLamb(index) { it.copy(vitality = v) } },
                                onColostrum = { v -> viewModel.updateLamb(index) { it.copy(colostrumReceived = v) } },
                                onAdoption = { v -> viewModel.setAdoption(index, v) },
                                onFosterMother = { id -> viewModel.updateLamb(index) { it.copy(fosterMotherId = id) } },
                                onArtificialRearing = { v -> viewModel.updateLamb(index) { it.copy(artificialRearing = v) } },
                                onNotes = { v -> viewModel.updateLamb(index) { it.copy(notes = v) } },
                            )
                        }
                    }
                }
            }
        }
        LambingError(state.errorKey)
        Button(
            onClick = viewModel::submit,
            enabled = !state.saving && state.motherId != null && state.lambs.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text(stringResource(if (state.saving) DesignR.string.kindling_saving else DesignR.string.kindling_save))
        }
        Spacer(Modifier.height(24.dp))
    }

    if (motherPicker) {
        SelectorDialog(
            title = stringResource(DesignR.string.kindling_mother),
            options = state.mothers.map { it.id to it.internalCode },
            selectedId = state.motherId,
            allowNone = true,
            onSelect = viewModel::setMother,
            onDismiss = { motherPicker = false },
        )
    }
    if (matingPicker) {
        SelectorDialog(
            title = stringResource(LambingR.string.lambing_mating_label),
            options = state.matings.map { it.id to matingLabel(it, state.codes, locale) },
            selectedId = state.matingId,
            allowNone = true,
            onSelect = viewModel::selectMating,
            onDismiss = { matingPicker = false },
        )
    }
    if (ramPicker) {
        SelectorDialog(
            title = stringResource(LambingR.string.lambing_father_manual),
            options = state.rams.map { it.id to it.internalCode },
            selectedId = state.fatherId,
            allowNone = true,
            onSelect = viewModel::setFather,
            onDismiss = { ramPicker = false },
        )
    }
}

/** Libellé d'une saillie : date · bélier · date prévisionnelle (si calculée). */
private fun matingLabel(mating: Mating, codes: Map<String, String>, locale: Locale): String =
    buildString {
        append(Formatters.date(mating.matingDate, locale))
        append(" · ")
        append(codes[mating.ramId] ?: "—")
        mating.expectedKindlingDate?.let {
            append(" · ")
            append(Formatters.date(it, locale))
        }
    }

private fun warningLabel(warning: RecordWarning): Int = when (warning) {
    RecordWarning.SHORT_INTERVAL -> LambingR.string.lambing_warning_short_interval
    RecordWarning.YOUNG_MOTHER -> LambingR.string.lambing_warning_young_mother
    RecordWarning.GESTATION_GAP -> LambingR.string.lambing_warning_gestation_gap
}