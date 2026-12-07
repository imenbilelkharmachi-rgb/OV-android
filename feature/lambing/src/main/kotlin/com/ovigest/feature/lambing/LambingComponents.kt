package com.ovigest.feature.lambing

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.Vitality

/** Erreurs du module (clés locales), sinon délégation au traducteur partagé. */
@Composable
internal fun LambingError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "lambing_error_foster_required" -> ModuleError(R.string.lambing_error_foster_required)
        "lambing_error_foster_invalid" -> ModuleError(R.string.lambing_error_foster_invalid)
        "lambing_error_death_before_birth" -> ModuleError(R.string.lambing_error_death_before_birth)
        "lambing_error_weaning_before_birth" -> ModuleError(R.string.lambing_error_weaning_before_birth)
        "lambing_error_no_weanable" -> ModuleError(R.string.lambing_error_no_weanable)
        else -> ErrorText(errorKey)
    }
}

@Composable
private fun ModuleError(@StringRes res: Int) {
    Text(
        stringResource(res),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@StringRes
internal fun vitalityLabel(vitality: Vitality): Int = when (vitality) {
    Vitality.VIGOROUS -> R.string.lambing_vitality_vigorous
    Vitality.WEAK -> R.string.lambing_vitality_weak
    Vitality.CRITICAL -> R.string.lambing_vitality_critical
}

@Composable
internal fun vitalityColor(vitality: Vitality): Color = when (vitality) {
    Vitality.VIGOROUS -> MaterialTheme.colorScheme.primary
    Vitality.WEAK -> MaterialTheme.colorScheme.tertiary
    Vitality.CRITICAL -> MaterialTheme.colorScheme.error
}

/** Ligne libellé + interrupteur (alignements relatifs : miroir automatique en RTL). */
@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * Champs de soins néonatals PARTAGÉS : saisie d'agnelage (lot 2) et édition post-naissance (lot 3).
 * Stateless : l'état appartient à l'appelant (brouillon UI ou agneau enregistré).
 * Le colostrum est tri-état : inconnu / reçu / non reçu — « inconnu » n'est jamais forcé à « non ».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NeonatalCareFields(
    vitality: Vitality?,
    colostrumReceived: Boolean?,
    adoption: Boolean,
    fosterMotherId: String?,
    artificialRearing: Boolean,
    notes: String,
    fosterOptions: List<Pair<String, String>>,
    codes: Map<String, String>,
    onVitality: (Vitality?) -> Unit,
    onColostrum: (Boolean?) -> Unit,
    onAdoption: (Boolean) -> Unit,
    onFosterMother: (String?) -> Unit,
    onArtificialRearing: (Boolean) -> Unit,
    onNotes: (String) -> Unit,
) {
    var fosterPicker by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.lambing_vitality), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                vitality == null,
                { onVitality(null) },
                { Text(stringResource(DesignR.string.none)) },
            )
            Vitality.entries.forEach { value ->
                FilterChip(
                    vitality == value,
                    { onVitality(value) },
                    { Text(stringResource(vitalityLabel(value)), color = vitalityColor(value)) },
                )
            }
        }
        Text(stringResource(R.string.lambing_colostrum), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                colostrumReceived == null,
                { onColostrum(null) },
                { Text(stringResource(DesignR.string.none)) },
            )
            FilterChip(
                colostrumReceived == true,
                { onColostrum(true) },
                { Text(stringResource(R.string.lambing_colostrum_yes)) },
            )
            FilterChip(
                colostrumReceived == false,
                { onColostrum(false) },
                { Text(stringResource(R.string.lambing_colostrum_no)) },
            )
        }
        ToggleRow(stringResource(R.string.lambing_adoption), adoption, onAdoption)
        if (adoption) {
            OutlinedButton(onClick = { fosterPicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.lambing_foster_mother) + " : " +
                        (codes[fosterMotherId] ?: stringResource(DesignR.string.none)),
                )
            }
        }
        ToggleRow(stringResource(R.string.lambing_artificial_rearing), artificialRearing, onArtificialRearing)
        OutlinedTextField(
            value = notes,
            onValueChange = onNotes,
            label = { Text(stringResource(R.string.lambing_lamb_notes)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (fosterPicker) {
        SelectorDialog(
            title = stringResource(R.string.lambing_foster_mother),
            options = fosterOptions,
            selectedId = fosterMotherId,
            allowNone = true,
            onSelect = onFosterMother,
            onDismiss = { fosterPicker = false },
        )
    }
}

/** Restitution des soins néonatals d'un agneau (détail d'agnelage). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NeonatalBadges(lamb: LambBirth, codes: Map<String, String>) {
    if (lamb.outcome != LambOutcome.LIVE) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lamb.vitality?.let { vitality ->
            AssistChip(onClick = {}, label = {
                Text(stringResource(vitalityLabel(vitality)), color = vitalityColor(vitality))
            })
        }
        lamb.colostrumReceived?.let { received ->
            AssistChip(onClick = {}, label = {
                Text(
                    stringResource(R.string.lambing_colostrum) + " " + if (received) "✓" else "✗",
                    color = if (received) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            })
        }
        if (lamb.adoption) {
            AssistChip(onClick = {}, label = {
                Text(
                    stringResource(R.string.lambing_adoption) +
                        (lamb.fosterMotherId?.let { " · " + (codes[it] ?: "—") } ?: ""),
                )
            })
        }
        if (lamb.artificialRearing) {
            AssistChip(onClick = {}, label = { Text(stringResource(R.string.lambing_artificial_rearing)) })
        }
    }
    lamb.notes?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}