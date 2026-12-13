@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.nutrition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.physioLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex

/**
 * LOT N3 — champs de profil animal du calculateur de besoins, EXTRAITS de RequirementsTab
 * pour être partagés à l'identique par l'onglet Besoins et l'onglet Optimiser (aucun doublon
 * de formulaire : même état [RequirementsForm], mêmes libellés, même comportement).
 */
@Composable
internal fun RequirementsProfileFields(
    form: RequirementsForm,
    onUpdate: ((RequirementsForm) -> RequirementsForm) -> Unit,
) {
    OutlinedTextField(
        form.weightText, { v -> onUpdate { it.copy(weightText = v) } },
        label = { Text(stringResource(R.string.needs_weight)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    Text(stringResource(R.string.sex), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Sex.entries.forEach { s ->
            FilterChip(form.sex == s, { onUpdate { it.copy(sex = s) } }, { Text(stringResource(sexLabel(s))) })
        }
    }
    Text(stringResource(R.string.needs_status), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PhysiologicalStatus.entries.forEach { s ->
            FilterChip(form.status == s, { onUpdate { it.copy(status = s) } }, { Text(stringResource(physioLabel(s))) })
        }
    }
    ToggleRow(stringResource(R.string.needs_late_gestation), form.lateGestation) { v -> onUpdate { it.copy(lateGestation = v) } }
    OutlinedTextField(
        form.litterText, { v -> onUpdate { it.copy(litterText = v) } },
        label = { Text(stringResource(R.string.needs_litter)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        form.milkText, { v -> onUpdate { it.copy(milkText = v) } },
        label = { Text(stringResource(R.string.needs_milk)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        form.gainText, { v -> onUpdate { it.copy(gainText = v) } },
        label = { Text(stringResource(R.string.needs_gain)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    ToggleRow(stringResource(R.string.needs_flushing), form.flushing) { v -> onUpdate { it.copy(flushing = v) } }
    ToggleRow(stringResource(R.string.needs_ram_season), form.ramSeason) { v -> onUpdate { it.copy(ramSeason = v) } }
}

/** Ligne libellé + interrupteur (extraite de RequirementsTab, partagée Besoins/Optimiser). */
@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}