@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/** Module Nutrition : aliments, stocks + mouvements, rations évaluées, besoins, distributions. */
@Composable
fun NutritionScreen(viewModel: NutritionViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(
                R.string.nutrition_tab_feeds, R.string.nutrition_tab_stocks, R.string.nutrition_tab_rations,
                R.string.nutrition_tab_needs, R.string.nutrition_tab_distributions,
            ).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(state.errorKey)
        LaunchedEffect(state.errorKey) {
            if (state.errorKey != null) { delay(4000); viewModel.clearError() }
        }
        when (tab) {
            0 -> FeedstuffsTab(state, viewModel)
            1 -> StocksTab(state, viewModel)
            2 -> RationsTab(state, viewModel)
            3 -> RequirementsTab(viewModel)
            4 -> DistributionsTab(state, viewModel)
        }
    }
}

// ==================== Aliments ====================

@Composable
internal fun FeedstuffsTab(state: NutritionUiState, viewModel: NutritionViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Feedstuff?>(null) }
    var deleting by remember { mutableStateOf<Feedstuff?>(null) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.feed_add)) } }
        if (state.feedstuffs.isEmpty()) item { EmptyText(stringResource(R.string.feed_empty)) }
        items(state.feedstuffs, key = { it.id }) { feed ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(feed.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(stringResource(feedCategoryLabel(feed.category))) })
                    }
                    if (feed.isPreloaded) {
                        Text(stringResource(R.string.feed_preloaded), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    InfoRow(stringResource(R.string.feed_dm), Formatters.number(feed.dryMatterPct, locale, 1))
                    InfoRow(stringResource(R.string.feed_me), Formatters.number(feed.energyMeMjPerKgDm, locale, 1))
                    InfoRow(stringResource(R.string.feed_cp), Formatters.number(feed.crudeProteinPctDm, locale, 1))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { editing = feed }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = feed }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        FeedEditorDialog(editing, onSave = viewModel::saveFeedstuff, onDismiss = { creating = false; editing = null })
    }
    deleting?.let { feed ->
        ConfirmDialog(stringResource(R.string.feed_delete), stringResource(R.string.feed_delete_message, feed.name),
            { viewModel.deleteFeedstuff(feed.id) }, { deleting = null })
    }
}

@Composable
private fun FeedEditorDialog(
    feed: Feedstuff?,
    onSave: (String?, String, FeedCategory, String, String, String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(feed?.name ?: "") }
    var category by remember { mutableStateOf(feed?.category ?: FeedCategory.FORAGE) }
    var dm by remember { mutableStateOf(feed?.dryMatterPct?.toString() ?: "") }
    var me by remember { mutableStateOf(feed?.energyMeMjPerKgDm?.toString() ?: "") }
    var cp by remember { mutableStateOf(feed?.crudeProteinPctDm?.toString() ?: "") }
    var ndf by remember { mutableStateOf(feed?.fiberNdfPctDm?.toString() ?: "") }
    var ca by remember { mutableStateOf(feed?.calciumPctDm?.toString() ?: "") }
    var p by remember { mutableStateOf(feed?.phosphorusPctDm?.toString() ?: "") }
    var price by remember { mutableStateOf(feed?.pricePerKgAsFed?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (feed == null) R.string.feed_add else R.string.feed_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.feed_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.feed_category), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeedCategory.entries.forEach { c ->
                        FilterChip(category == c, { category = c }, { Text(stringResource(feedCategoryLabel(c))) })
                    }
                }
                OutlinedTextField(dm, { dm = it }, label = { Text(stringResource(R.string.feed_dm)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(me, { me = it }, label = { Text(stringResource(R.string.feed_me)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cp, { cp = it }, label = { Text(stringResource(R.string.feed_cp)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ndf, { ndf = it }, label = { Text(stringResource(R.string.feed_ndf)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ca, { ca = it }, label = { Text(stringResource(R.string.feed_ca)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(p, { p = it }, label = { Text(stringResource(R.string.feed_p)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(price, { price = it }, label = { Text(stringResource(R.string.feed_price)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(feed?.id, name, category, dm, me, cp, ndf, ca, p, price); onDismiss() },
                enabled = name.isNotBlank() && dm.isNotBlank() && me.isNotBlank() && cp.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ==================== Stocks ====================

@Composable
internal fun StocksTab(state: NutritionUiState, viewModel: NutritionViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FeedStock?>(null) }
    var deleting by remember { mutableStateOf<FeedStock?>(null) }
    var moving by remember { mutableStateOf<FeedStock?>(null) }
    var history by remember { mutableStateOf<FeedStock?>(null) }
    val locale = Locale.getDefault()
    fun feedName(stock: FeedStock): String =
        state.feedstuffs.firstOrNull { it.id == stock.feedstuffId }?.name ?: "—"
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            if (state.lowStockIds.isNotEmpty()) {
                Text(
                    "${stringResource(R.string.stock_low_title)} : ${state.lowStockIds.size}",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium,
                )
            }
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.stock_add)) }
        }
        if (state.stocks.isEmpty()) item { EmptyText(stringResource(R.string.stock_empty)) }
        items(state.stocks, key = { it.id }) { stock ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(feedName(stock), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (stock.id in state.lowStockIds) {
                            AssistChip(onClick = {}, label = { Text(stringResource(R.string.stock_low), color = MaterialTheme.colorScheme.error) })
                        }
                    }
                    InfoRow(stringResource(R.string.stock_quantity), Formatters.number(stock.quantityKg, locale, 1))
                    stock.minThresholdKg?.let { InfoRow(stringResource(R.string.stock_threshold), Formatters.number(it, locale, 1)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { moving = stock }) { Text(stringResource(R.string.movement_add)) }
                        TextButton(onClick = { viewModel.selectStock(stock.id); history = stock }) { Text(stringResource(R.string.movement_history)) }
                        TextButton(onClick = { editing = stock }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = stock }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
    if (creating || editing != null) {
        StockEditorDialog(editing, state, onSave = viewModel::saveStock, onDismiss = { creating = false; editing = null })
    }
    moving?.let { stock ->
        MovementDialog(feedName(stock), onSave = { type, qty, date -> viewModel.recordMovement(stock.id, type, qty, date) }, onDismiss = { moving = null })
    }
    history?.let { stock ->
        MovementHistoryDialog(feedName(stock), state.movements, onDismiss = { viewModel.selectStock(null); history = null })
    }
    deleting?.let { stock ->
        ConfirmDialog(stringResource(R.string.stock_delete), stringResource(R.string.stock_delete_message),
            { viewModel.deleteStock(stock.id) }, { deleting = null })
    }
}

@Composable
private fun StockEditorDialog(
    stock: FeedStock?,
    state: NutritionUiState,
    onSave: (String?, String, String?, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var feedstuffId by remember { mutableStateOf(stock?.feedstuffId) }
    var locationId by remember { mutableStateOf(stock?.locationId) }
    var qty by remember { mutableStateOf(stock?.quantityKg?.toString() ?: "") }
    var threshold by remember { mutableStateOf(stock?.minThresholdKg?.toString() ?: "") }
    var picker by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (stock == null) R.string.stock_add else R.string.stock_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "feed" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.stock_feed) + " : " +
                        (state.feedstuffs.firstOrNull { it.id == feedstuffId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "location" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.location) + " : " +
                        (state.locations.firstOrNull { it.id == locationId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedTextField(qty, { qty = it }, label = { Text(stringResource(R.string.stock_quantity)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(threshold, { threshold = it }, label = { Text(stringResource(R.string.stock_threshold)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { feedstuffId?.let { onSave(stock?.id, it, locationId, qty, threshold) }; onDismiss() },
                enabled = feedstuffId != null && qty.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "feed" -> SelectorDialog(stringResource(R.string.stock_feed), state.feedstuffs.map { it.id to it.name }, feedstuffId, false, { id -> id?.let { feedstuffId = it } }, { picker = null })
        "location" -> SelectorDialog(stringResource(R.string.location), state.locations.map { it.id to it.name }, locationId, true, { locationId = it }, { picker = null })
    }
}

@Composable
private fun MovementDialog(
    stockLabel: String,
    onSave: (StockMovementType, String, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(StockMovementType.IN) }
    var qty by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.movement_add) + " · " + stockLabel) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.movement_type), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StockMovementType.entries.forEach { t ->
                        FilterChip(type == t, { type = t }, { Text(stringResource(stockMovementTypeLabel(t))) })
                    }
                }
                OutlinedTextField(qty, { qty = it }, label = { Text(stringResource(R.string.movement_quantity)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(type, qty, date); onDismiss() }, enabled = qty.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MovementHistoryDialog(stockLabel: String, movements: List<FeedStockMovement>, onDismiss: () -> Unit) {
    val locale = Locale.getDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.movement_history) + " · " + stockLabel) },
        text = {
            if (movements.isEmpty()) {
                EmptyText(stringResource(R.string.movement_empty))
            } else {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(movements, key = { it.id }) { m ->
                        InfoRow(
                            Formatters.date(m.movementDate, locale) + " · " + stringResource(stockMovementTypeLabel(m.type)),
                            Formatters.number(m.quantityKg, locale, 1) + " kg",
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

// ==================== Distributions ====================

@Composable
internal fun DistributionsTab(state: NutritionUiState, viewModel: NutritionViewModel) {
    var adding by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.distribution_add)) } }
        if (state.distributions.isEmpty()) item { EmptyText(stringResource(R.string.distribution_empty)) }
        items(state.distributions, key = { it.id }) { d ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(
                            state.codes[d.animalId] ?: state.lots.firstOrNull { it.id == d.lotId }?.name ?: "—",
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                        )
                        Text(Formatters.date(d.distributionDate, locale), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        Formatters.number(d.quantityKg, locale, 1) + " kg" +
                            (state.stocks.firstOrNull { it.id == d.feedStockId }?.let { stock ->
                                " · " + (state.feedstuffs.firstOrNull { it.id == stock.feedstuffId }?.name ?: "")
                            } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (adding) DistributionDialog(state, onSave = viewModel::recordDistribution, onDismiss = { adding = false })
}

@Composable
private fun DistributionDialog(
    state: NutritionUiState,
    onSave: (String?, String?, String?, String?, LocalDate, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var rationId by remember { mutableStateOf<String?>(null) }
    var stockId by remember { mutableStateOf<String?>(null) }
    var lotId by remember { mutableStateOf<String?>(null) }
    var animalId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var qty by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf<String?>(null) }
    // stringResource est @Composable : lecture dans le scope composable uniquement.
    // Une fonction locale n'est PAS un contexte composable (règle du compilateur Compose).
    val noneLabel = stringResource(R.string.none)
    fun stockLabel(id: String?): String = state.stocks.firstOrNull { it.id == id }?.let { stock ->
        state.feedstuffs.firstOrNull { it.id == stock.feedstuffId }?.name
    } ?: noneLabel
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.distribution_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "lot" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.lot) + " : " + (state.lots.firstOrNull { it.id == lotId }?.name ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "animal" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[animalId] ?: stringResource(R.string.none)))
                }
                OutlinedButton(onClick = { picker = "stock" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.distribution_stock) + " : " + stockLabel(stockId))
                }
                OutlinedButton(onClick = { picker = "ration" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.distribution_ration) + " : " +
                        (state.rations.firstOrNull { it.id == rationId }?.name ?: stringResource(R.string.none)))
                }
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(qty, { qty = it }, label = { Text(stringResource(R.string.distribution_quantity)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(rationId, stockId, lotId, animalId, date, qty); onDismiss() },
                enabled = (lotId != null || animalId != null) && qty.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    when (picker) {
        "lot" -> SelectorDialog(stringResource(R.string.lot), state.lots.map { it.id to it.name }, lotId, true, { lotId = it }, { picker = null })
        "animal" -> SelectorDialog(stringResource(R.string.label_animal), state.animals, animalId, true, { animalId = it }, { picker = null })
        "stock" -> SelectorDialog(stringResource(R.string.distribution_stock), state.stocks.map { it.id to (state.feedstuffs.firstOrNull { f -> f.id == it.feedstuffId }?.name ?: it.id) }, stockId, true, { stockId = it }, { picker = null })
        "ration" -> SelectorDialog(stringResource(R.string.distribution_ration), state.rations.map { it.id to it.name }, rationId, true, { rationId = it }, { picker = null })
    }
}