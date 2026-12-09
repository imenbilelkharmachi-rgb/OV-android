package com.ovigest.feature.advice

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.ovigest.feature.advice.wiki.AdviceWikiScreen
import kotlinx.serialization.Serializable

/** Route type-safe du module Conseils scientifiques (ouverture directe sur un module ou un conseil). */
@Serializable
data class AdviceRoute(val moduleKey: String? = null, val tipId: String? = null)

/**
 * Route du wiki pédagogique : accueil (articleId = null) ou article précis.
 * Les identifiants d'articles sont neutres (communs fr/ar/en) : la navigation survit
 * au changement de langue de contenu.
 */
@Serializable
data class AdviceWikiRoute(val articleId: String? = null)

fun NavGraphBuilder.adviceScreen(onOpenWiki: (String?) -> Unit = {}) {
    composable<AdviceRoute> { AdviceScreen(onOpenWiki = onOpenWiki) }
}

fun NavGraphBuilder.adviceWikiScreen(onOpenArticle: (String) -> Unit, onBack: () -> Unit) {
    composable<AdviceWikiRoute> { AdviceWikiScreen(onOpenArticle = onOpenArticle, onBack = onBack) }
}
