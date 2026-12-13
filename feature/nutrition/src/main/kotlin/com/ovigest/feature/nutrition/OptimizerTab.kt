@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.feature.nutrition.R as NutritionR
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * LOT N3 — onglet « Optimiser » : formulation de ration AU MOINDRE COÛT.
 *
 * Profil animal = le MÊME formulaire que l'onglet Besoins ([RequirementsProfileFields],
 * état dédié au calculateur d'optimisation). Le résultat est RECALCULÉ en continu hors
 * thread principal (ViewModel, mapLatest + Dispatchers.Default) : aucune action « calculer ».
 *
 * La proposition est enregistrable comme ration normale (saveRation existant, écriture
 * atomique du repository) puis distribuable via le lot N2 — aucun nouveau chemin d'écriture.
 */
@Composable
internal fun OptimizerTab(viewModel: NutritionViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.optimizerForm.collectAsStateWithLifecycle()
    val config by viewModel.optimizerConfig.collectAsStateWithLifecycle()
    val result by viewModel.optimizerResult.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    val feeds = remember(state.feedstuffs) { state.feedstuffs.sortedBy { it.name } }
    val unpricedCount = feeds.count { it.pricePerKgAsFed == null }

    LaunchedEffect(saved) { if (saved) { delay(4000); saved = false } }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(stringResource(NutritionR.string.nutrition_optimizer_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(NutritionR.string.nutrition_optimizer_disclaimer),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            SectionTitle(stringResource(NutritionR.string.nutrition_optimizer_profile))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RequirementsProfileFields(form) { transform -> viewModel.updateOptimizerForm(transform) }
                }
            }
        }
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow(
                        stringResource(NutritionR.string.nutrition_optimizer_forage_min),
                        config.forageEnabled,
                    ) { viewModel.setForageEnabled(it) }
                    if (config.forageEnabled) {
                        OutlinedTextField(
                            config.foragePercentText, { viewModel.setForagePercent(it) },
                            label = { Text(stringResource(NutritionR.string.nutrition_optimizer_forage_percent)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(NutritionR.string.nutrition_optimizer_candidates))
            if (unpricedCount > 0) {
                Text(
                    stringResource(NutritionR.string.nutrition_optimizer_unpriced, unpricedCount),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(feeds, key = { it.id }) { feed ->
            OptimizerFeedCard(feed, config, state.currencyCode, locale, viewModel)
        }
        item {
            when (val current = result) {
                is OptimizerResult.Success -> ProposalCard(
                    proposal = current.proposal,
                    currencyCode = state.currencyCode,
                    locale = locale,
                    onSave = { saving = true },
                )
                is OptimizerResult.Infeasible -> {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(NutritionR.string.nutrition_optimizer_infeasible),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                stringResource(
                                    when (current.hint) {
                                        RelaxationHint.REDUCE_FORAGE_MIN -> NutritionR.string.nutrition_optimizer_hint_forage
                                        RelaxationHint.RAISE_CAPS -> NutritionR.string.nutrition_optimizer_hint_caps
                                        RelaxationHint.RELAX_BOTH -> NutritionR.string.nutrition_optimizer_hint_both
                                        RelaxationHint.ADD_FEEDS -> NutritionR.string.nutrition_optimizer_hint_feeds
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                is OptimizerResult.Undefined -> EmptyText(stringResource(undefinedReasonLabel(current.reason)))
            }
            if (saved) {
                Text(
                    stringResource(NutritionR.string.nutrition_optimizer_saved),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    if (saving) {
        val proposal = (result as? OptimizerResult.Success)?.proposal
        if (proposal == null) {
            LaunchedEffect(Unit) { saving = false }
        } else {
            SaveOptimizedRationDialog(
                onConfirm = { name ->
                    viewModel.saveRation(
                        id = null,
                        name = name,
                        targetCategory = null,
                        targetPhysio = form.status,
                        ingredients = proposal.ingredients.map { it.feedstuffId to it.quantityAsFedKg },
                    )
                    saving = false
                    saved = true
                },
                onDismiss = { saving = false },
            )
        }
    }
}

/** Carte candidat : inclusion, prix, valeurs clés, plafond optionnel kg/j/tête. */
@Composable
private fun OptimizerFeedCard(
    feed: Feedstuff,
    config: OptimizerConfig,
    currencyCode: String,
    locale: Locale,
    viewModel: NutritionViewModel,
) {
    val included = feed.id !in config.excludedFeedIds
    val priced = feed.pricePerKgAsFed != null
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = included && priced,
                    onCheckedChange = { viewModel.toggleOptimizerFeed(feed.id) },
                    enabled = priced,
                )
                Column(Modifier.weight(1f)) {
                    Text(feed.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        (feed.pricePerKgAsFed?.let { Formatters.money(it, currencyCode, locale) + "/kg" }
                            ?: stringResource(NutritionR.string.nutrition_optimizer_no_price)) +
                            " · ME " + Formatters.number(feed.energyMeMjPerKgDm, locale, 1) +
                            " · PB " + Formatters.number(feed.crudeProteinPctDm, locale, 1) + " %",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (included && priced) {
                OutlinedTextField(
                    config.capsText[feed.id] ?: "",
                    { viewModel.setOptimizerCap(feed.id, it) },
                    label = { Text(stringResource(NutritionR.string.nutrition_optimizer_cap)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Proposition chiffrée : quantités, évaluation RECALCULÉE, coût, garde-fous signalés. */
@Composable
private fun ProposalCard(
    proposal: RationProposal,
    currencyCode: String,
    locale: Locale,
    onSave: () -> Unit,
) {
    val eval = proposal.evaluation
    SectionTitle(stringResource(NutritionR.string.nutrition_optimizer_result_title))
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            proposal.ingredients.forEach { ingredient ->
                InfoRow(
                    ingredient.feedName,
                    Formatters.number(ingredient.quantityAsFedKg, locale, 3) + " " +
                        stringResource(NutritionR.string.nutrition_unit_kg_per_day) + " · " +
                        Formatters.money(ingredient.costPerDay, currencyCode, locale),
                )
            }
            InfoRow(
                stringResource(NutritionR.string.nutrition_optimizer_cost_per_day),
                Formatters.money(proposal.costPerDay, currencyCode, locale),
            )
            InfoRow(stringResource(R.string.ration_eval_dm), Formatters.number(eval.totals.dryMatterKg, locale, 2))
            InfoRow(stringResource(R.string.ration_eval_me), Formatters.number(eval.totals.energyMeMj, locale, 1))
            InfoRow(stringResource(R.string.ration_eval_cp), Formatters.number(eval.totals.crudeProteinG, locale, 0))
            InfoRow(stringResource(R.string.ration_eval_ca), Formatters.number(eval.totals.calciumG, locale, 1))
            InfoRow(stringResource(R.string.ration_eval_p), Formatters.number(eval.totals.phosphorusG, locale, 1))
            eval.caPRatio?.let { InfoRow(stringResource(R.string.ration_eval_ratio), Formatters.number(it, locale, 2)) }
            eval.energyCoveragePercent?.let {
                InfoRow(stringResource(R.string.ration_eval_energy_cov), Formatters.number(it, locale, 0) + " %")
            }
            eval.proteinCoveragePercent?.let {
                InfoRow(stringResource(R.string.ration_eval_protein_cov), Formatters.number(it, locale, 0) + " %")
            }
            proposal.forageShareActualPercent?.let {
                InfoRow(
                    stringResource(NutritionR.string.nutrition_optimizer_forage_actual),
                    Formatters.number(it, locale, 0) + " %",
                )
            }
            if (!proposal.mineralsGuaranteed) {
                Text(
                    stringResource(NutritionR.string.nutrition_optimizer_minerals_off),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            if (eval.flags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    eval.flags.forEach { flag ->
                        AssistChip(onClick = {}, label = { Text(stringResource(rationFlagLabel(flag))) })
                    }
                }
            }
            Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(NutritionR.string.nutrition_optimizer_save))
            }
        }
    }
}

/** Nom de la nouvelle ration (l'enregistrement réutilise saveRation : atomique, journalisé). */
@Composable
private fun SaveOptimizedRationDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(NutritionR.string.nutrition_optimizer_save)) },
        text = {
            OutlinedTextField(
                name, { name = it },
                label = { Text(stringResource(NutritionR.string.nutrition_optimizer_name)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}