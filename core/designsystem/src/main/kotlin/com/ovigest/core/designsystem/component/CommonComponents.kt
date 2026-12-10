package com.ovigest.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** Ligne libellé / valeur. Alignements relatifs → miroir automatique en RTL arabe. */
@Composable
fun InfoRow(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value ?: "—", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

/** Dialogue de sélection générique (animal, race, lot, campagne, bélier, brebis…). */
@Composable
fun SelectorDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    allowNone: Boolean = true,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                if (allowNone) {
                    item {
                        TextButton(onClick = { onSelect(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.none))
                        }
                    }
                }
                items(options) { (id, label) ->
                    TextButton(onClick = { onSelect(id); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (id == selectedId) "✓ $label" else label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Champ date réutilisable : bouton + DatePicker Material3.
 * [allowFutureDates] = false interdit les dates futures (pesées, saillies, mises bas, chaleurs).
 * Conversion UTC cohérente avec le reste de l'application (pas de décalage de jour).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerField(
    label: String,
    date: LocalDate?,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    allowFutureDates: Boolean = true,
) {
    var showPicker by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { showPicker = true }, modifier = modifier.fillMaxWidth()) {
        Text("$label : " + (date?.let { Formatters.date(it, Locale.getDefault()) } ?: stringResource(R.string.none)))
    }
    if (showPicker) {
        val todayMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli() ?: todayMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    allowFutureDates || utcTimeMillis <= todayMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let {
                        onDateSelected(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state = dateState) }
    }
}

/**
 * Traduction des clés d'erreur métier stables (aucune donnée sensible affichée).
 *
 * CORRECTIF DB‑7 : la carte ci‑dessous reste la référence pour les clés historiques
 * (comportement STRICTEMENT inchangé). Pour toute clé non listée, on résout désormais
 * dynamiquement la ressource de chaîne fusionnée dans l'application (getIdentifier) avant
 * de retomber sur error_unexpected. Cela permet aux modules données (core/database) de
 * publier leurs propres clés d'erreur d'intégrité trilingues — p. ex. error_location_cycle —
 * sans modifier ce fichier à chaque nouvelle garde, et corrige au passage les clés déjà
 * émises mais non mappées (p. ex. growth_error_target_duplicate). Aucune régression :
 * une clé introuvable retombe sur error_unexpected exactement comme avant.
 */
@Composable
fun ErrorText(errorKey: String?) {
    if (errorKey == null) return
    val res = when (errorKey) {
        "error_farm_name_required" -> R.string.error_farm_name_required
        "error_currency_unsupported" -> R.string.error_currency_unsupported
        "error_code_required" -> R.string.error_code_required
        "error_code_duplicate" -> R.string.error_code_duplicate
        "error_ear_tag_duplicate" -> R.string.error_ear_tag_duplicate
        "error_weight_positive" -> R.string.error_weight_positive
        "error_birth_date_future" -> R.string.error_birth_date_future
        "error_date_future" -> R.string.error_date_future
        "error_animal_not_found" -> R.string.error_animal_not_found
        "error_lot_not_found" -> R.string.error_lot_not_found
        "error_import_too_large" -> R.string.error_import_too_large
        "error_import_empty" -> R.string.error_import_empty
        "error_import_unreadable" -> R.string.error_import_unreadable
        "error_path_traversal" -> R.string.error_path_traversal
        "error_breed_name_required" -> R.string.error_breed_name_required
        "error_gestation_range" -> R.string.error_gestation_range
        "error_campaign_name_required" -> R.string.error_campaign_name_required
        "error_sex_mismatch" -> R.string.error_sex_mismatch
        "error_self_mating" -> R.string.error_self_mating
        "error_date_range" -> R.string.error_date_range
        "error_lambs_required" -> R.string.error_lambs_required
        "error_weighing_target" -> R.string.error_weighing_target
        "error_target_invalid" -> R.string.error_target_invalid
        "error_famacha_range" -> R.string.error_famacha_range
        "error_quantity_positive" -> R.string.error_quantity_positive
        "error_stock_not_found" -> R.string.error_stock_not_found
        "error_stock_negative" -> R.string.error_stock_negative
        "error_ingredient_positive" -> R.string.error_ingredient_positive
        "error_amount_positive" -> R.string.error_amount_positive
        "error_animal_not_alive" -> R.string.error_animal_not_alive
        "error_pedigree_cycle" -> R.string.error_pedigree_cycle
        "error_not_found" -> R.string.error_not_found
        "error_treatment_name_required" -> R.string.error_treatment_name_required
        "error_duration_invalid" -> R.string.error_duration_invalid
        "error_withdrawal_invalid" -> R.string.error_withdrawal_invalid
        "error_medication_name_required" -> R.string.error_medication_name_required
        "error_vaccine_name_required" -> R.string.error_vaccine_name_required
        "error_vaccine_disease_required" -> R.string.error_vaccine_disease_required
        "error_epg_invalid" -> R.string.error_epg_invalid
        "error_feed_name_required" -> R.string.error_feed_name_required
        "error_feed_values_invalid" -> R.string.error_feed_values_invalid
        "error_feedstuff_in_use" -> R.string.error_feedstuff_in_use
        "error_stock_quantity_invalid" -> R.string.error_stock_quantity_invalid
        "error_threshold_invalid" -> R.string.error_threshold_invalid
        "error_ration_name_required" -> R.string.error_ration_name_required
        "error_distribution_target" -> R.string.error_distribution_target
        "error_breed_in_use" -> R.string.error_breed_in_use
        "error_location_in_use" -> R.string.error_location_in_use
        "error_equipment_in_use" -> R.string.error_equipment_in_use
        "error_partner_in_use" -> R.string.error_partner_in_use
        "error_label_required" -> R.string.error_label_required
        "error_location_name_required" -> R.string.error_location_name_required
        "error_equipment_name_required" -> R.string.error_equipment_name_required
        "error_task_title_required" -> R.string.error_task_title_required
        "error_cost_invalid" -> R.string.error_cost_invalid
        "error_task_not_planned" -> R.string.error_task_not_planned
        "error_report_empty" -> R.string.error_report_empty
        "error_export_failed" -> R.string.error_export_failed
        "error_backup_password_weak" -> R.string.error_backup_password_weak
        "error_backup_password_required" -> R.string.error_backup_password_required
        "error_backup_invalid" -> R.string.error_backup_invalid
        "error_backup_version" -> R.string.error_backup_version
        "error_backup_checksum" -> R.string.error_backup_checksum
        "error_backup_schema_newer" -> R.string.error_backup_schema_newer
        "error_backup_schema_mismatch" -> R.string.error_backup_schema_mismatch
        "error_backup_no_changes" -> R.string.error_backup_no_changes
        "error_backup_kind_mismatch" -> R.string.error_backup_kind_mismatch
        "error_restore_dependencies" -> R.string.error_restore_dependencies
        "error_backup_file_missing" -> R.string.error_backup_file_missing
        "error_backup_device_key" -> R.string.error_backup_device_key
        "error_backup_safety_failed" -> R.string.error_backup_safety_failed
        "error_sync_permissions" -> R.string.error_sync_permissions
        "error_sync_start" -> R.string.error_sync_start
        "error_sync_connect" -> R.string.error_sync_connect
        "error_sync_disconnected" -> R.string.error_sync_disconnected
        "error_sync_untrusted" -> R.string.error_sync_untrusted
        "error_sync_protocol" -> R.string.error_sync_protocol
        "error_sync_schema" -> R.string.error_sync_schema
        "error_sync_dependencies" -> R.string.error_sync_dependencies
        "error_sync_timeout" -> R.string.error_sync_timeout
        "error_sync_conflict_state" -> R.string.error_sync_conflict_state
        else -> {
            val context = LocalContext.current
            val dynamic = context.resources.getIdentifier(errorKey, "string", context.packageName)
            if (dynamic != 0) dynamic else R.string.error_unexpected
        }
    }
    Text(stringResource(res), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}