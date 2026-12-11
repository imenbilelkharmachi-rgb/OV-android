package com.ovigest.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.ovigest.core.designsystem.theme.LocalOvigestDarkTheme
import androidx.compose.ui.graphics.vector.ImageVector
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.InsightDomain
import com.ovigest.core.zootech.InsightSeverity

/** Palette OVIGEST (vert, ambre, terre) + teintes séparables ; variantes sombres systématiques. */

@Composable
fun sexColor(sex: Sex): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (sex) {
        Sex.FEMALE -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
        Sex.MALE -> Color(if (dark) 0xFFFFB95C else 0xFFB26A00)
        Sex.UNKNOWN -> Color(if (dark) 0xFFB0BEC5 else 0xFF607D8B)
    }
}

@Composable
fun statusColor(status: LifeStatus): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (status) {
        LifeStatus.ALIVE -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
        LifeStatus.SOLD -> Color(if (dark) 0xFFFFB95C else 0xFFB26A00)
        LifeStatus.DEAD -> Color(if (dark) 0xFFFF8A80 else 0xFFC62828)
        LifeStatus.LOST -> Color(if (dark) 0xFF81D4FA else 0xFF0277BD)
        LifeStatus.CULLED -> Color(if (dark) 0xFFD7CCC8 else 0xFF6D4C41)
    }
}

@Composable
fun categoryChartColor(category: AnimalCategory): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (category) {
        AnimalCategory.BREEDING_EWE -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
        AnimalCategory.RAM -> Color(if (dark) 0xFFFFB95C else 0xFFB26A00)
        AnimalCategory.EWE_LAMB -> Color(if (dark) 0xFFA5D6A7 else 0xFF66BB6A)
        AnimalCategory.RAM_LAMB -> Color(if (dark) 0xFFFFCC80 else 0xFFE65100)
        AnimalCategory.LAMB -> Color(if (dark) 0xFF80CBC4 else 0xFF00695C)
        AnimalCategory.GROWING -> Color(if (dark) 0xFF81D4FA else 0xFF0277BD)
        AnimalCategory.FATTENING -> Color(if (dark) 0xFF9FA8DA else 0xFF283593)
    }
}

@Composable
fun ageChartColor(ageClass: AgeClass?): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (ageClass) {
        AgeClass.SUCKLING -> Color(if (dark) 0xFFA5D6A7 else 0xFF66BB6A)
        AgeClass.WEANED -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
        AgeClass.HOGGET -> Color(if (dark) 0xFF80CBC4 else 0xFF00695C)
        AgeClass.YEARLING -> Color(if (dark) 0xFF81D4FA else 0xFF0277BD)
        AgeClass.ADULT -> Color(if (dark) 0xFFFFB95C else 0xFFB26A00)
        AgeClass.AGED -> Color(if (dark) 0xFFD7CCC8 else 0xFF6D4C41)
        null -> Color(if (dark) 0xFFB0BEC5 else 0xFF90A4AE)
    }
}

private val BreedPaletteLight = listOf(0xFF2E7D32, 0xFFB26A00, 0xFF00695C, 0xFF0277BD, 0xFF283593, 0xFFAD1457, 0xFF6D4C41, 0xFF9A7D0A)
private val BreedPaletteDark = listOf(0xFF9CD49B, 0xFFFFB95C, 0xFF80CBC4, 0xFF81D4FA, 0xFF9FA8DA, 0xFFF48FB1, 0xFFD7CCC8, 0xFFFFE082)

@Composable
fun breedChartColor(index: Int): Color {
    val palette = if (LocalOvigestDarkTheme.current) BreedPaletteDark else BreedPaletteLight
    return Color(palette[index.mod(palette.size)])
}

@Composable
fun domainColor(domain: DashboardDomain): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (domain) {
        DashboardDomain.PILOT -> Color(if (dark) 0xFF9FA8DA else 0xFF283593)
        DashboardDomain.FLOCK -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
        DashboardDomain.REPRODUCTION -> Color(if (dark) 0xFFF48FB1 else 0xFFAD1457)
        DashboardDomain.HEALTH -> Color(if (dark) 0xFFFF8A80 else 0xFFC62828)
        DashboardDomain.GROWTH -> Color(if (dark) 0xFF81D4FA else 0xFF0277BD)
        DashboardDomain.NUTRITION -> Color(if (dark) 0xFF80CBC4 else 0xFF00695C)
        DashboardDomain.ECONOMICS -> Color(if (dark) 0xFFFFE082 else 0xFF9A7D0A)
    }
}

/** LOT 3 — couleurs sémantiques de sévérité (rouge / ambre / bleu / vert). */
@Composable
fun severityColor(severity: InsightSeverity): Color {
    val dark = LocalOvigestDarkTheme.current
    return when (severity) {
        InsightSeverity.CRITICAL -> Color(if (dark) 0xFFFF8A80 else 0xFFC62828)
        InsightSeverity.WARNING -> Color(if (dark) 0xFFFFB95C else 0xFFB26A00)
        InsightSeverity.INFO -> Color(if (dark) 0xFF81D4FA else 0xFF0277BD)
        InsightSeverity.OPPORTUNITY -> Color(if (dark) 0xFF9CD49B else 0xFF2E7D32)
    }
}

fun insightIcon(domain: InsightDomain): ImageVector = when (domain) {
    InsightDomain.HEALTH -> Icons.Filled.Favorite
    InsightDomain.REPRODUCTION -> Icons.Filled.Face
    InsightDomain.NUTRITION -> Icons.Filled.ShoppingCart
    InsightDomain.GROWTH -> Icons.Filled.KeyboardArrowUp
    InsightDomain.ECONOMICS -> Icons.Filled.Star
    InsightDomain.DATA -> Icons.AutoMirrored.Filled.List
}

fun ageClassLabel(ageClass: AgeClass): Int = when (ageClass) {
    AgeClass.SUCKLING -> R.string.dashboard_age_suckling
    AgeClass.WEANED -> R.string.dashboard_age_weaned
    AgeClass.HOGGET -> R.string.dashboard_age_hogget
    AgeClass.YEARLING -> R.string.dashboard_age_yearling
    AgeClass.ADULT -> R.string.dashboard_age_adult
    AgeClass.AGED -> R.string.dashboard_age_aged
}

fun ageClassShortLabel(ageClass: AgeClass): Int = when (ageClass) {
    AgeClass.SUCKLING -> R.string.dashboard_age_suckling_short
    AgeClass.WEANED -> R.string.dashboard_age_weaned_short
    AgeClass.HOGGET -> R.string.dashboard_age_hogget_short
    AgeClass.YEARLING -> R.string.dashboard_age_yearling_short
    AgeClass.ADULT -> R.string.dashboard_age_adult_short
    AgeClass.AGED -> R.string.dashboard_age_aged_short
}