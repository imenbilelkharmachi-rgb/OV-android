package com.ovigest.feature.lambing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.kindlingEaseLabel
import com.ovigest.feature.lambing.R as LambingR
import java.util.Locale

/**
 * Écran du module Agnelages.
 * LOT 3 (conservé À L'IDENTIQUE dans l'onglet « Agnelages ») : filtres, indicateurs de la
 * sélection, performance par bélier, cartes cliquables, FAB de saisie.
 * LOT L5 (additif) : trois onglets de pilotage — Brebis (performance maternelle + fiche
 * animal), Sevrage (échéancier + sevrage groupé multi-portées), Pertes (causes + difficulté).
 * L'onglet survit à la rotation / au changement de langue (pattern EconomicsScreen).
 */
@Composable
fun LambingListScreen(
    onKindlingClick: (String) -> Unit,
    onRecord: () -> Unit,
    onOpenAnimal: (String) -> Unit,
    viewModel: LambingListViewModel = hiltViewModel(),
    pilotViewModel: LambingPilotViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(
        R.string.kindlings,
        LambingR.string.lambing_tab_ewes,
        LambingR.string.lambing_tab_weaning,
        LambingR.string.lambing_tab_losses,
    )
    val effectiveTab = tab.coerceIn(0, titles.lastIndex)
    val pilotState by pilotViewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = effectiveTab) {
            titles.forEachIndexed { index, title ->
                Tab(
                    selected = effectiveTab == index,
                    onClick = { tab = index },
                    text = { Text(stringResource(title), maxLines = 1) },
                )
            }
        }
        when (effectiveTab) {
            0 -> KindlingsTab(onKindlingClick, onRecord, viewModel)
            1 -> LambingMothersTab(pilotState, pilotViewModel, onOpenAnimal)
            2 -> LambingWeaningTab(pilotState, pilotViewModel, onKindlingClick)
            else -> LambingLossesTab(pilotState, pilotViewModel)
        }
    }
}

/**
 * Onglet historique — LOT 3 STRICTEMENT inchangé : filtres, indicateurs de la sélection,
 * performance par bélier. Les cartes restent cliquables (détail) et le FAB de saisie est
 * conservé à l'identique.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindlingsTab(
    onKindlingClick: (String) -> Unit,
    onRecord: () -> Unit,
    viewModel: LambingListViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val locale = Locale.getDefault()
    var motherPicker by remember { mutableStateOf(false) }
    var fatherPicker by remember { mutableStateOf(false) }

    fun num(value: Int): String = Formatters.number(value.toDouble(), locale, 0)
    fun pct(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onRecord,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(stringResource(R.string.lambing_add)) },
            )
        },
    ) { padding ->
        if (state.totalKindlings == 0) {
            Box(Modifier.padding(padding).fillMaxSize(), Alignment.Center) {
                EmptyText(stringResource(R.string.lambing_empty))
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            state.filter.period == LambingPeriod.ALL,
                            { viewModel.setPeriod(LambingPeriod.ALL) },
                            { Text(stringResource(LambingR.string.lambing_period_all)) },
                        )
                        FilterChip(
                            state.filter.period == LambingPeriod.MONTH,
                            { viewModel.setPeriod(LambingPeriod.MONTH) },
                            { Text(stringResource(R.string.period_month)) },
                        )
                        FilterChip(
                            state.filter.period == LambingPeriod.DAYS30,
                            { viewModel.setPeriod(LambingPeriod.DAYS30) },
                            { Text(stringResource(R.string.period_30d)) },
                        )
                        FilterChip(
                            state.filter.period == LambingPeriod.YEAR,
                            { viewModel.setPeriod(LambingPeriod.YEAR) },
                            { Text(stringResource(R.string.period_year)) },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistChip(
                            onClick = { motherPicker = true },
                            label = {
                                Text(
                                    stringResource(R.string.kindling_mother) + " : " +
                                        (state.codes[state.filter.motherId] ?: stringResource(R.string.all)),
                                )
                            },
                        )
                        AssistChip(
                            onClick = { fatherPicker = true },
                            label = {
                                Text(
                                    stringResource(R.string.father) + " : " +
                                        (state.codes[state.filter.fatherId] ?: stringResource(R.string.all)),
                                )
                            },
                        )
                        if (state.filter.isActive) {
                            TextButton(onClick = viewModel::clearFilters) {
                                Text(stringResource(R.string.clear_filters))
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LambingIssueFilter.entries.forEach { issue ->
                            FilterChip(
                                state.filter.issue == issue,
                                { viewModel.setIssue(issue) },
                                { Text(stringResource(issueLabel(issue))) },
                            )
                        }
                    }
                }
            }
            item(key = "kpis") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(LambingR.string.lambing_kpi_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        InfoRow(stringResource(LambingR.string.lambing_kpi_kindlings), num(state.kpis.kindlingCount))
                        InfoRow(stringResource(R.string.kindling_born_alive), num(state.kpis.bornAlive))
                        InfoRow(stringResource(R.string.kindling_stillborn), num(state.kpis.stillborn))
                        InfoRow(
                            stringResource(R.string.report_prolificacy),
                            state.kpis.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
                        )
                        InfoRow(stringResource(LambingR.string.lambing_kpi_neonatal), pct(state.kpis.neonatalMortalityPercent))
                        InfoRow(stringResource(LambingR.string.lambing_kpi_weaned), num(state.kpis.weanedCount))
                        InfoRow(
                            stringResource(LambingR.string.lambing_kpi_weaning_age),
                            state.kpis.meanWeaningAgeDays?.let {
                                stringResource(LambingR.string.lambing_days_short, it.toInt())
                            } ?: "—",
                        )
                    }
                }
            }
            if (state.sires.isNotEmpty()) {
                item(key = "sires-title") {
                    SectionTitle(stringResource(LambingR.string.lambing_sire_title))
                    Text(
                        stringResource(LambingR.string.lambing_sire_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(state.sires, key = { "sire-${it.sireId}" }) { sire ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                state.codes[sire.sireId] ?: sire.sireId,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            InfoRow(stringResource(LambingR.string.lambing_kpi_kindlings), num(sire.kindlingCount))
                            InfoRow(stringResource(R.string.kindling_born_alive), num(sire.bornAlive))
                            InfoRow(
                                stringResource(R.string.report_prolificacy),
                                sire.prolificacy?.let { Formatters.number(it, locale, 2) } ?: "—",
                            )
                            InfoRow(
                                stringResource(LambingR.string.lambing_kpi_neonatal),
                                pct(sire.neonatalMortalityPercent),
                            )
                        }
                    }
                }
            }
            item(key = "list-title") { SectionTitle(stringResource(R.string.kindlings)) }
            if (state.kindlings.isEmpty()) {
                item(key = "filtered-empty") {
                    Column {
                        EmptyText(stringResource(LambingR.string.lambing_filtered_empty))
                        TextButton(onClick = viewModel::clearFilters) {
                            Text(stringResource(R.string.clear_filters))
                        }
                    }
                }
            }
            items(state.kindlings, key = { it.id }) { kindling ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { onKindlingClick(kindling.id) }) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Text(
                                state.codes[kindling.motherId] ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            AssistChip(onClick = {}, label = { Text(stringResource(kindlingEaseLabel(kindling.ease))) })
                        }
                        Text(
                            Formatters.date(kindling.kindlingDate, locale),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${stringResource(R.string.father)} : " + (state.codes[kindling.fatherId] ?: "—"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${stringResource(R.string.kindling_born_alive)} : ${kindling.bornAliveCount} · " +
                                "${stringResource(R.string.kindling_stillborn)} : ${kindling.stillbornCount}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (motherPicker) {
        SelectorDialog(
            title = stringResource(R.string.kindling_mother),
            options = state.mothers,
            selectedId = state.filter.motherId,
            allowNone = true,
            onSelect = viewModel::setMother,
            onDismiss = { motherPicker = false },
        )
    }
    if (fatherPicker) {
        SelectorDialog(
            title = stringResource(R.string.father),
            options = state.fathers,
            selectedId = state.filter.fatherId,
            allowNone = true,
            onSelect = viewModel::setFather,
            onDismiss = { fatherPicker = false },
        )
    }
}

private fun issueLabel(issue: LambingIssueFilter): Int = when (issue) {
    LambingIssueFilter.ANY -> LambingR.string.lambing_issue_any
    LambingIssueFilter.ALL_LIVE -> LambingR.string.lambing_issue_all_live
    LambingIssueFilter.HAS_STILLBORN -> LambingR.string.lambing_issue_stillborn
    LambingIssueFilter.HAS_NEONATAL_DEATH -> LambingR.string.lambing_issue_neonatal_death
}