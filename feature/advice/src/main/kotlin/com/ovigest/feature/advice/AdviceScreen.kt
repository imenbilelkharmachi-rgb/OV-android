package com.ovigest.feature.advice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.AdviceTip
import com.ovigest.core.advice.R as AdviceR

/**
 * Module Conseils : 700 conseils vérifiés par module couvert, recherche, filtres, favoris, sources.
 * LOT ADVICE+ — le CONTENU (titres, corps, thèmes des conseils) suit la langue de contenu
 * persistée ; RTL automatique via AdviceDirection quand ar est choisi, même si l'app reste
 * en fr/en. Le détail intègre le même sélecteur centralisé que le popup : changement instantané,
 * feuille conservée ouverte (le ViewModel retraduit le conseil via son id stable).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdviceScreen(viewModel: AdviceViewModel = hiltViewModel(), onOpenWiki: (String?) -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    if (!state.enabled) {
        DisabledAdvice(onEnable = { viewModel.setEnabled(true) })
        return
    }

    Column(Modifier.fillMaxSize()) {
        // En-tête : dégradé multi-teintes dérivé des catégories du module.
        Box(
            Modifier.fillMaxWidth().background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ),
            ).padding(16.dp),
        ) {
            Column {
                Text(stringResource(AdviceR.string.advice_module_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(AdviceR.string.advice_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(AdviceR.string.advice_count, state.total), fontWeight = FontWeight.SemiBold) },
                )
                if (state.wikiAvailable) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onOpenWiki(null) }) {
                        Icon(Icons.Filled.Menu, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(AdviceR.string.advice_wiki_open))
                    }
                }
            }
        }

        // Sélecteur de module (catalogues disponibles).
        ScrollableTabRow(selectedTabIndex = state.modules.indexOf(state.module).coerceAtLeast(0), edgePadding = 8.dp) {
            state.modules.forEach { module ->
                Tab(
                    selected = state.module == module,
                    onClick = { viewModel.selectModule(module) },
                    text = { Text(stringResource(moduleLabel(module)), maxLines = 1) },
                )
            }
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    label = { Text(stringResource(AdviceR.string.advice_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(state.favoritesOnly, viewModel::toggleFavoritesOnly, {
                        Text(stringResource(AdviceR.string.advice_favorites_only))
                    })
                    FilterChip(!state.sortByTheme, viewModel::toggleSort, {
                        Text(stringResource(AdviceR.string.advice_sort_priority))
                    })
                    FilterChip(state.sortByTheme, viewModel::toggleSort, {
                        Text(stringResource(AdviceR.string.advice_sort_theme))
                    })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvicePriority.entries.forEach { priority ->
                        FilterChip(
                            selected = priority in state.priorities,
                            onClick = { viewModel.togglePriority(priority) },
                            label = { Text(stringResource(priorityLabel(priority))) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.ovigest.core.advice.AdviceCategory.entries.forEach { category ->
                        FilterChip(
                            selected = category in state.categories,
                            onClick = { viewModel.toggleCategory(category) },
                            label = { Text(stringResource(categoryLabel(category)), color = categoryColor(category)) },
                        )
                    }
                }
            }

            if (state.tips.isEmpty() && !state.loading) {
                item { Text(stringResource(AdviceR.string.advice_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            items(state.tips, key = { it.id }) { tip ->
                TipCard(
                    tip = tip,
                    favorite = tip.id in state.favorites,
                    language = state.language,
                    onOpen = { viewModel.openDetail(tip) },
                    onFavorite = { viewModel.toggleFavorite(tip.id) },
                )
            }
        }
    }

    state.detail?.let { tip ->
        ModalBottomSheet(onDismissRequest = viewModel::closeDetail) {
            TipDetail(
                tip = tip,
                favorite = tip.id in state.favorites,
                language = state.language,
                onLanguage = viewModel::setLanguage,
                onFavorite = { viewModel.toggleFavorite(tip.id) },
                wikiArticleId = state.detailArticleId,
                onOpenWiki = onOpenWiki,
            )
        }
    }
}

@Composable
private fun TipCard(
    tip: AdviceTip,
    favorite: Boolean,
    language: String,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
) {
    val color = categoryColor(tip.category)
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(categoryIcon(tip.category), null, tint = color) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // CONTENU du conseil dans la langue choisie (RTL ar même si l'app est en fr/en).
                AdviceDirection(language) {
                    Column {
                        Text(tip.title, style = MaterialTheme.typography.titleMedium)
                        Text(tip.body, style = MaterialTheme.typography.bodyMedium, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            PriorityBadge(tip.priority)
                            Text(tip.theme, style = MaterialTheme.typography.bodySmall, color = color)
                        }
                    }
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(if (favorite) AdviceR.string.advice_favorite_remove else AdviceR.string.advice_favorite_add),
                    tint = if (favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PriorityBadge(priority: AdvicePriority) {
    val (container, content) = when (priority) {
        AdvicePriority.ESSENTIAL -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        AdvicePriority.RECOMMENDED -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        AdvicePriority.ADVANCED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = container) {
        Text(
            stringResource(priorityLabel(priority)),
            style = MaterialTheme.typography.bodySmall,
            color = content,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun TipDetail(
    tip: AdviceTip,
    favorite: Boolean,
    language: String,
    onLanguage: (String) -> Unit,
    onFavorite: () -> Unit,
    wikiArticleId: String?,
    onOpenWiki: (String?) -> Unit,
) {
    val color = categoryColor(tip.category)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sélecteur centralisé (même composant que le popup) : la feuille reste ouverte,
        // le ViewModel retraduit le conseil via son id stable et recompose instantanément.
        AdviceLanguageSelector(selected = language, onSelect = onLanguage)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(
                    Brush.linearGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.10f))),
                ),
                contentAlignment = Alignment.Center,
            ) { Icon(categoryIcon(tip.category), null, tint = color) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(AdviceR.string.advice_detail_title), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AdviceDirection(language) {
                    Text(tip.title, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PriorityBadge(tip.priority)
            AssistChip(onClick = {}, label = { Text(stringResource(categoryLabel(tip.category)), color = color) })
            AssistChip(onClick = {}, label = { Text(tip.theme) })
        }
        AdviceDirection(language) {
            Text(tip.body, style = MaterialTheme.typography.bodyLarge)
        }
        if (wikiArticleId != null) {
            OutlinedButton(onClick = { onOpenWiki(wikiArticleId) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Menu, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(AdviceR.string.advice_wiki_related))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Favorite, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(AdviceR.string.advice_verified), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Text(stringResource(AdviceR.string.advice_sources), style = MaterialTheme.typography.titleMedium)
        tip.sources.forEach { source ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Text(source.citation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
            }
        }
        OutlinedButton(onClick = onFavorite, modifier = Modifier.fillMaxWidth()) {
            Icon(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (favorite) AdviceR.string.advice_favorite_remove else AdviceR.string.advice_favorite_add))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DisabledAdvice(onEnable: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Close, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(AdviceR.string.advice_disabled_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(AdviceR.string.advice_disabled_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onEnable) { Text(stringResource(AdviceR.string.advice_enable)) }
    }
}