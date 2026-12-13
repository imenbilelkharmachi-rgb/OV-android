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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.feature.nutrition.R as NutritionR
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Ration
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.RationFlag
import com.ovigest.core.zootech.RationIngredientInput
import com.ovigest.core.zootech.RequirementsInput
import com.ovigest.core.zootech.valueOrNull
import java.util.Locale

/** Ligne d'ingrédient en cours d'édition (aliment + kg/jour/tête). */
private data class IngredientRow(val feedstuffId: String? = null, val qtyText: String = "")

@Composable
internal fun RationsTab(state: NutritionUiState, viewModel: NutritionViewModel) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Ration?>(null) }
    var deleting by remember { mutableStateOf<Ration?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ration_add)) } }
        if (state.rations.isEmpty()) item { EmptyText(stringResource(R.string.ration_empty)) }
        items(state.rations, key = { it.id }) { ration ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(ration.name, style = MaterialTheme.typography.titleMedium)
                    ration.targetCategory?.let { InfoRow(stringResource(R.string.ration_target_category), stringResource(categoryLabel(it))) }
                    ration.targetPhysiologicalStatus?.let { InfoRow(stringResource(R.string.ration_target_physio), stringResource(physioLabel(it))) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // LOT N2 — distribution professionnelle : ration × effectif en une opération.
                        TextButton(onClick = { viewModel.openBatch(ration.id) }) { Text(stringResource(NutritionR.string.nutrition_batch_distribute)) }
                        TextButton(onClick = { editing = ration }) { Text(stringResource(R.string.edit)) }
                        TextButton(onClick = { deleting = ration }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        RationEditorDialog(state, editing, viewModel, onDismiss = { creating = false; editing = null })
    }
    deleting?.let { ration ->
        ConfirmDialog(stringResource(R.string.ration_delete), stringResource(R.string.ration_delete_message, ration.name),
            { viewModel.deleteRation(ration.id) }, { deleting = null })
    }
    // LOT N2 — aperçu/confirmation de distribution par effectif (null = fermé).
    BatchDistributionDialog(state, viewModel)
}

@Composable
private fun RationEditorDialog(
    state: NutritionUiState,
    ration: Ration?,
    viewModel: NutritionViewModel,
    onDismiss: () -> Unit,
) {
    var name by remember(ration?.id) { mutableStateOf(ration?.name ?: "") }
    var targetCategory by remember(ration?.id) { mutableStateOf(ration?.targetCategory) }
    var targetPhysio by remember(ration?.id) { mutableStateOf(ration?.targetPhysiologicalStatus) }
    val rows = remember(ration?.id) {
        mutableStateListOf<IngredientRow>().apply { if (ration == null) add(IngredientRow()) }
    }


    var ingredientsLoaded by remember(ration?.id) { mutableStateOf(ration == null) }

    // Préremplissage des ingrédients existants (les identifiants seront régénérés à la sauvegarde).
    LaunchedEffect(ration?.id) {
        if (ration != null) {
            val loaded = viewModel.ingredientsOf(ration.id)
            rows.clear()
            rows.addAll(loaded.map { IngredientRow(it.feedstuffId, it.quantityKgPerDay.toString()) })
            if (rows.isEmpty()) rows.add(IngredientRow())
            ingredientsLoaded = true
        }
    }

    // Profil animal pour l'évaluation (indicative, calculée par le moteur zootechnique).
    var weightText by remember { mutableStateOf("50") }
    var profileStatus by remember { mutableStateOf(ration?.targetPhysiologicalStatus ?: PhysiologicalStatus.OPEN) }
    var lateGestation by remember { mutableStateOf(false) }
    var litterText by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf<String?>(null) }
    var rowPickerIndex by remember { mutableIntStateOf(-1) }
    val locale = Locale.getDefault()

    val inputs = rows.mapNotNull { row ->
        val feed = state.feedstuffs.firstOrNull { it.id == row.feedstuffId } ?: return@mapNotNull null
        val qty = row.qtyText.trim().replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
        if (qty <= 0.0) return@mapNotNull null
        RationIngredientInput(
            name = feed.name, quantityAsFedKg = qty, dryMatterPct = feed.dryMatterPct,
            energyMeMjPerKgDm = feed.energyMeMjPerKgDm, crudeProteinPctDm = feed.crudeProteinPctDm,
            calciumPctDm = feed.calciumPctDm, phosphorusPctDm = feed.phosphorusPctDm,
            pricePerKgAsFed = feed.pricePerKgAsFed,
        )
    }

    val evaluation = remember(inputs, weightText, profileStatus, lateGestation, litterText) {
        val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
        val litter = litterText.trim().toIntOrNull()
        if (weight == null || weight <= 0.0 || inputs.isEmpty()) null
        else {
            val requirements = NutritionRequirements.estimate(
                RequirementsInput(
                    weightKg = weight, sex = Sex.FEMALE, physiologicalStatus = profileStatus,
                    lateGestation = lateGestation, litterSize = litter,
                )
            )
            requirements.valueOrNull()?.let { NutritionRequirements.evaluateRation(inputs, it).valueOrNull() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (ration == null) R.string.ration_add else R.string.ration_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.ration_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { picker = "category" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ration_target_category) + " : " +
                        (targetCategory?.let { stringResource(categoryLabel(it)) } ?: stringResource(R.string.choice_all)))
                }
                OutlinedButton(onClick = { picker = "physio" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ration_target_physio) + " : " +
                        (targetPhysio?.let { stringResource(physioLabel(it)) } ?: stringResource(R.string.choice_all)))
                }
                SectionTitle(stringResource(R.string.ration_ingredients))
                rows.forEachIndexed { index, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { rowPickerIndex = index }, modifier = Modifier.weight(1f)) {
                            Text(
                                state.feedstuffs.firstOrNull { it.id == row.feedstuffId }?.name
                                    ?: stringResource(R.string.stock_feed),
                                maxLines = 1,
                            )
                        }
                        OutlinedTextField(
                            row.qtyText,
                            { v -> if (index < rows.size) rows[index] = row.copy(qtyText = v) },
                            label = { Text(stringResource(NutritionR.string.nutrition_unit_kg_per_day)) },
                            singleLine = true,
                            modifier = Modifier.weight(0.6f),
                        )
                        TextButton(onClick = { if (index < rows.size) rows.removeAt(index) }) { Text(stringResource(R.string.lamb_remove)) }
                    }
                }
                OutlinedButton(onClick = { rows.add(IngredientRow()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ration_ingredient_add))
                }
                SectionTitle(stringResource(R.string.ration_eval_profile))
                OutlinedTextField(weightText, { weightText = it }, label = { Text(stringResource(R.string.ration_eval_weight)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhysiologicalStatus.entries.forEach { s ->
                        FilterChip(profileStatus == s, { profileStatus = s }, { Text(stringResource(physioLabel(s))) })
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.needs_late_gestation), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = lateGestation, onCheckedChange = { lateGestation = it })
                }
                OutlinedTextField(litterText, { litterText = it }, label = { Text(stringResource(R.string.needs_litter)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                evaluation?.let { eval ->
                    SectionTitle(stringResource(R.string.ration_eval_title))
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            InfoRow(stringResource(R.string.ration_eval_dm), Formatters.number(eval.totals.dryMatterKg, locale, 2))
                            InfoRow(stringResource(R.string.ration_eval_me), Formatters.number(eval.totals.energyMeMj, locale, 1))
                            InfoRow(stringResource(R.string.ration_eval_cp), Formatters.number(eval.totals.crudeProteinG, locale, 0))
                            InfoRow(stringResource(R.string.ration_eval_ca), Formatters.number(eval.totals.calciumG, locale, 1))
                            InfoRow(stringResource(R.string.ration_eval_p), Formatters.number(eval.totals.phosphorusG, locale, 1))
                            eval.totals.costPerDay?.let { InfoRow(stringResource(R.string.ration_eval_cost), Formatters.number(it, locale, 2)) }
                            eval.caPRatio?.let { InfoRow(stringResource(R.string.ration_eval_ratio), Formatters.number(it, locale, 2)) }
                            eval.energyCoveragePercent?.let { InfoRow(stringResource(R.string.ration_eval_energy_cov), Formatters.number(it, locale, 0) + " %") }
                            eval.proteinCoveragePercent?.let { InfoRow(stringResource(R.string.ration_eval_protein_cov), Formatters.number(it, locale, 0) + " %") }
                            if (eval.flags.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    eval.flags.forEach { flag ->
                                        AssistChip(onClick = {}, label = { Text(stringResource(rationFlagLabel(flag))) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val pairs = rows.mapNotNull { row ->
                        val feedId = row.feedstuffId ?: return@mapNotNull null
                        val qty = row.qtyText.trim().replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
                        if (qty <= 0.0) null else feedId to qty
                    }
                    viewModel.saveRation(ration?.id, name, targetCategory, targetPhysio, pairs)
                    onDismiss()
                },
                enabled = name.isNotBlank() && ingredientsLoaded,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

    when (picker) {
        "category" -> SelectorDialog(
            stringResource(R.string.ration_target_category),
            AnimalCategory.entries.map { it.name to stringResource(categoryLabel(it)) },
            targetCategory?.name, true,
            { n -> targetCategory = n?.let(AnimalCategory::valueOf) }, { picker = null },
        )
        "physio" -> SelectorDialog(
            stringResource(R.string.ration_target_physio),
            PhysiologicalStatus.entries.map { it.name to stringResource(physioLabel(it)) },
            targetPhysio?.name, true,
            { n -> targetPhysio = n?.let(PhysiologicalStatus::valueOf) }, { picker = null },
        )
    }

    if (rowPickerIndex >= 0) {
        val index = rowPickerIndex
        SelectorDialog(
            stringResource(R.string.stock_feed),
            state.feedstuffs.map { it.id to it.name },
            rows.getOrNull(index)?.feedstuffId, false,
            { id -> if (id != null && index < rows.size) rows[index] = rows[index].copy(feedstuffId = id) },
            { rowPickerIndex = -1 },
        )
    }
}

/**
 * LOT N2 — distribution d'une ration à un lot/animal : aperçu PUR (quantités × effectif,
 * stocks résolus, suffisance cumulée, coûts) puis confirmation ATOMIQUE via le repository.
 * L'effectif est prérempli depuis les animaux vivants du lot ; chaque stock est modifiable.
 */
@Composable
internal fun BatchDistributionDialog(state: NutritionUiState, viewModel: NutritionViewModel) {
    val draft by viewModel.batch.collectAsStateWithLifecycle()
    val current = draft ?: return
    var picker by remember { mutableStateOf<String?>(null) }
    var rowPickerFeed by remember { mutableStateOf<String?>(null) }
    val locale = Locale.getDefault()
    val noneLabel = stringResource(R.string.none)
    val headCount = current.headCountText.trim().toIntOrNull()
    val preview = remember(current.ingredients, current.selectedStocks, headCount, state.feedstuffs, state.stocks) {
        if (headCount == null) null
        else NutritionPlanning.batchPreview(current.ingredients, headCount, state.feedstuffs, state.stocks, current.selectedStocks)
    }
    fun stockOptionLabel(stock: FeedStock): String {
        val feedName = state.feedstuffs.firstOrNull { it.id == stock.feedstuffId }?.name ?: stock.id
        val location = state.locations.firstOrNull { it.id == stock.locationId }?.name
        return feedName + " · " + Formatters.number(stock.quantityKg, locale, 0) + " kg" + (location?.let { " · $it" } ?: "")
    }
    AlertDialog(
        onDismissRequest = { if (!current.busy) viewModel.closeBatch() },
        title = { Text(stringResource(NutritionR.string.nutrition_batch_title) + " · " + current.rationName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "lot" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.lot) + " : " + (state.lots.firstOrNull { it.id == current.lotId }?.name ?: noneLabel))
                }
                OutlinedButton(onClick = { picker = "animal" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_animal) + " : " + (state.codes[current.animalId] ?: noneLabel))
                }
                if (current.lotId == null && current.animalId == null) {
                    Text(
                        stringResource(NutritionR.string.nutrition_batch_target_hint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    current.headCountText,
                    { v -> viewModel.updateBatch { it.copy(headCountText = v) } },
                    label = { Text(stringResource(NutritionR.string.nutrition_batch_head_count)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                DatePickerField(
                    stringResource(R.string.label_date), current.date,
                    { d -> viewModel.updateBatch { it.copy(date = d) } },
                    allowFutureDates = false,
                )
                SectionTitle(stringResource(R.string.ration_ingredients))
                if (preview != null) {
                    preview.rows.forEach { row ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(row.feedName, style = MaterialTheme.typography.titleSmall)
                                InfoRow(stringResource(NutritionR.string.nutrition_batch_per_head), Formatters.number(row.perHeadKg, locale, 2))
                                InfoRow(stringResource(R.string.total), Formatters.number(row.totalKg, locale, 2) + " kg")
                                OutlinedButton(onClick = { rowPickerFeed = row.feedstuffId }, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        stringResource(NutritionR.string.nutrition_batch_stock) + " : " +
                                            (state.stocks.firstOrNull { it.id == row.stockId }?.let { stockOptionLabel(it) } ?: noneLabel),
                                        maxLines = 2,
                                    )
                                }
                                row.availableKg?.let {
                                    Text(
                                        stringResource(NutritionR.string.nutrition_batch_available, Formatters.number(it, locale, 1)),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!row.sufficient) {
                                    Text(
                                        stringResource(if (row.stockId == null) NutritionR.string.nutrition_batch_no_stock else NutritionR.string.nutrition_batch_insufficient),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                row.cost?.let { InfoRow(stringResource(NutritionR.string.nutrition_distribution_cost), Formatters.money(it, state.currencyCode, locale)) }
                            }
                        }
                    }
                    SectionTitle(stringResource(R.string.total))
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            InfoRow(stringResource(NutritionR.string.nutrition_batch_total_kg), Formatters.number(preview.totalAsFedKg, locale, 1))
                            InfoRow(stringResource(NutritionR.string.nutrition_batch_total_dm), Formatters.number(preview.totalDmKg, locale, 2))
                            preview.totalCost?.let { InfoRow(stringResource(NutritionR.string.nutrition_batch_total_cost), Formatters.money(it, state.currencyCode, locale)) }
                            preview.costPerHead?.let { InfoRow(stringResource(NutritionR.string.nutrition_batch_cost_per_head), Formatters.money(it, state.currencyCode, locale)) }
                        }
                    }
                } else {
                    current.ingredients.forEach { ingredient ->
                        InfoRow(
                            state.feedstuffs.firstOrNull { it.id == ingredient.feedstuffId }?.name ?: ingredient.feedstuffId,
                            Formatters.number(ingredient.perHeadKg, locale, 2) + " " + stringResource(NutritionR.string.nutrition_unit_kg_per_day),
                        )
                    }
                    Text(
                        stringResource(NutritionR.string.error_head_count_invalid),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { viewModel.confirmBatch() },
                enabled = !current.busy && preview != null && preview.allSufficient &&
                    (current.lotId != null || current.animalId != null),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.closeBatch() }, enabled = !current.busy) { Text(stringResource(R.string.cancel)) }
        },
    )
    when (picker) {
        "lot" -> SelectorDialog(
            stringResource(R.string.lot), state.lots.map { it.id to it.name }, current.lotId, true,
            { id -> viewModel.selectBatchLot(id) }, { picker = null },
        )
        "animal" -> SelectorDialog(
            stringResource(R.string.label_animal), state.animals, current.animalId, true,
            { id -> viewModel.updateBatch { it.copy(animalId = id) } }, { picker = null },
        )
    }
    rowPickerFeed?.let { feedId ->
        SelectorDialog(
            stringResource(NutritionR.string.nutrition_batch_stock),
            state.stocks.filter { it.feedstuffId == feedId }.map { it.id to stockOptionLabel(it) },
            current.selectedStocks[feedId], true,
            { id -> viewModel.selectBatchStock(feedId, id) }, { rowPickerFeed = null },
        )
    }
}

/** Traduction locale des drapeaux d'évaluation (enum du moteur zootechnique).
 *  LOT N3 : visibilité internal — partagée avec l'onglet Optimiser (aucun doublon). */
internal fun rationFlagLabel(flag: RationFlag): Int = when (flag) {
    RationFlag.ENERGY_DEFICIT -> R.string.flag_energy_deficit
    RationFlag.ENERGY_EXCESS -> R.string.flag_energy_excess
    RationFlag.PROTEIN_DEFICIT -> R.string.flag_protein_deficit
    RationFlag.PROTEIN_EXCESS -> R.string.flag_protein_excess
    RationFlag.CA_P_RATIO_LOW -> R.string.flag_ca_p_low
    RationFlag.CA_P_RATIO_HIGH -> R.string.flag_ca_p_high
    RationFlag.CALCIUM_DEFICIT -> R.string.flag_calcium_deficit
    RationFlag.PHOSPHORUS_DEFICIT -> R.string.flag_phosphorus_deficit
    RationFlag.MINERAL_DATA_MISSING -> R.string.flag_mineral_missing
    RationFlag.DM_INTAKE_EXCEEDED -> NutritionR.string.flag_dm_intake_exceeded
}