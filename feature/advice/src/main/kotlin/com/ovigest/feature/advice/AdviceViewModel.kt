package com.ovigest.feature.advice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdviceManager
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.AdviceTip
import com.ovigest.core.advice.markdown.TextNormalizer
import com.ovigest.core.advice.wiki.WikiRepository
import com.ovigest.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

data class AdviceUiState(
    val modules: List<AdviceModule> = emptyList(),
    val module: AdviceModule? = null,
    val tips: List<AdviceTip> = emptyList(),
    val total: Int = 0,
    val query: String = "",
    val categories: Set<AdviceCategory> = emptySet(),
    val priorities: Set<AdvicePriority> = emptySet(),
    val favoritesOnly: Boolean = false,
    val sortByTheme: Boolean = false,
    val favorites: Set<String> = emptySet(),
    val detail: AdviceTip? = null,
    val enabled: Boolean = true,
    val loading: Boolean = true,
    val wikiAvailable: Boolean = false,
    val detailArticleId: String? = null,
    /** Langue de CONTENU résolue (fr/en/ar) — pilotée par la préférence Advice, pas par l'app. */
    val language: String = "fr",
)

/**
 * Le catalogue ET le détail suivent la langue de contenu persistée (AdviceManager.language).
 * Recherche tolérante (diacritiques/chiffres arabes via TextNormalizer, chemin rapide ASCII)
 * et favoris canonicalisés (alias de déduplication → représentant) via manager.favoriteIds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AdviceViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val manager: AdviceManager,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<AdviceRoute>()
    private val modules = manager.availableModules()

    private val selected = MutableStateFlow(AdviceModule.fromKey(route.moduleKey) ?: modules.firstOrNull())
    private val query = MutableStateFlow("")
    private val categories = MutableStateFlow<Set<AdviceCategory>>(emptySet())
    private val priorities = MutableStateFlow<Set<AdvicePriority>>(emptySet())
    private val favoritesOnly = MutableStateFlow(false)
    private val sortByTheme = MutableStateFlow(false)
    private val detail = MutableStateFlow<AdviceTip?>(null)
    private val detailArticleId = MutableStateFlow<String?>(null)
    private val wikiAvailable = MutableStateFlow(false)

    private val catalog = combine(selected, manager.language) { module, lang -> module to lang }
        .flatMapLatest { (module, lang) ->
            flow { emit(if (module == null) emptyList() else manager.catalog(module, lang)) }
        }

    val state: StateFlow<AdviceUiState> = combine(
        combine(selected, catalog, manager.favorites) { module, tips, favs ->
            val canonicalFavs = if (module == null) favs else manager.favoriteIds(module, null, favs)
            Triple(module, tips, canonicalFavs)
        },
        combine(query, categories, priorities) { q, c, p -> Triple(q, c, p) },
        combine(favoritesOnly, sortByTheme, manager.enabled) { f, s, e -> Triple(f, s, e) },
        combine(detail, detailArticleId, wikiAvailable) { d, a, w -> Triple(d, a, w) },
        manager.language,
    ) { (module, tips, favs), (q, cats, pris), (favOnly, byTheme, enabled), (openTip, articleId, wikiAvail), lang ->
        val foldedQuery = TextNormalizer.searchFold(q)
        fun matches(tip: AdviceTip): Boolean {
            if (q.isBlank()) return true
            if (tip.title.contains(q, true) || tip.body.contains(q, true) || tip.theme.contains(q, true)) return true
            return TextNormalizer.searchFold(tip.title).contains(foldedQuery) ||
                TextNormalizer.searchFold(tip.body).contains(foldedQuery) ||
                TextNormalizer.searchFold(tip.theme).contains(foldedQuery)
        }
        val filtered = tips.filter { tip ->
            matches(tip) &&
                (cats.isEmpty() || tip.category in cats) &&
                (pris.isEmpty() || tip.priority in pris) &&
                (!favOnly || tip.id in favs)
        }.let { list ->
            if (byTheme) list.sortedWith(compareBy({ it.theme }, { it.priority.ordinal }))
            else list.sortedWith(compareBy({ it.priority.ordinal }, { it.theme }))
        }
        AdviceUiState(
            modules = modules, module = module, tips = filtered, total = tips.size,
            query = q, categories = cats, priorities = pris, favoritesOnly = favOnly,
            sortByTheme = byTheme, favorites = favs, detail = openTip, detailArticleId = articleId,
            wikiAvailable = wikiAvail, enabled = enabled, loading = false,
            language = AdviceManager.normalizeLanguage(lang ?: Locale.getDefault().language),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdviceUiState(modules = modules))

    init {
        // Ouverture directe sur un conseil (depuis la carte contextuelle).
        route.tipId?.let { id ->
            viewModelScope.launch {
                val module = AdviceModule.fromKey(route.moduleKey) ?: selected.value ?: return@launch
                detail.value = manager.tipById(module, id)
                manager.markSeen(id)
            }
        }
        // Langue modifiée à chaud : le conseil ouvert est retraduit (même id), feuille conservée.
        viewModelScope.launch {
            manager.language.collect {
                val open = detail.value ?: return@collect
                detail.value = manager.tipById(open.module, open.id) ?: open
            }
        }
        // Disponibilité du wiki : résolution IO unique, puis mise en cache côté dépôt.
        viewModelScope.launch {
            wikiAvailable.value = withContext(Dispatchers.IO) { WikiRepository.isAvailable() }
        }
        // Lien conseil → article du wiki : réactif à la langue de CONTENU (même module + catégorie).
        viewModelScope.launch {
            combine(detail, manager.language) { tip, lang ->
                tip to AdviceManager.normalizeLanguage(lang ?: Locale.getDefault().language)
            }.collect { (tip, lang) ->
                detailArticleId.value = if (tip == null) null else withContext(Dispatchers.IO) {
                    WikiRepository.forContext(tip.module, tip.category, lang)?.id
                }
            }
        }
    }

    fun selectModule(module: AdviceModule) { selected.value = module }
    fun setQuery(value: String) { query.value = value }

    fun toggleCategory(category: AdviceCategory) {
        categories.update { if (category in it) it - category else it + category }
    }

    fun togglePriority(priority: AdvicePriority) {
        priorities.update { if (priority in it) it - priority else it + priority }
    }

    fun toggleFavoritesOnly() { favoritesOnly.update { !it } }
    fun toggleSort() { sortByTheme.update { !it } }

    fun openDetail(tip: AdviceTip) {
        detail.value = tip
        viewModelScope.launch { manager.markSeen(tip.id) }
    }

    fun closeDetail() { detail.value = null }
    fun toggleFavorite(id: String) { viewModelScope.launch { manager.toggleFavorite(id) } }
    fun setEnabled(enabled: Boolean) { viewModelScope.launch { settingsRepository.setAdviceEnabled(enabled) } }

    /** Langue de CONTENU uniquement (fr/en/ar) — la langue générale de l'app n'est pas touchée. */
    fun setLanguage(tag: String) { viewModelScope.launch { manager.setLanguage(tag) } }
}