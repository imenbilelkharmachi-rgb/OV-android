package com.ovigest.feature.reproduction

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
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
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.matingMethodLabel
import com.ovigest.core.designsystem.component.pregnancyResultLabel
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MatingCampaign
import com.ovigest.core.domain.model.MatingMethod
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/**
 * LOT R3 — module Reproduction : synthèse (KPI + statuts + agenda), saillies (filtres,
 * édition, avertissements), gestations (historique complet par brebis, re-contrôle,
 * saillie liée explicite), chaleurs (prédiction + retour suspecté), campagnes (avancement).
 * Toutes les valeurs proviennent de l'état réactif ; un dénominateur nul reste « — ».
 *
 * LOT R4 (additif) — onglet Béliers (audit de fertilité), bilans de campagne + vagues
 * d'agnelage, rappels persistants dédupliqués (diagnostic / retour / agnelage), aperçu
 * de la date prévisionnelle calculée par la race, garde-fou post-partum. Les composables
 * R4 vivent dans ReproductionPilotTabs.kt ; aucun calcul n'est fait dans l'UI.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReproductionScreen(viewModel: ReproductionViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pilot by viewModel.pilot.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var picker by remember { mutableStateOf<ReproPicker?>(null) }
    val today = remember { LocalDate.now() }

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(
                R.string.repro_tab_overview,
                DesignR.string.repro_tab_matings,
                DesignR.string.repro_tab_gestation,
                DesignR.string.repro_tab_heats,
                DesignR.string.repro_tab_campaigns,
                R.string.repro_tab_rams,
            ).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        state.messageKey?.let { key ->
            reproMessageOrNull(key)?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        LaunchedEffect(state.messageKey) {
            if (state.messageKey != null) { delay(4000); viewModel.clearMessage() }
        }
        when (tab) {
            0 -> OverviewTab(state, pilot, viewModel, today) { picker = it }
            1 -> MatingsTab(state, viewModel) { picker = it }
            2 -> GestationsTab(state, pilot, viewModel) { picker = it }
            3 -> HeatsTab(state, pilot, viewModel) { picker = it }
            4 -> CampaignsTab(state, pilot, viewModel) { picker = it }
            else -> RamsTab(pilot, viewModel)
        }
    }

    when (picker) {
        ReproPicker.EWE -> SelectorDialog(
            stringResource(R.string.repro_filter_ewe), state.ewes, state.filter.eweId, true,
            viewModel::setEweFilter,
        ) { picker = null }
        ReproPicker.RAM -> SelectorDialog(
            stringResource(R.string.repro_filter_ram), state.rams, state.filter.ramId, true,
            viewModel::setRamFilter,
        ) { picker = null }
        ReproPicker.CAMPAIGN -> SelectorDialog(
            stringResource(R.string.repro_filter_campaign),
            state.campaigns.map { it.id to it.name }, state.filter.campaignId, true,
            viewModel::setCampaignFilter,
        ) { picker = null }
        null -> Unit
    }
}

// ==================== Synthèse ====================

@Composable
private fun OverviewTab(
    state: ReproductionUiState,
    pilot: ReproPilotUiState,
    viewModel: ReproductionViewModel,
    today: LocalDate,
    onPicker: (ReproPicker) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ReproFilterBar(state, viewModel, onPicker) }
        item {
            Text(
                stringResource(R.string.repro_scope_caption, state.trackedEweCount, state.eligibleEweCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.repro_scope_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { ReproKpiCard(state) }
        item {
            SectionTitle(stringResource(R.string.repro_status_title))
            ReproStatusChips(state.statuses)
        }
        item {
            SectionTitle(stringResource(R.string.repro_agenda_title))
            ReproAgendaCard(state.agenda, state.codes, today)
        }
        item { ReproCheckRemindersCard(state, pilot, viewModel) }
    }
}

// ==================== Saillies ====================

@Composable
private fun MatingsTab(
    state: ReproductionUiState,
    viewModel: ReproductionViewModel,
    onPicker: (ReproPicker) -> Unit,
) {
    var editing by remember { mutableStateOf<Mating?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Mating?>(null) }
    val locale = Locale.getDefault()
    val statusByEwe = state.statuses.associateBy { it.eweId }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ReproFilterBar(state, viewModel, onPicker)
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.mating_add))
            }
            Text(
                stringResource(R.string.repro_scope_caption, state.matings.size, state.totalMatings),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.matings.isEmpty()) item { EmptyText(stringResource(DesignR.string.mating_empty)) }
        items(state.matings, key = { it.id }) { mating ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(
                            "${state.codes[mating.eweId] ?: "—"} × ${state.codes[mating.ramId] ?: "—"}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        AssistChip(onClick = {}, label = { Text(stringResource(matingMethodLabel(mating.method))) })
                    }
                    InfoRow(stringResource(DesignR.string.label_date), Formatters.date(mating.matingDate, locale))
                    InfoRow(
                        stringResource(DesignR.string.mating_expected),
                        mating.expectedKindlingDate?.let { Formatters.date(it, locale) },
                    )
                    statusByEwe[mating.eweId]?.let { status ->
                        AssistChip(onClick = {}, label = { Text(phaseLabel(status.phase), color = phaseColor(status.phase)) })
                    }
                    mating.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = mating }) { Text(stringResource(DesignR.string.edit)) }
                        TextButton(onClick = { deleting = mating }) { Text(stringResource(DesignR.string.delete)) }
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        MatingDialog(state, editing, viewModel) { adding = false; editing = null }
    }
    deleting?.let { mating ->
        ConfirmDialog(
            stringResource(DesignR.string.mating_delete),
            stringResource(DesignR.string.mating_delete_message, state.codes[mating.eweId] ?: "—"),
            { viewModel.deleteMating(mating.id) },
            { deleting = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatingDialog(
    state: ReproductionUiState,
    existing: Mating?,
    viewModel: ReproductionViewModel,
    onDismiss: () -> Unit,
) {
    var eweId by remember { mutableStateOf(existing?.eweId) }
    var ramId by remember { mutableStateOf(existing?.ramId) }
    var campaignId by remember { mutableStateOf(existing?.campaignId) }
    var method by remember { mutableStateOf(existing?.method ?: MatingMethod.CONTROLLED) }
    var date by remember { mutableStateOf(existing?.matingDate ?: LocalDate.now()) }
    var expected by remember { mutableStateOf(existing?.expectedKindlingDate) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var picker by remember { mutableStateOf<String?>(null) }
    var warnings by remember { mutableStateOf<List<ReproductionAnalytics.MatingWarning>>(emptyList()) }
    var suggested by remember { mutableStateOf<LocalDate?>(null) }
    val locale = Locale.getDefault()

    LaunchedEffect(eweId, ramId, date, existing?.id) {
        warnings = viewModel.matingWarnings(eweId, ramId, date, existing?.id)
    }
    // LOT R4 — aperçu de la date que le repository calculera (gestation de la race).
    LaunchedEffect(eweId, date) {
        suggested = viewModel.suggestedExpectedKindlingDate(eweId, date)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) DesignR.string.mating_add else R.string.repro_mating_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { picker = "ewe" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.mating_ewe) + " : " + (state.codes[eweId] ?: stringResource(DesignR.string.none)))
                }
                OutlinedButton(onClick = { picker = "ram" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.mating_ram) + " : " + (state.codes[ramId] ?: stringResource(DesignR.string.none)))
                }
                OutlinedButton(onClick = { picker = "campaign" }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.mating_campaign) + " : " +
                            (state.campaigns.firstOrNull { it.id == campaignId }?.name ?: stringResource(DesignR.string.none)),
                    )
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MatingMethod.entries.forEach { m ->
                        FilterChip(method == m, { method = m }, { Text(stringResource(matingMethodLabel(m))) })
                    }
                }
                DatePickerField(stringResource(R.string.repro_mating_expected_override), expected, { expected = it })
                if (expected != null) {
                    TextButton(onClick = { expected = null }) { Text(stringResource(DesignR.string.choice_none)) }
                }
                if (expected == null) {
                    suggested?.let { auto ->
                        Text(
                            stringResource(R.string.repro_mating_expected_auto, Formatters.date(auto, locale)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text(stringResource(DesignR.string.label_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                MatingWarnings(warnings)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    eweId?.let {
                        viewModel.saveMatingEntry(
                            MatingEntry(
                                id = existing?.id, eweId = it, ramId = ramId, campaignId = campaignId,
                                method = method, matingDate = date,
                                expectedKindlingDate = expected, notes = notes,
                            ),
                        )
                    }
                    onDismiss()
                },
                enabled = eweId != null,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    when (picker) {
        "ewe" -> SelectorDialog(stringResource(DesignR.string.mating_ewe), state.ewes, eweId, true, { eweId = it }) { picker = null }
        "ram" -> SelectorDialog(stringResource(DesignR.string.mating_ram), state.rams, ramId, true, { ramId = it }) { picker = null }
        "campaign" -> SelectorDialog(
            stringResource(DesignR.string.mating_campaign), state.campaigns.map { it.id to it.name },
            campaignId, true, { campaignId = it },
        ) { picker = null }
    }
}

@Composable
private fun MatingWarnings(warnings: List<ReproductionAnalytics.MatingWarning>) {
    if (warnings.isEmpty()) return
    SectionTitle(stringResource(R.string.repro_warnings_title))
    warnings.forEach { warning ->
        val text = when (warning.kind) {
            ReproductionAnalytics.MatingWarningKind.EWE_ALREADY_PREGNANT -> stringResource(R.string.repro_warn_pregnant)
            ReproductionAnalytics.MatingWarningKind.MATING_BEFORE_BIRTH -> stringResource(R.string.repro_warn_before_birth)
            ReproductionAnalytics.MatingWarningKind.TOO_YOUNG -> stringResource(R.string.repro_warn_young)
            ReproductionAnalytics.MatingWarningKind.DUPLICATE_CYCLE -> stringResource(R.string.repro_warn_duplicate)
            ReproductionAnalytics.MatingWarningKind.INBREEDING_RISK -> stringResource(
                R.string.repro_warn_inbreeding,
                stringResource(
                    if (warning.detail == "HIGH") R.string.repro_risk_high else R.string.repro_risk_moderate,
                ),
            )
            ReproductionAnalytics.MatingWarningKind.UNKNOWN_PEDIGREE -> stringResource(R.string.repro_warn_unknown)
            ReproductionAnalytics.MatingWarningKind.POSTPARTUM_REST -> stringResource(R.string.repro_warn_postpartum)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
    }
}

// ==================== Gestations ====================

@Composable
private fun GestationsTab(
    state: ReproductionUiState,
    pilot: ReproPilotUiState,
    viewModel: ReproductionViewModel,
    onPicker: (ReproPicker) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var recheck by remember { mutableStateOf<PregnancyCheck?>(null) }
    var ewePicker by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ReproFilterBar(state, viewModel, onPicker)
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.check_add))
            }
            OutlinedButton(onClick = { ewePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.repro_check_ewe) + " : " +
                        (state.codes[state.selectedCheckEweId] ?: stringResource(DesignR.string.none)),
                )
            }
            SectionTitle(stringResource(R.string.repro_check_history))
        }
        if (state.selectedCheckEweId == null || state.checkHistory.isEmpty()) {
            item { EmptyText(stringResource(R.string.repro_check_history_empty)) }
        }
        items(state.checkHistory, key = { it.id }) { check ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(Formatters.date(check.checkDate, locale), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(pregnancyResultLabel(check.result))) })
                    }
                    InfoRow(
                        stringResource(DesignR.string.mating_expected),
                        check.expectedKindlingDate?.let { Formatters.date(it, locale) },
                    )
                    check.method?.let { InfoRow(stringResource(DesignR.string.check_method), it) }
                    check.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { recheck = check }) { Text(stringResource(R.string.repro_check_recheck)) }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.repro_forecast_title)) }
        if (state.forecasts.isEmpty()) item { EmptyText(stringResource(DesignR.string.upcoming_empty)) }
        items(state.forecasts, key = { "f-${it.eweId}" }) { forecast ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(state.codes[forecast.eweId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.date(forecast.date, locale), style = MaterialTheme.typography.bodyMedium)
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(stringResource(if (forecast.confirmed) R.string.repro_confirmed else R.string.repro_estimated))
                            },
                        )
                    }
                    ReproReminderButton(
                        active = reproReminderKey(
                            ReproductionViewModel.SOURCE_REPRO_KINDLING,
                            forecast.checkId ?: forecast.matingId ?: forecast.eweId,
                        ) in pilot.reminderKeys,
                        label = stringResource(R.string.repro_reminder_kindling),
                    ) { viewModel.createKindlingReminder(forecast) }
                }
            }
        }
    }
    if (adding || recheck != null) {
        CheckDialog(state, recheck, viewModel) { adding = false; recheck = null }
    }
    if (ewePicker) {
        SelectorDialog(
            stringResource(R.string.repro_check_ewe), state.ewes, state.selectedCheckEweId, true,
            viewModel::selectCheckEwe,
        ) { ewePicker = false }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckDialog(
    state: ReproductionUiState,
    prefill: PregnancyCheck?,
    viewModel: ReproductionViewModel,
    onDismiss: () -> Unit,
) {
    var animalId by remember { mutableStateOf(prefill?.animalId ?: state.selectedCheckEweId) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var result by remember { mutableStateOf(PregnancyResult.SINGLE) }
    var method by remember { mutableStateOf(prefill?.method.orEmpty()) }
    var expected by remember { mutableStateOf<LocalDate?>(null) }
    var notes by remember { mutableStateOf("") }
    var matingId by remember { mutableStateOf<String?>(null) }
    var touched by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<Mating>>(emptyList()) }
    var warnings by remember { mutableStateOf<List<ReproductionAnalytics.CheckWarningKind>>(emptyList()) }
    var picker by remember { mutableStateOf<String?>(null) }
    val locale = Locale.getDefault()

    LaunchedEffect(animalId, date) {
        val id = animalId
        if (id == null) {
            candidates = emptyList()
            matingId = null
        } else {
            candidates = viewModel.checkCandidates(id, date)
            if (!touched || candidates.none { it.id == matingId }) {
                matingId = viewModel.suggestCheckMating(id, date)
            }
        }
    }
    LaunchedEffect(animalId, date, matingId) {
        val id = animalId
        warnings = if (id == null) emptyList() else viewModel.checkWarnings(id, date, matingId)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (prefill == null) DesignR.string.check_add else R.string.repro_check_recheck)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { picker = "ewe" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(DesignR.string.none)))
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedButton(onClick = { picker = "mating" }, modifier = Modifier.fillMaxWidth()) {
                    val selected = candidates.firstOrNull { it.id == matingId }
                    Text(
                        stringResource(R.string.repro_check_mating) + " : " +
                            (selected?.let { Formatters.date(it.matingDate, locale) }
                                ?: stringResource(DesignR.string.none)),
                    )
                }
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(R.string.repro_check_no_candidates),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    method, { method = it },
                    label = { Text(stringResource(DesignR.string.check_method)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(DesignR.string.check_result), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PregnancyResult.entries.forEach { r ->
                        FilterChip(result == r, { result = r }, { Text(stringResource(pregnancyResultLabel(r))) })
                    }
                }
                DatePickerField(stringResource(R.string.repro_check_expected), expected, { expected = it })
                if (expected != null) {
                    TextButton(onClick = { expected = null }) { Text(stringResource(DesignR.string.choice_none)) }
                }
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text(stringResource(DesignR.string.label_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                warnings.forEach { warning ->
                    Text(
                        stringResource(
                            when (warning) {
                                ReproductionAnalytics.CheckWarningKind.BEFORE_MATING -> R.string.repro_check_warn_before
                                ReproductionAnalytics.CheckWarningKind.TOO_EARLY -> R.string.repro_check_warn_early
                                ReproductionAnalytics.CheckWarningKind.NO_MATING -> R.string.repro_check_warn_none
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    animalId?.let {
                        viewModel.selectCheckEwe(it)
                        viewModel.addCheckEntry(
                            CheckEntry(
                                animalId = it, checkDate = date, result = result, matingId = matingId,
                                method = method, expectedKindlingDate = expected, notes = notes,
                            ),
                        )
                    }
                    onDismiss()
                },
                enabled = animalId != null,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    when (picker) {
        "ewe" -> SelectorDialog(stringResource(DesignR.string.label_animal), state.ewes, animalId, true, { animalId = it }) { picker = null }
        "mating" -> SelectorDialog(
            stringResource(R.string.repro_check_mating),
            candidates.map { it.id to (Formatters.date(it.matingDate, locale) + " · " + (state.codes[it.ramId] ?: "—")) },
            matingId, true,
            { id -> matingId = id; touched = true },
        ) { picker = null }
    }
}

// ==================== Chaleurs ====================

@Composable
private fun HeatsTab(
    state: ReproductionUiState,
    pilot: ReproPilotUiState,
    viewModel: ReproductionViewModel,
    onPicker: (ReproPicker) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ReproFilterBar(state, viewModel, onPicker)
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.heat_add))
            }
            SectionTitle(stringResource(R.string.repro_heat_expected_title))
        }
        if (state.heatInsights.isEmpty()) item { EmptyText(stringResource(DesignR.string.heat_empty)) }
        items(state.heatInsights, key = { "i-${it.eweId}" }) { insight ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(state.codes[insight.eweId] ?: "—", style = MaterialTheme.typography.titleMedium)
                    InfoRow(stringResource(R.string.repro_heat_next), Formatters.date(insight.nextHeatDate, locale))
                    if (insight.daysUntilNextHeat < 0) {
                        Text(
                            stringResource(R.string.repro_heat_overdue),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (insight.returnSuspected) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(stringResource(R.string.repro_heat_return), color = MaterialTheme.colorScheme.error)
                            },
                        )
                        ReproReminderButton(
                            active = reproReminderKey(ReproductionViewModel.SOURCE_REPRO_RETURN, insight.eweId) in pilot.reminderKeys,
                            label = stringResource(R.string.repro_reminder_return),
                        ) { viewModel.createReturnReminder(insight) }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(DesignR.string.repro_tab_heats)) }
        items(state.heats, key = { it.id }) { heat ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(state.codes[heat.eweId] ?: "—", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.date(heat.observedDate, locale), style = MaterialTheme.typography.bodyMedium)
                    }
                    heat.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { viewModel.deleteHeat(heat.id) }) { Text(stringResource(DesignR.string.delete)) }
                }
            }
        }
    }
    if (adding) HeatDialog(state, viewModel::addHeat) { adding = false }
}

@Composable
private fun HeatDialog(
    state: ReproductionUiState,
    onSave: (String, LocalDate, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var eweId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var notes by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.heat_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DesignR.string.mating_ewe) + " : " + (state.codes[eweId] ?: stringResource(DesignR.string.none)))
                }
                DatePickerField(stringResource(DesignR.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(DesignR.string.label_notes)) })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { eweId?.let { onSave(it, date, notes) }; onDismiss() },
                enabled = eweId != null,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (picker) {
        SelectorDialog(stringResource(DesignR.string.mating_ewe), state.ewes, eweId, true, { eweId = it }) { picker = false }
    }
}

// ==================== Campagnes ====================

@Composable
private fun CampaignsTab(
    state: ReproductionUiState,
    pilot: ReproPilotUiState,
    viewModel: ReproductionViewModel,
    onPicker: (ReproPicker) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MatingCampaign?>(null) }
    val locale = Locale.getDefault()
    val progressByCampaign = state.campaignProgress.associateBy { it.campaignId }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ReproFilterBar(state, viewModel, onPicker)
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.campaign_add))
            }
        }
        if (state.campaigns.isEmpty()) item { EmptyText(stringResource(DesignR.string.campaign_empty)) }
        items(state.campaigns, key = { it.id }) { campaign ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(campaign.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(matingMethodLabel(campaign.method))) })
                    }
                    Text(
                        Formatters.date(campaign.startDate, locale) +
                            (campaign.endDate?.let { " → ${Formatters.date(it, locale)}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    progressByCampaign[campaign.id]?.let { progress ->
                        SectionTitle(stringResource(R.string.repro_campaign_progress))
                        ReproCampaignProgress(
                            progress,
                            state.lots.firstOrNull { it.id == campaign.lotId }?.name,
                        )
                    }
                    pilot.reports.firstOrNull { it.campaignId == campaign.id }?.let { report ->
                        ReproCampaignReportCard(report)
                    }
                    TextButton(onClick = { editing = campaign }) { Text(stringResource(DesignR.string.edit)) }
                }
            }
        }
    }
    if (creating || editing != null) {
        CampaignDialog(editing, state.lots, viewModel::saveCampaign) { creating = false; editing = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampaignDialog(
    campaign: MatingCampaign?,
    lots: List<Lot>,
    onSave: (String?, String, LocalDate, LocalDate?, MatingMethod, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(campaign?.name ?: "") }
    var start by remember { mutableStateOf(campaign?.startDate ?: LocalDate.now()) }
    var end by remember { mutableStateOf(campaign?.endDate) }
    var method by remember { mutableStateOf(campaign?.method ?: MatingMethod.FREE) }
    var lotId by remember { mutableStateOf(campaign?.lotId) }
    var lotPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (campaign == null) DesignR.string.campaign_add else DesignR.string.campaign_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(DesignR.string.campaign_name)) }, singleLine = true)
                DatePickerField(stringResource(DesignR.string.campaign_start), start, { start = it })
                DatePickerField(stringResource(DesignR.string.campaign_end), end, { end = it })
                if (end != null) {
                    TextButton(onClick = { end = null }) { Text(stringResource(DesignR.string.choice_none)) }
                }
                OutlinedButton(onClick = { lotPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(DesignR.string.campaign_lot) + " : " +
                            (lots.firstOrNull { it.id == lotId }?.name ?: stringResource(DesignR.string.none)),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MatingMethod.entries.forEach { m ->
                        FilterChip(method == m, { method = m }, { Text(stringResource(matingMethodLabel(m))) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(campaign?.id, name, start, end, method, lotId); onDismiss() },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
    if (lotPicker) {
        SelectorDialog(
            stringResource(DesignR.string.campaign_lot), lots.map { it.id to it.name }, lotId, true,
            { lotId = it },
        ) { lotPicker = false }
    }
}