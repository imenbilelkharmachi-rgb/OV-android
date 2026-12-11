package com.ovigest.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * LOT PAYSAGE — fondation adaptative du design system (source UNIQUE, aucun doublon).
 *
 * Classes de largeur Material3 (window size classes) :
 *  - COMPACT  (< 600 dp)  : téléphone portrait → rendu historique STRICTEMENT inchangé ;
 *  - MEDIUM   (600–839 dp): téléphone paysage, petite tablette, fenêtre réduite ;
 *  - EXPANDED (≥ 840 dp)  : tablette, ChromeOS, grand écran paysage.
 *
 * L'information est calculée depuis la configuration de l'ACTIVITÉ (screenWidthDp) :
 * elle reflète la fenêtre réelle en multi-fenêtres / écran pliable (API 30+, minSdk 34)
 * et se recompose automatiquement à chaque rotation ou redimensionnement.
 */
enum class OvigestWidthClass { COMPACT, MEDIUM, EXPANDED }

/** Instantané de la fenêtre courante, fourni par [ProvideOvigestWindowInfo] (via OvigestTheme). */
data class OvigestWindowInfo(
    val width: Dp,
    val height: Dp,
    val orientation: Int,
) {
    val widthClass: OvigestWidthClass
        get() = when {
            width < 600.dp -> OvigestWidthClass.COMPACT
            width < 840.dp -> OvigestWidthClass.MEDIUM
            else -> OvigestWidthClass.EXPANDED
        }

    val isLandscape: Boolean
        get() = orientation == Configuration.ORIENTATION_LANDSCAPE
}

/**
 * Défaut = téléphone portrait compact : tout composant utilisé hors OvigestTheme
 * (aperçu, test) conserve exactement le rendu portrait historique.
 */
val LocalOvigestWindowInfo = staticCompositionLocalOf {
    OvigestWindowInfo(width = 360.dp, height = 800.dp, orientation = Configuration.ORIENTATION_PORTRAIT)
}

/**
 * Fournit [LocalOvigestWindowInfo]. Appelé UNE seule fois par OvigestTheme :
 * toutes les features en bénéficient sans code supplémentaire.
 * remember() indexé sur les VALEURS (et non sur l'instance Configuration, mutable).
 */
@Composable
fun ProvideOvigestWindowInfo(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val widthDp = configuration.screenWidthDp
    val heightDp = configuration.screenHeightDp
    val orientation = configuration.orientation
    val info = remember(widthDp, heightDp, orientation) {
        OvigestWindowInfo(width = widthDp.dp, height = heightDp.dp, orientation = orientation)
    }
    CompositionLocalProvider(LocalOvigestWindowInfo provides info, content = content)
}

/**
 * Gabarits de largeur de contenu (pattern « site web responsive ») :
 *  - [Reading] : colonnes de lecture/formulaires — jamais étirées au-delà de 840 dp ;
 *  - [Wide]    : écrans à grilles multi-colonnes (cheptel, modules, réglages) ;
 *  - [Full]    : contenu qui doit occuper toute la largeur (aperçu PDF pleine page).
 */
object OvigestContentWidth {
    val Reading: Dp = 840.dp
    val Wide: Dp = 1240.dp
    val Full: Dp = Dp.Infinity
}

/**
 * Conteneur adaptatif CENTRÉ : limite la largeur du contenu au gabarit demandé puis
 * le centre horizontalement (comme un conteneur max-width de site web responsive).
 *
 * Sur fenêtre COMPACT (téléphone portrait), le gabarit est toujours supérieur à la
 * largeur disponible : widthIn est sans effet → rendu portrait STRICTEMENT identique,
 * aucun décalage, aucune régression. En paysage / grand écran, le contenu n'est plus
 * étiré : il reste lisible, centré, et les grilles internes (LazyVerticalGrid Adaptive)
 * utilisent la largeur du gabarit pour passer en 2–3 colonnes.
 */
@Composable
fun AdaptiveContentContainer(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) {
            content()
        }
    }
}