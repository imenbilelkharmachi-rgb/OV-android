package com.ovigest.feature.taskassistant

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.domain.model.Hemisphere
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskRecurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Éditeur de récurrence conforme au contrat de domaine (core/domain) :
 * Daily, Weekly(Set<Int>), Monthly(day), EveryNMonths(months, anchorMonth, day),
 * Yearly(month, day), Seasonal(anchor, offsetDays, hemisphere), Once(epochDay).
 *
 * LOT ASSISTANT+ :
 *  - branché dans l'édition de plan ET de modèle (auparavant code mort) ;
 *  - les 8 ancres sont libellées correctement (anchorLabelRes) ;
 *  - hémisphère nord/sud préservé et éditable (saisons météorologiques) ;
 *  - fréquence "Tous les N mois" : aucune perte silencieuse d'un EveryNMonths synchronisé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurrenceEditor(
    value: TaskRecurrence,
    onChange: (TaskRecurrence) -> Unit,
) {
    var frequency by remember(value) { mutableStateOf(frequencyOf(value)) }
    var daysOfWeek by remember(value) { mutableStateOf((value as? TaskRecurrence.Weekly)?.days ?: setOf(1)) }
    var dayOfMonth by remember(value) { mutableIntStateOf(initialDayOfMonth(value)) }
    var anchorMonth by remember(value) { mutableIntStateOf(initialAnchorMonth(value)) }
    var nMonths by remember(value) { mutableIntStateOf(initialNMonths(value)) }
    var anchor by remember(value) { mutableStateOf(initialAnchor(value)) }
    var hemisphere by remember(value) { mutableStateOf((value as? TaskRecurrence.Seasonal)?.hemisphere ?: Hemisphere.NORTH) }
    var offsetDays by remember(value) { mutableIntStateOf(initialOffsetDays(value)) }
    var epochDay by remember(value) { mutableLongStateOf(initialEpochDay(value)) }

    fun emitNow() {
        val recurrence = when (frequency) {
            Frequency.ONCE -> TaskRecurrence.Once(epochDay)
            Frequency.DAILY -> TaskRecurrence.Daily
            Frequency.WEEKLY -> TaskRecurrence.Weekly(daysOfWeek.ifEmpty { setOf(1) })
            Frequency.MONTHLY -> TaskRecurrence.Monthly(dayOfMonth)
            Frequency.QUARTERLY -> TaskRecurrence.EveryNMonths(3, anchorMonth, dayOfMonth)
            Frequency.SEMIANNUAL -> TaskRecurrence.EveryNMonths(6, anchorMonth, dayOfMonth)
            Frequency.NMONTHS -> TaskRecurrence.EveryNMonths(nMonths.coerceIn(2, 12), anchorMonth, dayOfMonth)
            Frequency.YEARLY -> TaskRecurrence.Yearly(anchorMonth, dayOfMonth)
            Frequency.SEASONAL -> TaskRecurrence.Seasonal(anchor, offsetDays, hemisphere)
        }
        onChange(recurrence)
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Frequency.entries.forEach { f ->
                FilterChip(selected = frequency == f, onClick = { frequency = f; emitNow() }, label = { Text(stringResource(f.labelRes)) })
            }
        }

        when (frequency) {
            Frequency.ONCE -> {
                DatePickerField(
                    label = stringResource(R.string.ta_rec_date),
                    date = LocalDate.ofEpochDay(epochDay),
                    onDateSelected = { epochDay = it.toEpochDay(); emitNow() },
                )
            }

            Frequency.DAILY -> Unit

            Frequency.WEEKLY -> {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        FilterChip(
                            selected = d.value in daysOfWeek,
                            onClick = {
                                daysOfWeek = if (d.value in daysOfWeek) {
                                    if (daysOfWeek.size > 1) daysOfWeek - d.value else daysOfWeek
                                } else daysOfWeek + d.value
                                emitNow()
                            },
                            label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                        )
                    }
                }
            }

            Frequency.MONTHLY -> {
                Text(stringResource(R.string.ta_rec_day_of_month), style = MaterialTheme.typography.titleSmall)
                DayOfMonthGrid(selected = dayOfMonth, onSelect = { dayOfMonth = it; emitNow() })
            }

            Frequency.QUARTERLY, Frequency.SEMIANNUAL, Frequency.NMONTHS -> {
                if (frequency == Frequency.NMONTHS) {
                    Text(stringResource(R.string.ta_rec_months) + " : " + nMonths, style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = nMonths.toFloat(),
                        onValueChange = { nMonths = it.roundToInt().coerceIn(2, 12) },
                        onValueChangeFinished = { emitNow() },
                        valueRange = 2f..12f,
                        steps = 9,
                    )
                }
                MonthGrid(selected = anchorMonth, onSelect = { anchorMonth = it; emitNow() })
                Text(stringResource(R.string.ta_rec_day_of_month), style = MaterialTheme.typography.titleSmall)
                DayOfMonthGrid(selected = dayOfMonth, onSelect = { dayOfMonth = it; emitNow() })
            }

            Frequency.YEARLY -> {
                MonthGrid(selected = anchorMonth, onSelect = { anchorMonth = it; emitNow() })
                Text(stringResource(R.string.ta_rec_day_of_month), style = MaterialTheme.typography.titleSmall)
                DayOfMonthGrid(selected = dayOfMonth, onSelect = { dayOfMonth = it; emitNow() })
            }

            Frequency.SEASONAL -> {
                Text(stringResource(R.string.ta_rec_anchor), style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeasonAnchor.entries.forEach { a ->
                        FilterChip(selected = anchor == a, onClick = { anchor = a; emitNow() }, label = { Text(stringResource(anchorLabelRes(a))) })
                    }
                }
                if (anchor == SeasonAnchor.WINTER || anchor == SeasonAnchor.SPRING ||
                    anchor == SeasonAnchor.SUMMER || anchor == SeasonAnchor.AUTUMN
                ) {
                    Text(stringResource(R.string.ta_rec_hemisphere), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = hemisphere == Hemisphere.NORTH, onClick = { hemisphere = Hemisphere.NORTH; emitNow() }, label = { Text(stringResource(R.string.ta_hemisphere_north)) })
                        FilterChip(selected = hemisphere == Hemisphere.SOUTH, onClick = { hemisphere = Hemisphere.SOUTH; emitNow() }, label = { Text(stringResource(R.string.ta_hemisphere_south)) })
                    }
                }
                Text(stringResource(R.string.ta_rec_offset, offsetDays), style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = offsetDays.toFloat(),
                    onValueChange = { offsetDays = it.roundToInt() },
                    onValueChangeFinished = { emitNow() },
                    valueRange = -120f..120f,
                    steps = 239,
                )
            }
        }
    }
}

@Composable
private fun MonthGrid(selected: Int, onSelect: (Int) -> Unit) {
    Text(stringResource(R.string.ta_rec_month), style = MaterialTheme.typography.titleSmall)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Month.entries.forEach { m ->
            FilterChip(selected = selected == m.value, onClick = { onSelect(m.value) }, label = { Text(m.getDisplayName(TextStyle.SHORT, Locale.getDefault())) })
        }
    }
}

@Composable
private fun DayOfMonthGrid(selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..31).toList().chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { d ->
                    FilterChip(selected = selected == d, onClick = { onSelect(d) }, label = { Text(d.toString()) })
                }
            }
        }
    }
}

internal enum class Frequency(@StringRes val labelRes: Int) {
    ONCE(R.string.ta_freq_once),
    DAILY(R.string.ta_freq_daily),
    WEEKLY(R.string.ta_freq_weekly),
    MONTHLY(R.string.ta_freq_monthly),
    QUARTERLY(R.string.ta_freq_quarterly),
    SEMIANNUAL(R.string.ta_freq_semiannual),
    NMONTHS(R.string.ta_freq_nmonths),
    YEARLY(R.string.ta_freq_yearly),
    SEASONAL(R.string.ta_freq_seasonal),
}

private fun frequencyOf(r: TaskRecurrence): Frequency = when (r) {
    is TaskRecurrence.Once -> Frequency.ONCE
    TaskRecurrence.Daily -> Frequency.DAILY
    is TaskRecurrence.Weekly -> Frequency.WEEKLY
    is TaskRecurrence.Monthly -> Frequency.MONTHLY
    is TaskRecurrence.EveryNMonths -> when (r.months) {
        3 -> Frequency.QUARTERLY
        6 -> Frequency.SEMIANNUAL
        else -> Frequency.NMONTHS
    }
    is TaskRecurrence.Yearly -> Frequency.YEARLY
    is TaskRecurrence.Seasonal -> Frequency.SEASONAL
}

private fun initialDayOfMonth(r: TaskRecurrence): Int = when (r) {
    is TaskRecurrence.Monthly -> r.day
    is TaskRecurrence.EveryNMonths -> r.day
    is TaskRecurrence.Yearly -> r.day
    else -> 1
}

private fun initialAnchorMonth(r: TaskRecurrence): Int = when (r) {
    is TaskRecurrence.EveryNMonths -> r.anchorMonth
    is TaskRecurrence.Yearly -> r.month
    else -> 1
}

private fun initialNMonths(r: TaskRecurrence): Int =
    (r as? TaskRecurrence.EveryNMonths)?.months?.coerceIn(2, 12) ?: 3

private fun initialAnchor(r: TaskRecurrence): SeasonAnchor =
    (r as? TaskRecurrence.Seasonal)?.anchor ?: SeasonAnchor.LAMBING_START

private fun initialOffsetDays(r: TaskRecurrence): Int =
    (r as? TaskRecurrence.Seasonal)?.offsetDays ?: 0

private fun initialEpochDay(r: TaskRecurrence): Long =
    (r as? TaskRecurrence.Once)?.epochDay ?: LocalDate.now().toEpochDay()