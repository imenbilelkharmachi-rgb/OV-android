package com.ovigest.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Vaccine
import java.time.LocalDate

/**
 * LOT H4 — dialogue de session de VACCINATION par lot.
 * Composable PUR (aucun ViewModel), pattern HealthSessionDialog : piloté par l'appelant.
 *
 * Le rappel (nextDueDate) n'est pas saisi ici : il est CALCULÉ par le repository depuis
 * la durée de revaccination du vaccin (comportement identique à la saisie unitaire).
 * La déduplication animal + vaccin + date est assurée par HealthSessionLogic.planVaccinations.
 */
@Composable
fun VaccinationSessionDialog(
    lots: List<Lot>,
    vaccines: List<Vaccine>,
    busy: Boolean,
    blockKey: HealthSessionLogic.Block?,
    onDismiss: () -> Unit,
    onSave: (String, VaccinationSessionForm) -> Unit,
) {
    var lotId by remember { mutableStateOf<String?>(null) }
    var vaccineId by remember { mutableStateOf<String?>(null) }
    var lotPicker by remember { mutableStateOf(false) }
    var vaccinePicker by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var batch by remember { mutableStateOf("") }
    var administeredBy by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.health_session_vaccinate_lot)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(lots.firstOrNull { it.id == lotId }?.name ?: stringResource(DesignR.string.lot))
                }
                OutlinedButton(onClick = { vaccinePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.vaccination_vaccine) + " : " +
                            (vaccines.firstOrNull { it.id == vaccineId }?.name ?: stringResource(DesignR.string.none)),
                    )
                }
                DatePickerField(
                    stringResource(R.string.health_h4_vaccination_date),
                    date,
                    { date = it },
                    allowFutureDates = false,
                )
                OutlinedTextField(
                    value = batch, onValueChange = { batch = it },
                    label = { Text(stringResource(DesignR.string.vaccination_batch)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = administeredBy, onValueChange = { administeredBy = it },
                    label = { Text(stringResource(DesignR.string.vaccination_administered_by)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.health_session_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (blockKey != null) {
                    Text(
                        stringResource(vaccinationBlockMessage(blockKey)),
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
                    val vaccine = vaccineId
                    if (target != null && vaccine != null) {
                        onSave(
                            target,
                            VaccinationSessionForm(
                                vaccineId = vaccine,
                                date = date,
                                batch = batch,
                                administeredBy = administeredBy,
                                notes = notes,
                            ),
                        )
                    }
                },
                enabled = !busy && lotId != null && vaccineId != null,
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
    if (vaccinePicker) {
        SelectorDialog(
            stringResource(DesignR.string.vaccination_vaccine),
            vaccines.map { it.id to it.name },
            vaccineId,
            false,
            { id -> id?.let { vaccineId = it } },
        ) { vaccinePicker = false }
    }
}

private fun vaccinationBlockMessage(block: HealthSessionLogic.Block): Int = when (block) {
    HealthSessionLogic.Block.EMPTY_NAME -> R.string.health_session_block_name
    HealthSessionLogic.Block.EMPTY_VACCINE -> R.string.health_session_block_vaccine
    HealthSessionLogic.Block.INVALID_DURATION -> R.string.health_session_block_duration
    HealthSessionLogic.Block.INVALID_WITHDRAWAL -> R.string.health_session_block_withdrawal
    HealthSessionLogic.Block.FUTURE_DATE -> R.string.health_session_block_future
    HealthSessionLogic.Block.NO_ANIMALS -> R.string.health_session_block_no_animals
}