package com.ovigest.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.component.ProvideOvigestWindowInfo

/** Espacements normalisés du design system. */
data class OvigestSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
)

val LocalOvigestSpacing = staticCompositionLocalOf { OvigestSpacing() }

/**
 * Mode sombre EFFECTIF de l'application (clair/sombre/automatique résolu par l'app
 * depuis les préférences utilisateur). Source de vérité UNIQUE pour les palettes
 * locales (graphiques, badges…) : elles suivent le thème choisi dans Réglages,
 * pas seulement le mode système. Défaut false = rendu clair historique hors thème.
 */
val LocalOvigestDarkTheme = staticCompositionLocalOf { false }

/** Accès ergonomique : OvigestDesignSystem.spacing.md */
object OvigestDesignSystem {
    val spacing: OvigestSpacing
        @Composable @ReadOnlyComposable get() = LocalOvigestSpacing.current
}

private val LightColors = lightColorScheme(
    primary = GreenPrimary,
    onPrimary = GreenOnPrimary,
    primaryContainer = GreenContainer,
    onPrimaryContainer = GreenOnContainer,
    secondary = EarthSecondary,
    onSecondary = EarthOnSecondary,
    secondaryContainer = EarthContainer,
    onSecondaryContainer = EarthOnContainer,
    tertiary = AmberTertiary,
    onTertiary = AmberOnTertiary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberOnContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightBackground,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = ErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

private val DarkColors = darkColorScheme(
    primary = GreenPrimaryDark,
    onPrimary = GreenOnPrimaryDark,
    primaryContainer = GreenContainerDark,
    onPrimaryContainer = GreenOnContainerDark,
    secondary = EarthSecondaryDark,
    onSecondary = EarthOnSecondaryDark,
    secondaryContainer = EarthContainerDark,
    onSecondaryContainer = EarthOnContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = AmberOnTertiaryDark,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkBackground,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = ErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

/**
 * Contraste élevé CLAIR (réglage utilisateur, lecture en plein soleil) :
 * surfaces blanches pures, encres quasi noires, primaire/secondaire/tertiaire
 * assombris, contours renforcés. Dérivé de LightColors : les conteneurs et le
 * reste de la palette restent identitaires (aucune autre couleur modifiée).
 */
private val HighContrastLightColors = LightColors.copy(
    primary = Color(0xFF1B5E20),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF4E342E),
    tertiary = Color(0xFF7A4A00),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0E120E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E120E),
    surfaceVariant = Color(0xFFE9EFE6),
    onSurfaceVariant = Color(0xFF232A23),
    outline = Color(0xFF3F463E),
    error = Color(0xFF8C0009),
)

/**
 * Contraste élevé SOMBRE : fond noir pur, texte quasi blanc, primaire éclairci,
 * contours plus clairs. Dérivé de DarkColors (conteneurs identitaires conservés).
 */
private val HighContrastDarkColors = DarkColors.copy(
    primary = Color(0xFFC4F2C0),
    onPrimary = Color(0xFF00220A),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF1F4EC),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF1F4EC),
    surfaceVariant = Color(0xFF20271F),
    onSurfaceVariant = Color(0xFFE3E9DC),
    outline = Color(0xFFB7BFB1),
    error = Color(0xFFFFCDD2),
)

/**
 * Thème OVIGEST PRO.
 * @param dynamicColor couleur dynamique Material You (désactivée par défaut :
 * identité visuelle stable et contrastes maîtrisés en extérieur).
 * @param highContrast contraste élevé (réglage Réglages, persisté) : applique les
 * schémas HighContrast* à TOUTE l'application. Les couleurs dynamiques, si activées,
 * restent prioritaires (choix explicite Material You de l'utilisateur).
 *
 * Paramètre ADDITIF avec défaut false : tout appelant existant conserve un rendu
 * strictement identique (aucune régression).
 */
@Composable
fun OvigestTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    highContrast: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        highContrast && darkTheme -> HighContrastDarkColors
        highContrast -> HighContrastLightColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(
        LocalOvigestSpacing provides OvigestSpacing(),
        LocalOvigestDarkTheme provides darkTheme,
    ) {
        ProvideOvigestWindowInfo {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = OvigestTypography,
                shapes = OvigestShapes,
                content = content,
            )
        }
    }
}