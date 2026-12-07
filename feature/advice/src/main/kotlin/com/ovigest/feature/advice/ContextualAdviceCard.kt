package com.ovigest.feature.advice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ovigest.core.advice.AdviceManager
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdviceTip
import com.ovigest.core.advice.R as AdviceR
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class AdviceCardViewModel @Inject constructor(
    private val manager: AdviceManager,
) : ViewModel() {
    val enabled: StateFlow<Boolean> = manager.enabled

    /** Langue de contenu persistée ; null = langue système (résolue côté UI pour le RTL). */
    val language: StateFlow<String?> = manager.language

    val favorites: StateFlow<Set<String>> = manager.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    suspend fun load(module: AdviceModule, tags: Set<String>): AdviceTip? = manager.contextual(module, tags)

    /** Retraduction du MÊME conseil (id stable inter-langues) : le popup ne se ferme pas. */
    suspend fun byId(module: AdviceModule, id: String): AdviceTip? = manager.tipById(module, id)

    suspend fun next(module: AdviceModule, tags: Set<String>, afterId: String?): AdviceTip? =
        manager.rotate(module, tags, afterId)

    fun setLanguage(tag: String) { viewModelScope.launch { manager.setLanguage(tag) } }
    fun seen(id: String) { viewModelScope.launch { manager.markSeen(id) } }
    fun dismiss(id: String) { viewModelScope.launch { manager.dismissToday(id) } }
    fun favorite(id: String) { viewModelScope.launch { manager.toggleFavorite(id) } }
}

/**
 * Carte contextuelle automatique : s'affiche dans le module consulté uniquement si le
 * réglage est actif. Rotation « Suivant », masquage du jour, favori, ouverture du détail.
 *
 * LOT ADVICE+ — sélecteur fr/en/ar INTÉGRÉ (état déplié). Le changement de langue :
 * 1) persiste la préférence (DataStore advice_prefs, indépendante de la langue app) ;
 * 2) retraduit le conseil AFFICHÉ via son id stable — ni fermeture, ni rotation, ni perte
 *    de l'état déplié ;
 * 3) applique RTL/LTR au CONTENU via AdviceDirection (le reste de l'app ne bouge pas).
 * Centralisé ici : OvigestApp injecte cette carte dans TOUS les modules, aucune duplication.
 * CORRECTIF : le bouton « Suivant » utilise rememberCoroutineScope (plus de scope ad hoc).
 */
@Composable
fun ContextualAdviceCard(
    module: AdviceModule,
    tags: Set<String> = emptySet(),
    onOpen: (AdviceModule, String) -> Unit,
    viewModel: AdviceCardViewModel = hiltViewModel(),
) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val contentLang = AdviceManager.normalizeLanguage(language ?: Locale.getDefault().language)
    val scope = rememberCoroutineScope()

    var tip by remember(module) { mutableStateOf<AdviceTip?>(null) }
    var expanded by remember(module) { mutableStateOf(false) }
    var hidden by remember(module) { mutableStateOf(false) }

    // Chargement contextuel : module / signaux / activation (langue résolue par le manager).
    LaunchedEffect(module, tags, enabled) {
        if (enabled) {
            tip = viewModel.load(module, tags)
            hidden = false
            expanded = false
        } else {
            tip = null
        }
    }

    // Changement de langue À CHAUD : même conseil retraduit, popup conservé ouvert.
    LaunchedEffect(contentLang) {
        val current = tip
        if (enabled && current != null) {
            tip = viewModel.byId(module, current.id) ?: viewModel.load(module, tags)
        }
    }

    AnimatedVisibility(
        visible = enabled && tip != null && !hidden,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        tip?.let { current ->
            val color = categoryColor(current.category)
            ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Column(Modifier.background(color.copy(alpha = 0.06f))) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(categoryIcon(current.category), null, tint = color, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(AdviceR.string.advice_contextual_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = color,
                            )
                            AdviceDirection(contentLang) {
                                Column {
                                    Text(current.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        current.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (expanded) {
                                Spacer(Modifier.height(8.dp))
                                // Sélecteur de langue : dans la direction de l'app (jamais miroité).
                                AdviceLanguageSelector(
                                    selected = contentLang,
                                    onSelect = viewModel::setLanguage,
                                )
                                Spacer(Modifier.height(6.dp))
                                AdviceDirection(contentLang) {
                                    Text(
                                        text = stringResource(AdviceR.string.advice_sources) + " : " +
                                            current.sources.joinToString(" · ") { it.id.uppercase() },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = {
                            expanded = !expanded
                            if (expanded) viewModel.seen(current.id)
                        }) {
                            Icon(
                                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(AdviceR.string.advice_open),
                            )
                        }
                        IconButton(onClick = { viewModel.dismiss(current.id); hidden = true }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(AdviceR.string.advice_dismiss))
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.favorite(current.id) }) {
                            Icon(
                                if (current.id in favorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = stringResource(AdviceR.string.advice_favorite_add),
                                tint = if (current.id in favorites) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            scope.launch {
                                tip = viewModel.next(module, tags, current.id)
                                expanded = false
                            }
                        }) { Text(stringResource(AdviceR.string.advice_next)) }
                        TextButton(onClick = { viewModel.seen(current.id); onOpen(module, current.id) }) {
                            Text(stringResource(AdviceR.string.advice_open))
                        }
                    }
                }
            }
        }
    }
}