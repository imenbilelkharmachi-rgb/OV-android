package com.ovigest.feature.flock

import androidx.annotation.StringRes
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.zootech.AgeClass
import com.ovigest.feature.flock.R as FlockR
import java.time.LocalDate

/**
 * Composants spécifiques au cheptel.
 * Les composants génériques (InfoRow, SectionTitle, EmptyText, SelectorDialog,
 * ConfirmDialog, ErrorText, DatePickerField) vivent désormais dans core/designsystem
 * et sont partagés par tous les modules du LOT 1.
 *
 * LOT CHEPTEL+ : libellés d'âge et de classe d'âge partagés par la liste, la fiche
 * et le formulaire (source unique du module, chaînes flock_* fr/en/ar).
 */
@Composable
fun LifeStatusBadge(status: LifeStatus) {
    val (labelRes, color) = when (status) {
        LifeStatus.ALIVE -> R.string.status_alive to MaterialTheme.colorScheme.primary
        LifeStatus.SOLD -> R.string.status_sold to MaterialTheme.colorScheme.tertiary
        LifeStatus.DEAD -> R.string.status_dead to MaterialTheme.colorScheme.error
        LifeStatus.LOST -> R.string.status_lost to MaterialTheme.colorScheme.error
        LifeStatus.CULLED -> R.string.status_culled to MaterialTheme.colorScheme.secondary
    }
    AssistChip(onClick = {}, label = { Text(stringResource(labelRes), color = color) })
}

/** Libellé long d'une classe d'âge (sélecteurs, filtres). */
@StringRes
fun ageClassLabel(ageClass: AgeClass): Int = when (ageClass) {
    AgeClass.SUCKLING -> FlockR.string.flock_age_class_suckling
    AgeClass.WEANED -> FlockR.string.flock_age_class_weaned
    AgeClass.HOGGET -> FlockR.string.flock_age_class_hogget
    AgeClass.YEARLING -> FlockR.string.flock_age_class_yearling
    AgeClass.ADULT -> FlockR.string.flock_age_class_adult
    AgeClass.AGED -> FlockR.string.flock_age_class_aged
}

/** Libellé court d'une classe d'âge (cartes, puces). */
@StringRes
fun ageClassShortLabel(ageClass: AgeClass): Int = when (ageClass) {
    AgeClass.SUCKLING -> FlockR.string.flock_age_class_suckling_short
    AgeClass.WEANED -> FlockR.string.flock_age_class_weaned_short
    AgeClass.HOGGET -> FlockR.string.flock_age_class_hogget_short
    AgeClass.YEARLING -> FlockR.string.flock_age_class_yearling_short
    AgeClass.ADULT -> FlockR.string.flock_age_class_adult_short
    AgeClass.AGED -> FlockR.string.flock_age_class_aged_short
}

/** Âge localisé (« 2 a 3 m », « 4 mois », « 12 j ») ; naissance inconnue/future → libellé dédié. */
@Composable
fun ageLabel(birthDate: LocalDate?, today: LocalDate): String {
    val parts = FlockAnalytics.ageParts(birthDate, today)
        ?: return stringResource(FlockR.string.flock_age_unknown)
    return when {
        parts.years > 0 -> stringResource(FlockR.string.flock_age_years_months, parts.years, parts.months)
        parts.months > 0 -> stringResource(FlockR.string.flock_age_months, parts.months)
        else -> stringResource(FlockR.string.flock_age_days, parts.days)
    }
}