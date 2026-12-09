package com.ovigest.feature.advice.wiki

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.advice.AdviceManager
import com.ovigest.core.advice.markdown.MdBlock
import com.ovigest.core.advice.wiki.WikiArticle
import com.ovigest.core.advice.wiki.WikiArticleMeta
import com.ovigest.core.advice.wiki.WikiRepository
import com.ovigest.core.advice.wiki.WikiSection
import com.ovigest.feature.advice.AdviceWikiRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

data class WikiUiState(
    val available: Boolean = false,
    val language: String = "fr",
    val sections: List<WikiSection> = emptyList(),
    val homeIntro: List<MdBlock> = emptyList(),
    val article: WikiArticle? = null,
    val sectionId: String? = null,
    val sectionArticles: List<WikiArticleMeta> = emptyList(),
    val query: String = "",
    val results: List<WikiArticleMeta> = emptyList(),
    val related: List<WikiArticleMeta> = emptyList(),
    val loading: Boolean = true,
)

/**
 * ViewModel du wiki : langue de CONTENU partagée avec les conseils (AdviceManager),
 * navigation accueil → section (état interne) → article (route). Lectures hors thread principal.
 * Les ressources Markdown étant livrées, [WikiUiState.available] = true ; si le manifeste
 * est absent (build allégé), l'écran affiche un message sans jamais lever d'exception.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WikiViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val manager: AdviceManager,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<AdviceWikiRoute>()
    private val selectedSection = MutableStateFlow<String?>(null)
    private val query = MutableStateFlow("")

    private val language = manager.language.map {
        AdviceManager.normalizeLanguage(it ?: Locale.getDefault().language)
    }

    val state: StateFlow<WikiUiState> =
        combine(language, selectedSection, query) { lang, sec, q -> Triple(lang, sec, q) }
            .flatMapLatest { (lang, sec, q) -> flow { emit(buildState(lang, sec, q)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WikiUiState())

    private suspend fun buildState(lang: String, sec: String?, q: String): WikiUiState = withContext(Dispatchers.IO) {
        if (!WikiRepository.isAvailable()) {
            return@withContext WikiUiState(available = false, language = lang, loading = false)
        }
        val article = route.articleId?.let { WikiRepository.article(it, lang) }
        WikiUiState(
            available = true,
            language = lang,
            sections = WikiRepository.sections(lang),
            homeIntro = WikiRepository.homeIntro(lang),
            article = article,
            sectionId = sec,
            sectionArticles = sec?.let { WikiRepository.articlesInSection(it, lang) } ?: emptyList(),
            query = q,
            results = if (q.isBlank()) emptyList() else WikiRepository.search(lang, q),
            related = article?.let { WikiRepository.related(it.meta, lang) } ?: emptyList(),
            loading = false,
        )
    }

    fun setLanguage(tag: String) { viewModelScope.launch { manager.setLanguage(tag) } }
    fun selectSection(id: String?) { selectedSection.value = id }
    fun setQuery(value: String) { query.value = value }
}