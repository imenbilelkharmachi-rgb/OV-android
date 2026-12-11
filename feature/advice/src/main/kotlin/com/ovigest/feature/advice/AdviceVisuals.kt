package com.ovigest.feature.advice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ovigest.core.designsystem.theme.LocalOvigestDarkTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.R as AdviceR
import com.ovigest.core.designsystem.R as DesignR

/** Identité visuelle par catégorie : teintes dérivées du sujet ovin, lisibles en clair et sombre. */
@Composable
fun categoryColor(category: AdviceCategory): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (category) {
        AdviceCategory.NUTRITION -> if (dark) Color(0xFF8BD48E) else Color(0xFF2E7D32)
        AdviceCategory.HEALTH -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
        AdviceCategory.REPRODUCTION -> if (dark) Color(0xFFF48FB1) else Color(0xFFAD1457)
        AdviceCategory.GENETICS -> if (dark) Color(0xFF9FA8DA) else Color(0xFF283593)
        AdviceCategory.GROWTH -> if (dark) Color(0xFFFFCC80) else Color(0xFFB26A00)
        AdviceCategory.MANAGEMENT -> if (dark) Color(0xFF80CBC4) else Color(0xFF00695C)
        AdviceCategory.WELFARE -> if (dark) Color(0xFF81D4FA) else Color(0xFF0277BD)
        AdviceCategory.ECONOMY -> if (dark) Color(0xFFFFE082) else Color(0xFF9A7D0A)
        AdviceCategory.DATA -> if (dark) Color(0xFFB0BEC5) else Color(0xFF455A64)
    }
}

fun categoryIcon(category: AdviceCategory): ImageVector = when (category) {
    AdviceCategory.NUTRITION -> Icons.Filled.ShoppingCart
    AdviceCategory.HEALTH -> Icons.Filled.Favorite
    AdviceCategory.REPRODUCTION -> Icons.Filled.Face
    AdviceCategory.GENETICS -> Icons.Filled.Build
    AdviceCategory.GROWTH -> Icons.Filled.KeyboardArrowUp
    AdviceCategory.MANAGEMENT -> Icons.Filled.Settings
    AdviceCategory.WELFARE -> Icons.Filled.Home
    AdviceCategory.ECONOMY -> Icons.Filled.Star
    AdviceCategory.DATA -> Icons.AutoMirrored.Filled.List
}

fun categoryLabel(category: AdviceCategory): Int = when (category) {
    AdviceCategory.NUTRITION -> AdviceR.string.advice_cat_nutrition
    AdviceCategory.HEALTH -> AdviceR.string.advice_cat_health
    AdviceCategory.REPRODUCTION -> AdviceR.string.advice_cat_reproduction
    AdviceCategory.GENETICS -> AdviceR.string.advice_cat_genetics
    AdviceCategory.GROWTH -> AdviceR.string.advice_cat_growth
    AdviceCategory.MANAGEMENT -> AdviceR.string.advice_cat_management
    AdviceCategory.WELFARE -> AdviceR.string.advice_cat_welfare
    AdviceCategory.ECONOMY -> AdviceR.string.advice_cat_economy
    AdviceCategory.DATA -> AdviceR.string.advice_cat_data
}

fun priorityLabel(priority: AdvicePriority): Int = when (priority) {
    AdvicePriority.ESSENTIAL -> AdviceR.string.advice_priority_essential
    AdvicePriority.RECOMMENDED -> AdviceR.string.advice_priority_recommended
    AdvicePriority.ADVANCED -> AdviceR.string.advice_priority_advanced
}

/** Libellés des modules : réutilisation des traductions existantes (lecture seule, aucune modification). */
fun moduleLabel(module: AdviceModule): Int = when (module) {
    AdviceModule.DASHBOARD -> DesignR.string.module_dashboard
    AdviceModule.FLOCK -> DesignR.string.module_flock
    AdviceModule.GENETICS -> DesignR.string.module_genetics
    AdviceModule.REPRODUCTION -> DesignR.string.module_reproduction
    AdviceModule.LAMBING -> DesignR.string.module_lambing
    AdviceModule.GROWTH -> DesignR.string.module_growth
    AdviceModule.HEALTH -> DesignR.string.module_health
    AdviceModule.NUTRITION -> DesignR.string.module_nutrition
    AdviceModule.PRODUCTION -> DesignR.string.module_production
    AdviceModule.INFRASTRUCTURE -> DesignR.string.module_infrastructure
    AdviceModule.ECONOMICS -> DesignR.string.module_economics
    AdviceModule.REPORTS -> DesignR.string.module_reports
    AdviceModule.SETTINGS -> DesignR.string.module_settings
    AdviceModule.BACKUP -> DesignR.string.module_backup
    AdviceModule.SYNC -> DesignR.string.module_sync
}

/**
 * LOT ADVICE+ — sélecteur de langue de CONTENU, CENTRALISÉ (popup contextuel + détail).
 * Les libellés sont les noms propres des langues (identiques dans toutes les locales,
 * réutilisation des ressources designsystem existantes — aucun fichier strings modifié).
 * Le sélecteur reste dans la direction de l'APP : seuls les textes du conseil sont miroités.
 */
@Composable
fun AdviceLanguageSelector(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "fr" to DesignR.string.language_french,
            "en" to DesignR.string.language_english,
            "ar" to DesignR.string.language_arabic,
        ).forEach { (tag, labelRes) ->
            FilterChip(
                selected = selected == tag,
                onClick = { onSelect(tag) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

/**
 * LOT ADVICE+ — direction du CONTENU du conseil, indépendante de la langue de l'app.
 * ar → RTL (miroir des alignements et de l'ordre des éléments), fr/en → LTR.
 * Le shaping arabe est natif (heuristique de paragraphe) ; ce provider garantit
 * l'alignement et la mise en page RTL même quand l'application reste en français.
 */
@Composable
fun AdviceDirection(language: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
        content = content,
    )
}