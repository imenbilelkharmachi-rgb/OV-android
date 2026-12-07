package com.ovigest.feature.flock

import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.domain.model.LifeStatus

/**
 * Composants spécifiques au cheptel.
 * Les composants génériques (InfoRow, SectionTitle, EmptyText, SelectorDialog,
 * ConfirmDialog, ErrorText, DatePickerField) vivent désormais dans core/designsystem
 * et sont partagés par tous les modules du LOT 1.
 */
@Composable
fun LifeStatusBadge(status: LifeStatus) {
    val (labelRes, color) = when (status) {
        LifeStatus.ALIVE -> R.string.status_alive to MaterialTheme.colorScheme.primary
        LifeStatus.SOLD -> R.string.status_sold to MaterialTheme.colorScheme.tertiary
        LifeStatus.DEAD -> R.string.status_dead to MaterialTheme.colorScheme.error
        LifeStatus.LOST -> R.string.status_lost to MaterialTheme.colorScheme.error
        LifeStatus.CULLED -> R.string.status_culled to MaterialTheme.colorScheme.secondary
    }
    AssistChip(onClick = {}, label = { Text(stringResource(labelRes), color = color) })
}