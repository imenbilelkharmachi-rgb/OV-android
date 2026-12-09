package com.ovigest.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.lifeStatusLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.util.Locale

/**
 * LOT 3 — Centre de pilotage intelligent : l'onglet PILOT (état, alertes, agenda, prévisions)
 * s'ouvre par défaut ; les domaines des lots 1–2 restent accessibles par onglets.
 * Filtres cheptel + période partagés ; sections repliables ; 100 % réactif.
 *
 * CORRECTIFS :
 * 1. Import manquant `androidx.compose.animation.core.animateFloat` : c'est une extension
 *    top-level (pas un membre de InfiniteTransition) — sans import, HeaderCard ne compilait pas
 *    (« Unresolved reference: animateFloat »), bloquant tout le module.
 * 2. `collapsed` : SnapshotStateList n'est pas sérialisable dans un Bundle ;
 *    rememberSaveable { mutableStateListOf() } crashait à la sauvegarde d'état
 *    (rotation / changement de langue / mort du process). Saver explicite vers
 *    ArrayList<String> : état restauré à l'identique, aucune régression.
 *
 * LOT INTEROP — carte « Actions rapides » + recherche express sous l'en-tête :
 * accès direct aux gestes quotidiens de l'éleveur, sans quitter le centre de pilotage.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    onAddAnimal: () -> Unit,
    onOpenFlock: () -> Unit,
    onOpenAnimal: (String) -> Unit,
    onOpenDomain: (DashboardDomain) -> Unit,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onSearchFlock: (String) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val structure = state.structure
    if (state.loading || structure == null || state.period == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val locale = Locale.getDefault()
    // CORRECTIF CRASH — Saver explicite : SnapshotStateList ⇄ ArrayList<String>.
    // Le saver par défaut (autoSaver) ne peut pas placer SnapshotStateList dans un Bundle :
    // IllegalArgumentException à chaque sauvegarde d'état. ArrayList<String> est un type
    // accepté par le SaveableStateRegistry Android ; la restauration reconstruit la
    // SnapshotStateList à l'identique (mêmes clés de sections repliées).
    val collapsed = rememberSaveable(
        saver = Saver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, ArrayList<String>>(
            save = { ArrayList(it) },
            restore = { restored -> mutableStateListOf<String>().apply { addAll(restored) } },
        ),
    ) { mutableStateListOf<String>() }
    var domainIndex by rememberSaveable { mutableIntStateOf(0) }
    val domain = DashboardDomain.entries[domainIndex.coerceIn(0, DashboardDomain.entries.lastIndex)]
    var picker by remember { mutableStateOf<Picker?>(null) }
    var periodDialog by remember { mutableStateOf(false) }

    fun toggleSection(key: String) {
        if (key in collapsed) collapsed.remove(key) else collapsed.add(key)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "header") { HeaderCard(state, locale, Modifier.animateItem()) }
            item(key = "quick") {
                QuickActionsCard(onAddAnimal, onQuickAction, onSearchFlock, Modifier.animateItem())
            }
            item(key = "filters") {
                FilterBar(state, onOpenPicker = { picker = it }, onClear = viewModel::clearFilters, Modifier.animateItem())
            }
            item(key = "period") {
                PeriodBar(state, viewModel, locale, onCustom = { periodDialog = true }, Modifier.animateItem())
            }
            item(key = "tabs") {
                ScrollableTabRow(selectedTabIndex = domainIndex, edgePadding = 0.dp, modifier = Modifier.animateItem()) {
                    DashboardDomain.entries.forEachIndexed { index, d ->
                        Tab(
                            selected = domainIndex == index,
                            onClick = { domainIndex = index },
                            text = { Text(stringResource(domainLabel(d)), maxLines = 1) },
                        )
                    }
                }
            }
            if (state.filter.isActive) {
                item(key = "banner") {
                    Surface(Modifier.animateItem().fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.dashboard_selected_banner, structure.total, state.totalRegistered),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            TextButton(onClick = viewModel::clearFilters) { Text(stringResource(DesignR.string.clear_filters)) }
                        }
                    }
                }
            }

            when (domain) {
                DashboardDomain.PILOT -> pilotItems(state, collapsed, ::toggleSection, locale, onOpenAnimal, onOpenDomain)
                DashboardDomain.FLOCK -> {
                    item(key = "flock-note") {
                        Text(
                            stringResource(R.string.dashboard_flock_snapshot),
                            Modifier.animateItem(), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.totalRegistered == 0) {
                        item(key = "empty") { EmptyFarmCard(onAddAnimal, onOpenFlock, Modifier.animateItem()) }
                    } else {
                        item(key = "kpis") {
                            Column(Modifier.animateItem()) {
                                Text(stringResource(R.string.dashboard_section_overview), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                                FlockKpiGrid(state, viewModel, locale)
                            }
                        }
                        if (structure.total == 0) {
                            item(key = "emptyFilter") {
                                ElevatedCard(Modifier.animateItem().fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        EmptyText(stringResource(R.string.dashboard_empty_filtered))
                                        TextButton(onClick = viewModel::clearFilters) { Text(stringResource(DesignR.string.clear_filters)) }
                                    }
                                }
                            }
                        } else {
                            item(key = "sex") {
                                SectionCard(stringResource(R.string.dashboard_section_sex), "sex" in collapsed, { toggleSection("sex") }, Modifier.animateItem(), stringResource(R.string.dashboard_hint_tap)) { SexSection(state, viewModel) }
                            }
                            item(key = "categories") {
                                SectionCard(stringResource(R.string.dashboard_section_categories), "categories" in collapsed, { toggleSection("categories") }, Modifier.animateItem()) { CategorySection(state, viewModel, locale) }
                            }
                            item(key = "ages") {
                                SectionCard(stringResource(R.string.dashboard_section_ages), "ages" in collapsed, { toggleSection("ages") }, Modifier.animateItem()) { AgeSection(state, viewModel) }
                            }
                            item(key = "status") {
                                SectionCard(stringResource(R.string.dashboard_section_status), "status" in collapsed, { toggleSection("status") }, Modifier.animateItem()) { StatusSection(state, viewModel, locale) }
                            }
                            item(key = "breeds") {
                                SectionCard(stringResource(R.string.dashboard_section_breeds), "breeds" in collapsed, { toggleSection("breeds") }, Modifier.animateItem()) { BreedTable(state, viewModel, locale) }
                            }
                        }
                    }
                }
                else -> dashboardDomainItems(domain, state, collapsed, ::toggleSection, locale)
            }

            item(key = "footer") {
                Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenFlock, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.dashboard_open_flock)) }
                    Text(stringResource(R.string.dashboard_source_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        when (picker) {
            Picker.Breed -> SelectorDialog(stringResource(DesignR.string.breed), state.breeds.map { it.id to it.name }, state.filter.breedId, onSelect = viewModel::setBreed, onDismiss = { picker = null })
            Picker.Lot -> SelectorDialog(stringResource(DesignR.string.lot), state.lots.map { it.id to it.name }, state.filter.lotId, onSelect = viewModel::setLot, onDismiss = { picker = null })
            Picker.Sex -> SelectorDialog(stringResource(DesignR.string.sex), Sex.entries.map { it.name to stringResource(sexLabel(it)) }, state.filter.sex?.name, onSelect = { n -> viewModel.setSex(n?.let(Sex::valueOf)) }, onDismiss = { picker = null })
            Picker.Category -> SelectorDialog(stringResource(DesignR.string.category), AnimalCategory.entries.map { it.name to stringResource(categoryLabel(it)) }, state.filter.category?.name, onSelect = { n -> viewModel.setCategory(n?.let(AnimalCategory::valueOf)) }, onDismiss = { picker = null })
            Picker.Status -> SelectorDialog(stringResource(DesignR.string.life_status), LifeStatus.entries.map { it.name to stringResource(lifeStatusLabel(it)) }, state.filter.lifeStatus?.name, onSelect = { n -> viewModel.setStatus(n?.let(LifeStatus::valueOf)) }, onDismiss = { picker = null })
            Picker.Age -> SelectorDialog(stringResource(R.string.dashboard_filter_age), AgeClass.entries.map { it.name to stringResource(ageClassLabel(it)) }, state.filter.ageClass?.name, onSelect = { n -> viewModel.setAgeClass(n?.let(AgeClass::valueOf)) }, onDismiss = { picker = null })
            null -> Unit
        }

        if (periodDialog) {
            PeriodDialog(state.period!!, onConfirm = { from, to -> viewModel.setCustomPeriod(from, to); periodDialog = false }, onDismiss = { periodDialog = false })
        }
    }
}

internal fun domainLabel(domain: DashboardDomain): Int = when (domain) {
    DashboardDomain.PILOT -> R.string.dashboard_tab_pilot
    DashboardDomain.FLOCK -> DesignR.string.module_flock
    DashboardDomain.REPRODUCTION -> DesignR.string.module_reproduction
    DashboardDomain.HEALTH -> DesignR.string.module_health
    DashboardDomain.GROWTH -> DesignR.string.module_growth
    DashboardDomain.NUTRITION -> DesignR.string.module_nutrition
    DashboardDomain.ECONOMICS -> DesignR.string.module_economics
}

private sealed interface Picker {
    data object Breed : Picker
    data object Sex : Picker
    data object Category : Picker
    data object Status : Picker
    data object Lot : Picker
    data object Age : Picker
}

// ==================== LOT INTEROP : actions rapides & recherche express ====================

/**
 * Centre de pilotage : accès direct aux gestes les plus fréquents de l'éleveur
 * (saisie d'animal, tâches du jour, rapports, partage, sauvegarde, synchronisation)
 * et recherche express d'un animal (code, boucle, RFID, nom) sans quitter le contexte.
 * Les callbacks sont découplés : l'app mappe vers les routes des modules.
 */
@Composable
private fun QuickActionsCard(
    onAddAnimal: () -> Unit,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onSearchFlock: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(DesignR.string.search_animal)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (query.isNotBlank()) onSearchFlock(query.trim())
                }),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.dashboard_quick_actions),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = onAddAnimal, label = { Text(stringResource(DesignR.string.add_animal)) }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)) })
                AssistChip(onClick = { onQuickAction(DashboardQuickAction.TASKS) }, label = { Text(stringResource(R.string.dashboard_quick_tasks)) })
                AssistChip(onClick = { onQuickAction(DashboardQuickAction.REPORTS) }, label = { Text(stringResource(R.string.dashboard_quick_reports)) })
                AssistChip(onClick = { onQuickAction(DashboardQuickAction.COMMUNICATION) }, label = { Text(stringResource(R.string.dashboard_quick_share)) })
                AssistChip(onClick = { onQuickAction(DashboardQuickAction.BACKUP) }, label = { Text(stringResource(R.string.dashboard_quick_backup)) })
                AssistChip(onClick = { onQuickAction(DashboardQuickAction.SYNC) }, label = { Text(stringResource(R.string.dashboard_quick_sync)) })
            }
        }
    }
}

// ==================== Période ====================

@Composable
private fun PeriodBar(
    state: DashboardUiState, viewModel: DashboardViewModel, locale: Locale,
    onCustom: () -> Unit, modifier: Modifier = Modifier,
) {
    val period = state.period ?: return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(period.preset == DashboardPeriod.Preset.MONTH, { viewModel.setPreset(DashboardPeriod.Preset.MONTH) }, { Text(stringResource(DesignR.string.period_month)) })
            FilterChip(period.preset == DashboardPeriod.Preset.DAYS30, { viewModel.setPreset(DashboardPeriod.Preset.DAYS30) }, { Text(stringResource(DesignR.string.period_30d)) })
            FilterChip(period.preset == DashboardPeriod.Preset.YEAR, { viewModel.setPreset(DashboardPeriod.Preset.YEAR) }, { Text(stringResource(DesignR.string.period_year)) })
            AssistChip(onClick = onCustom, label = { Text(stringResource(R.string.dashboard_custom_period)) }, leadingIcon = { Icon(Icons.Filled.DateRange, null, Modifier.size(16.dp)) })
        }
        Text(
            stringResource(R.string.dashboard_period_caption, Formatters.date(period.from, locale), Formatters.date(period.to, locale)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PeriodDialog(current: DashboardPeriod, onConfirm: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    var from by remember { mutableStateOf(current.from) }
    var to by remember { mutableStateOf(current.to) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dashboard_custom_period)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(DesignR.string.label_from), from, { from = it }, allowFutureDates = false)
                DatePickerField(stringResource(DesignR.string.label_to), to, { to = it }, allowFutureDates = false)
                if (to.isBefore(from)) {
                    Text(stringResource(DesignR.string.error_date_range), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(from, to) }, enabled = !to.isBefore(from)) { Text(stringResource(DesignR.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

// ==================== En-tête & filtres ====================

@Composable
private fun HeaderCard(state: DashboardUiState, locale: Locale, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "live")
    // animateFloat est une EXTENSION de InfiniteTransition : l'import
    // androidx.compose.animation.core.animateFloat est obligatoire (correctif compilation).
    val pulse by infinite.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "live-alpha")
    Box(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.secondaryContainer)))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.farmName ?: stringResource(DesignR.string.app_name), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.today?.let { Text(Formatters.date(it, locale), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = pulse)))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.dashboard_live), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(4.dp))
                    Text(Formatters.number(state.lotCount.toDouble(), locale, 0), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                }
                Text(stringResource(R.string.dashboard_kpi_lots), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                val alertTint = if (state.alertCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = alertTint)
                    Spacer(Modifier.width(4.dp))
                    Text(Formatters.number(state.alertCount.toDouble(), locale, 0), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = alertTint)
                }
                Text(stringResource(R.string.dashboard_kpi_alerts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FilterBar(state: DashboardUiState, onOpenPicker: (Picker) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val f = state.filter
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(f.breedId != null, { onOpenPicker(Picker.Breed) }, { Text(state.breeds.firstOrNull { it.id == f.breedId }?.name ?: stringResource(DesignR.string.breed), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) })
        FilterChip(f.sex != null, { onOpenPicker(Picker.Sex) }, { Text(f.sex?.let { stringResource(sexLabel(it)) } ?: stringResource(DesignR.string.sex), maxLines = 1) })
        FilterChip(f.category != null, { onOpenPicker(Picker.Category) }, { Text(f.category?.let { stringResource(categoryLabel(it)) } ?: stringResource(DesignR.string.category), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) })
        FilterChip(f.lifeStatus != null, { onOpenPicker(Picker.Status) }, { Text(f.lifeStatus?.let { stringResource(lifeStatusLabel(it)) } ?: stringResource(DesignR.string.life_status), maxLines = 1) })
        FilterChip(f.lotId != null, { onOpenPicker(Picker.Lot) }, { Text(state.lots.firstOrNull { it.id == f.lotId }?.name ?: stringResource(DesignR.string.lot), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) })
        FilterChip(f.ageClass != null, { onOpenPicker(Picker.Age) }, { Text(f.ageClass?.let { stringResource(ageClassShortLabel(it)) } ?: stringResource(R.string.dashboard_filter_age), maxLines = 1) })
        if (f.isActive) {
            AssistChip(onClick = onClear, label = { Text(stringResource(DesignR.string.clear_filters)) }, leadingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(16.dp)) })
        }
    }
}

// ==================== KPI partagés ====================

internal data class DeltaSpec(val current: Double, val previous: Double, val higherIsBetter: Boolean)

internal data class KpiSpec(
    val key: String, val label: String, val value: String, val sub: String, val accent: Color,
    val icon: ImageVector? = null, val selected: Boolean = false,
    val onClick: (() -> Unit)? = null, val delta: DeltaSpec? = null,
)

@Composable
internal fun KpiGridOf(kpis: List<KpiSpec>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 600.dp) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            kpis.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { spec -> KpiCard(spec, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(spec: KpiSpec, modifier: Modifier = Modifier) {
    Surface(
        onClick = { spec.onClick?.invoke() }, enabled = spec.onClick != null, modifier = modifier,
        shape = MaterialTheme.shapes.large, tonalElevation = 1.dp, shadowElevation = 1.dp,
        border = if (spec.selected) BorderStroke(2.dp, spec.accent) else null,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(14.dp).clip(CircleShape).background(spec.accent))
                Spacer(Modifier.width(6.dp))
                Text(spec.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                spec.icon?.let { Icon(it, null, Modifier.size(16.dp), tint = spec.accent) }
            }
            Spacer(Modifier.height(8.dp))
            Text(spec.value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(spec.sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            spec.delta?.let { DeltaBadge(it) }
        }
    }
}

@Composable
internal fun SectionCard(
    title: String, collapsed: Boolean, onToggle: () -> Unit,
    modifier: Modifier = Modifier, hint: String? = null, content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Surface(onClick = onToggle, shape = MaterialTheme.shapes.small, color = Color.Transparent) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp, title, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AnimatedVisibility(visible = !collapsed) {
                Column {
                    hint?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp)) }
                    content()
                }
            }
        }
    }
}

// ==================== Domaine Cheptel (Lot 1, inchangé) ====================

@Composable
private fun FlockKpiGrid(state: DashboardUiState, viewModel: DashboardViewModel, locale: Locale) {
    val s = state.structure ?: return
    val aliveAnim by animateIntAsState(s.alive, tween(600), label = "kpi-alive")
    val totalAnim by animateIntAsState(s.total, tween(600), label = "kpi-total")
    val ewesAnim by animateIntAsState(s.breedingEwes, tween(600), label = "kpi-ewes")
    val ramsAnim by animateIntAsState(s.rams, tween(600), label = "kpi-rams")
    val alertsAnim by animateIntAsState(state.alertCount, tween(600), label = "kpi-alerts")
    val yearsTarget = s.meanAgeDays?.let { FlockMetrics.daysToYears(it) }?.toFloat() ?: 0f
    val yearsAnim by animateFloatAsState(yearsTarget, tween(600), label = "kpi-age")
    fun share(part: Int, total: Int): String =
        FlockMetrics.sharePercent(part, total).valueOrNull()?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"
    KpiGridOf(
        listOf(
            KpiSpec("alive", stringResource(R.string.dashboard_kpi_alive), Formatters.number(aliveAnim.toDouble(), locale, 0), share(s.alive, s.total) + " " + stringResource(R.string.dashboard_of_selection), statusColor(LifeStatus.ALIVE), selected = state.filter.lifeStatus == LifeStatus.ALIVE, onClick = { viewModel.toggleStatus(LifeStatus.ALIVE) }),
            KpiSpec("selected", stringResource(R.string.dashboard_kpi_selected), Formatters.number(totalAnim.toDouble(), locale, 0), stringResource(R.string.dashboard_kpi_registered, state.totalRegistered), MaterialTheme.colorScheme.secondary, onClick = if (state.filter.isActive) viewModel::clearFilters else null),
            KpiSpec("ewes", stringResource(R.string.dashboard_kpi_ewes), Formatters.number(ewesAnim.toDouble(), locale, 0), share(s.breedingEwes, s.alive) + " " + stringResource(R.string.dashboard_of_alive), categoryChartColor(AnimalCategory.BREEDING_EWE), selected = state.filter.category == AnimalCategory.BREEDING_EWE, onClick = { viewModel.toggleCategory(AnimalCategory.BREEDING_EWE) }),
            KpiSpec("rams", stringResource(R.string.dashboard_kpi_rams), Formatters.number(ramsAnim.toDouble(), locale, 0), share(s.rams, s.alive) + " " + stringResource(R.string.dashboard_of_alive), categoryChartColor(AnimalCategory.RAM), selected = state.filter.category == AnimalCategory.RAM, onClick = { viewModel.toggleCategory(AnimalCategory.RAM) }),
            KpiSpec("age", stringResource(R.string.dashboard_kpi_mean_age), s.meanAgeDays?.let { Formatters.number(yearsAnim.toDouble(), locale, 1) + " " + stringResource(R.string.dashboard_years) } ?: "—", stringResource(R.string.dashboard_age_coverage, s.ageSampleSize, s.total), ageChartColor(AgeClass.ADULT)),
            KpiSpec("alerts", stringResource(R.string.dashboard_kpi_alerts), Formatters.number(alertsAnim.toDouble(), locale, 0), stringResource(R.string.dashboard_farm_level), if (state.alertCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, icon = Icons.Filled.Warning),
        ),
    )
}

@Composable
private fun SexSection(state: DashboardUiState, viewModel: DashboardViewModel) {
    val locale = Locale.getDefault()
    val segments = Sex.entries.map { sex ->
        DonutSegment(sex.name, stringResource(sexLabel(sex)), state.sexCounts[sex] ?: 0, sexColor(sex), state.filter.sex == sex)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        DonutChart(segments, state.sexScopeTotal, stringResource(R.string.dashboard_animals_unit), { viewModel.toggleSex(Sex.valueOf(it)) }, Modifier.size(150.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEach { seg ->
                val sex = Sex.valueOf(seg.key)
                val share = FlockMetrics.sharePercent(seg.value, state.sexScopeTotal).valueOrNull()
                Surface(onClick = { viewModel.toggleSex(sex) }, shape = MaterialTheme.shapes.small, color = if (seg.selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(seg.color))
                        Spacer(Modifier.width(8.dp))
                        Text(seg.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Formatters.number(seg.value.toDouble(), locale, 0), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                        Text(share?.let { Formatters.number(it, locale, 1) + " %" } ?: "—", Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySection(state: DashboardUiState, viewModel: DashboardViewModel, locale: Locale) {
    val rows = AnimalCategory.entries.mapNotNull { category ->
        val count = state.categoryCounts[category] ?: 0
        if (count == 0) null else BarRow(category.name, stringResource(categoryLabel(category)), count, FlockMetrics.sharePercent(count, state.categoryScopeTotal).valueOrNull(), categoryChartColor(category), state.filter.category == category)
    }
    AnimatedBarRows(rows, state.categoryScopeTotal, { viewModel.toggleCategory(AnimalCategory.valueOf(it)) })
}

@Composable
private fun AgeSection(state: DashboardUiState, viewModel: DashboardViewModel) {
    val columns = AgeClass.entries.map { ageClass ->
        AgeColumn(ageClass, stringResource(ageClassShortLabel(ageClass)), stringResource(ageClassLabel(ageClass)), state.ageCounts[ageClass] ?: 0, ageChartColor(ageClass), state.filter.ageClass == ageClass)
    } + AgeColumn(null, stringResource(R.string.dashboard_age_unknown_short), stringResource(R.string.dashboard_age_unknown), state.ageUnknownCount, ageChartColor(null), false)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AgeColumnChart(columns, viewModel::toggleAgeClass)
        Text(stringResource(R.string.dashboard_age_hint, state.ageUnknownCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusSection(state: DashboardUiState, viewModel: DashboardViewModel, locale: Locale) {
    val segments = LifeStatus.entries.map { status ->
        StackSegment(status.name, stringResource(lifeStatusLabel(status)), state.statusCounts[status] ?: 0, statusColor(status), state.filter.lifeStatus == status)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StackedStatusBar(segments, { viewModel.toggleStatus(LifeStatus.valueOf(it)) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEach { seg ->
                val status = LifeStatus.valueOf(seg.key)
                Surface(onClick = { viewModel.toggleStatus(status) }, shape = CircleShape, color = if (seg.selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(seg.color))
                        Spacer(Modifier.width(6.dp))
                        Text(seg.label, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(6.dp))
                        Text(Formatters.number(seg.value.toDouble(), locale, 0), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        }
    }
}

@Composable
private fun BreedTable(state: DashboardUiState, viewModel: DashboardViewModel, locale: Locale) {
    val s = state.structure ?: return
    DashboardTable(
        headers = listOf(
            stringResource(DesignR.string.breed) to 180.dp,
            stringResource(DesignR.string.col_count) to 64.dp,
            "♀" to 48.dp, "♂" to 48.dp,
            stringResource(R.string.dashboard_table_mean_age) to 96.dp,
            stringResource(R.string.dashboard_table_share) to 72.dp,
        ),
        rows = s.byBreed.map { group ->
            val breedId = group.breedId
            val name = breedId?.let { id -> state.breeds.firstOrNull { it.id == id }?.name } ?: stringResource(R.string.dashboard_breed_unknown)
            TableBodyRow(
                cells = listOf(
                    name,
                    Formatters.number(group.total.toDouble(), locale, 0),
                    Formatters.number(group.females.toDouble(), locale, 0),
                    Formatters.number(group.males.toDouble(), locale, 0),
                    group.meanAgeDays?.let { Formatters.number(FlockMetrics.daysToYears(it), locale, 1) } ?: "—",
                    group.sharePercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
                ),
                tint = if (breedId != null && state.filter.breedId == breedId) MaterialTheme.colorScheme.secondaryContainer else null,
                onClick = breedId?.let { { viewModel.toggleBreed(it) } },
            )
        },
    )
}

@Composable
private fun EmptyFarmCard(onAddAnimal: () -> Unit, onOpenFlock: () -> Unit, modifier: Modifier = Modifier) {
    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.dashboard_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(stringResource(R.string.dashboard_empty_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(onClick = onAddAnimal, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(DesignR.string.add_animal)) }
            TextButton(onClick = onOpenFlock) { Text(stringResource(R.string.dashboard_open_flock)) }
        }
    }
}