package com.ovigest.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.Lot
import java.time.LocalDate

/**
 * LOT H3 — dialogue de session de traitement par lot.
 * Composable PUR (aucun ViewModel) : piloté par l'appelant, testable indépendamment.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthSessionDialog(
    lots: List<Lot>,
    busy: Boolean,
    blockKey: HealthSessionLogic.Block?,
    onDismiss: () -> Unit,
    onSave: (String, TreatmentSessionForm) -> Unit,
) {
    var lotId by remember { mutableStateOf<String?>(null) }
    var lotPicker by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var route by remember { mutableStateOf<AdministrationRoute?>(null) }
    var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
    var duration by remember { mutableStateOf("1") }
    var meat by remember { mutableStateOf("") }
    var milk by remember { mutableStateOf("") }
    var prescriber by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val parsedDate = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.health_session_treat_lot)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(lots.firstOrNull { it.id == lotId }?.name ?: stringResource(DesignR.string.lot))
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.health_session_medication)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dose, onValueChange = { dose = it },
                    label = { Text(stringResource(R.string.health_session_dose)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = unit, onValueChange = { unit = it },
                    label = { Text(stringResource(R.string.health_session_unit)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.health_session_route), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdministrationRoute.entries.forEach { option ->
                        FilterChip(
                            selected = route == option,
                            onClick = { route = if (route == option) null else option },
                            label = { Text(option.name) },
                        )
                    }
                }
                OutlinedTextField(
                    value = dateText, onValueChange = { dateText = it },
                    label = { Text(stringResource(R.string.health_session_date)) },
                    isError = parsedDate == null,
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = duration, onValueChange = { duration = it },
                    label = { Text(stringResource(R.string.health_session_duration)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = meat, onValueChange = { meat = it },
                    label = { Text(stringResource(R.string.health_session_meat)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = milk, onValueChange = { milk = it },
                    label = { Text(stringResource(R.string.health_session_milk)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prescriber, onValueChange = { prescriber = it },
                    label = { Text(stringResource(R.string.health_session_prescriber)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.health_session_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (blockKey != null) {
                    Text(
                        stringResource(blockMessage(blockKey)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = lotId
                    val date = parsedDate
                    if (target != null && date != null) {
                        onSave(
                            target,
                            TreatmentSessionForm(
                                medicationId = null,
                                name = name,
                                doseText = dose,
                                unit = unit,
                                route = route,
                                start = date,
                                durationText = duration,
                                meatText = meat,
                                milkText = milk,
                                prescriber = prescriber,
                                notes = notes,
                            ),
                        )
                    }
                },
                enabled = !busy && lotId != null && name.isNotBlank() && parsedDate != null,
            ) { Text(stringResource(R.string.health_session_start)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) }
        },
    )

    if (lotPicker) {
        SelectorDialog(
            stringResource(DesignR.string.lot),
            lots.map { it.id to it.name },
            lotId,
            true,
            { lotId = it },
        ) { lotPicker = false }
    }
}

private fun blockMessage(block: HealthSessionLogic.Block): Int = when (block) {
    HealthSessionLogic.Block.EMPTY_NAME -> R.string.health_session_block_name
    HealthSessionLogic.Block.EMPTY_VACCINE -> R.string.health_session_block_vaccine
    HealthSessionLogic.Block.INVALID_DURATION -> R.string.health_session_block_duration
    HealthSessionLogic.Block.INVALID_WITHDRAWAL -> R.string.health_session_block_withdrawal
    HealthSessionLogic.Block.FUTURE_DATE -> R.string.health_session_block_future
    HealthSessionLogic.Block.NO_ANIMALS -> R.string.health_session_block_no_animals
}