package com.ovigest.feature.advice.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.ovigest.core.advice.wiki.WikiArticleMeta
import com.ovigest.core.advice.wiki.WikiRepository
import com.ovigest.feature.advice.AdviceDirection
import com.ovigest.feature.advice.AdviceLanguageSelector
import com.ovigest.feature.advice.categoryColor
import com.ovigest.feature.advice.categoryIcon
import com.ovigest.feature.advice.categoryLabel
import com.ovigest.core.advice.R as AdviceR
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.feature.advice.R

/**
 * Écran du wiki pédagogique : accueil (sections + recherche), section (liste d'articles),
 * article (rendu Markdown + références croisées + sources). RTL via AdviceDirection.
 *
 * LOT INTEROP+ — les liens http/https ouvrent l'application native pertinente (YouTube,
 * Maps…) avec repli navigateur ; chaque article propose une recherche YouTube ciblée.
 */
@Composable
fun AdviceWikiScreen(
    viewModel: WikiViewModel = hiltViewModel(),
    onOpenArticle: (String) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val onLink: (String) -> Unit = { target ->
        if (target.startsWith("http://") || target.startsWith("https://")) {
            // LOT INTEROP+ — application native d'abord (YouTube, Maps…), repli navigateur.
            if (!ExternalApps.openUrl(context, target)) uriHandler.openUri(target)
        } else {
            WikiRepository.resolveLink(state.article?.meta?.id ?: "", target)?.let(onOpenArticle)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                when {
                    state.article != null -> onBack()
                    state.sectionId != null -> viewModel.selectSection(null)
                    else -> onBack()
                }
            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(AdviceR.string.advice_wiki_back)) }
            Text(
                stringResource(if (state.article != null) AdviceR.string.advice_wiki_title else AdviceR.string.advice_wiki_home),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
        }
        AdviceDirection(state.language) {
            AdviceLanguageSelector(
                selected = state.language,
                onSelect = viewModel::setLanguage,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        when {
            !state.available -> Text(
                stringResource(AdviceR.string.advice_wiki_unavailable),
                Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.article != null -> ArticleView(state, onLink, onOpenArticle)
            state.sectionId != null -> SectionView(state, onOpenArticle)
            else -> HomeView(state, viewModel, onLink, onOpenArticle)
        }
    }
}

@Composable
private fun ArticleView(state: WikiUiState, onLink: (String) -> Unit, onOpenArticle: (String) -> Unit) {
    val article = state.article ?: return
    val context = LocalContext.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(article.meta.title, style = MaterialTheme.typography.headlineSmall, color = categoryColor(article.meta.category))
            AssistChip(onClick = {}, label = { Text(stringResource(categoryLabel(article.meta.category)), color = categoryColor(article.meta.category)) })
        }
        item {
            // LOT INTEROP+ — recherche YouTube ciblée sur le sujet de l'article (app YouTube
            // si installée, sinon navigateur). Aucune vidéo n'est téléchargée par OVIGEST.
            val youtubeQuery = stringResource(R.string.advice_wiki_youtube_query, article.meta.title)
            AssistChip(
                onClick = {
                    if (!ExternalApps.openYouTubeSearch(context, youtubeQuery)) {
                        Toast.makeText(context, DesignR.string.interop_no_app, Toast.LENGTH_SHORT).show()
                    }
                },
                label = { Text(stringResource(R.string.advice_wiki_youtube)) },
            )
        }
        item { MarkdownContent(article.blocks, state.language, onLink) }
        if (state.related.isNotEmpty()) {
            item { Text(stringResource(AdviceR.string.advice_wiki_related_articles), style = MaterialTheme.typography.titleMedium) }
            items(state.related, key = { it.id }) { meta -> ArticleCard(meta) { onOpenArticle(meta.id) } }
        }
        if (article.meta.sources.isNotEmpty()) {
            item { Text(stringResource(AdviceR.string.advice_wiki_sources), style = MaterialTheme.typography.titleMedium) }
            items(article.meta.sources) { source ->
                ElevatedCard(Modifier.fillMaxWidth()) { Text(source.citation, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun SectionView(state: WikiUiState, onOpenArticle: (String) -> Unit) {
    val section = state.sections.firstOrNull { it.id == state.sectionId }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(section?.title ?: state.sectionId.orEmpty(), style = MaterialTheme.typography.headlineSmall) }
        items(state.sectionArticles, key = { it.id }) { meta -> ArticleCard(meta) { onOpenArticle(meta.id) } }
    }
}

@Composable
private fun HomeView(state: WikiUiState, viewModel: WikiViewModel, onLink: (String) -> Unit, onOpenArticle: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { MarkdownContent(state.homeIntro, state.language, onLink) }
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                label = { Text(stringResource(AdviceR.string.advice_wiki_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.query.isNotBlank()) {
            if (state.results.isEmpty()) {
                item { Text(stringResource(AdviceR.string.advice_wiki_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(state.results, key = { it.id }) { meta -> ArticleCard(meta) { onOpenArticle(meta.id) } }
        } else {
            item { Text(stringResource(AdviceR.string.advice_wiki_sections), style = MaterialTheme.typography.titleMedium) }
            items(state.sections, key = { it.id }) { section ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { viewModel.selectSection(section.id) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(categoryIcon(section.category), null, tint = categoryColor(section.category))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(section.title, style = MaterialTheme.typography.titleMedium)
                            Text(section.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleCard(meta: WikiArticleMeta, onClick: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(categoryIcon(meta.category), null, tint = categoryColor(meta.category))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(meta.title, style = MaterialTheme.typography.titleMedium)
                Text(meta.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}