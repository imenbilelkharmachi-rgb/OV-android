package com.ovigest.feature.growth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.weightStageLabel
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.zootech.GirthModel
import com.ovigest.core.zootech.WeightEstimation
import com.ovigest.core.zootech.ZootechResult
import java.time.LocalDate
import java.util.Locale

/**
 * LOT G5 — dialogue de barymétrie : estimer le poids SANS balance depuis le tour de
 * poitrine, avec modèle documenté (plage validée affichée), intervalle de confiance,
 * étalonnage optionnel sur un poids réel connu, puis enregistrement comme pesée
 * ESTIMÉE via le pipeline existant (AddWeighingUseCase : validation + changelog +
 * événement). La note de la pesée trace la méthode (PT en cm + modèle).
 *
 * Calcul O(1) sur le thread UI (même convention que les dialogues de saisie existants) ;
 * aucune écriture tant que l'éleveur n'a pas confirmé. Avertissement doublon-jour NON
 * bloquant (pattern WeighingDialog).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BarymetryDialog(
    state: GrowthUiState,
    barymetry: BarymetryUiState,
    viewModel: GrowthViewModel,
    onDismiss: () -> Unit,
) {
    val locale = Locale.getDefault()
    var date by remember { mutableStateOf(state.today) }
    var girthText by remember { mutableStateOf("") }
    var measuredText by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf(WeightStage.GROWTH) }

    val girth = BarymetryLogic.parseGirth(girthText)
    val estimate: ZootechResult<Double>? = remember(girth, barymetry.model, barymetry.calibrationFactor) {
        girth?.let { WeightEstimation.estimateFromHeartGirth(it, barymetry.model, barymetry.calibrationFactor) }
    }
    val estimatedKg = (estimate as? ZootechResult.Estimated)?.value
    val band = estimatedKg?.let { WeightEstimation.confidenceBandKg(it, barymetry.model) }
    val duplicate = state.weighings.filter { it.weighingDate == date }.lastOrNull()

    // Chaînes pré-résolues en composition (stringResource interdit dans onClick).
    val modelLabel = stringResource(girthModelLabel(barymetry.model))
    val girthFormatted = girth?.let { Formatters.number(it, locale, 0) } ?: ""
    val note = stringResource(R.string.growth_barymetry_note, girthFormatted, modelLabel)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.growth_barymetry_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.animal?.let {
                    Text(it.internalCode, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    stringResource(R.string.growth_barymetry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(
                    girthText, { girthText = it },
                    label = { Text(stringResource(R.string.growth_barymetry_girth)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.growth_barymetry_model_title), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GirthModel.entries.forEach { model ->
                        FilterChip(
                            barymetry.model == model,
                            { viewModel.setGirthModel(model) },
                            { Text(stringResource(girthModelLabel(model))) },
                        )
                    }
                }
                Text(
                    stringResource(
                        R.string.growth_barymetry_model_range,
                        Formatters.number(barymetry.model.minGirthCm, locale, 0),
                        Formatters.number(barymetry.model.maxGirthCm, locale, 0),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    girthText.isBlank() -> Unit
                    girth == null -> Text(
                        stringResource(R.string.growth_error_girth_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    estimatedKg == null -> Text(
                        stringResource(R.string.growth_error_girth_range),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                AssistChip(onClick = {}, label = { Text(stringResource(DesignR.string.estimated_badge)) })
                                Text(stringResource(R.string.growth_barymetry_result), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Formatters.number(estimatedKg, locale, 1) + " kg",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                band?.let {
                                    Text(
                                        stringResource(
                                            R.string.growth_barymetry_band,
                                            Formatters.number(it.first, locale, 1),
                                            Formatters.number(it.second, locale, 1),
                                            Formatters.number(barymetry.model.relativeErrorPercent, locale, 1),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (barymetry.calibrated) {
                                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.growth_barymetry_calibrated_badge)) })
                                }
                                Text(
                                    stringResource(
                                        when (barymetry.model) {
                                            GirthModel.FAT_TAILED -> R.string.growth_barymetry_source_fat
                                            GirthModel.HAIR_EWE -> R.string.growth_barymetry_source_hair
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                duplicate?.let {
                    Text(
                        stringResource(R.string.growth_weighing_duplicate, Formatters.number(it.weightKg, locale, 2)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Text(stringResource(DesignR.string.weighing_stage), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeightStage.entries.forEach { s ->
                        FilterChip(stage == s, { stage = s }, { Text(stringResource(weightStageLabel(s))) })
                    }
                }
                SectionTitle(stringResource(R.string.growth_barymetry_calibration_title))
                Text(
                    stringResource(R.string.growth_barymetry_calibration_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (barymetry.lastMeasuredKg != null && barymetry.lastMeasuredDate != null) {
                    Text(
                        stringResource(
                            R.string.growth_barymetry_last_measured,
                            Formatters.number(barymetry.lastMeasuredKg, locale, 1),
                            Formatters.date(barymetry.lastMeasuredDate, locale),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (barymetry.calibrated) {
                    InfoRow(
                        stringResource(R.string.growth_barymetry_calibration_factor),
                        Formatters.number(barymetry.calibrationFactor, locale, 3),
                    )
                    if (barymetry.calibrationRefKg != null && barymetry.calibrationGirthCm != null && barymetry.calibrationDate != null) {
                        Text(
                            stringResource(
                                R.string.growth_barymetry_calibration_ref,
                                Formatters.number(barymetry.calibrationRefKg, locale, 1),
                                Formatters.number(barymetry.calibrationGirthCm, locale, 0),
                                Formatters.date(barymetry.calibrationDate, locale),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::resetBarymetryCalibration) {
                        Text(stringResource(R.string.growth_barymetry_calibration_reset))
                    }
                }
                OutlinedTextField(
                    measuredText, { measuredText = it },
                    label = { Text(stringResource(R.string.growth_barymetry_measured)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { viewModel.calibrateBarymetry(girthText, measuredText) },
                    enabled = girth != null && measuredText.isNotBlank() && !state.busy,
                ) { Text(stringResource(R.string.growth_barymetry_calibrate)) }
                GrowthError(state.errorKey)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (estimatedKg != null && girth != null) {
                        viewModel.saveEstimatedWeighing(date, BarymetryLogic.roundForRecord(estimatedKg), stage, note)
                        onDismiss()
                    }
                },
                enabled = estimatedKg != null && state.selectedId != null && !state.busy,
            ) { Text(stringResource(R.string.growth_barymetry_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

@StringRes
private fun girthModelLabel(model: GirthModel): Int = when (model) {
    GirthModel.FAT_TAILED -> R.string.growth_barymetry_model_fat
    GirthModel.HAIR_EWE -> R.string.growth_barymetry_model_hair
}