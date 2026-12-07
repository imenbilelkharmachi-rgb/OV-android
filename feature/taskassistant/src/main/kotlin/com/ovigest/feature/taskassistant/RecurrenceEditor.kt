package com.ovigest.feature.taskassistant

// CORRECTIF COMPILATION — import manquant : @StringRes est utilisé par l'enum Frequency
// (labelRes) et par anchorLabelRes(). Sans cet import : « Unresolved reference 'StringRes' ».
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskRecurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * Éditeur de récurrence conforme au contrat de domaine (core/domain) :
 * Daily, Weekly(Set<Int>), Monthly(day), EveryNMonths(months, anchorMonth, day),
 * Yearly(month, day), Seasonal(anchor, offsetDays), Once(epochDay).
 *
 * Les fréquences « trimestrielle » et « semestrielle » de l'UI sont portées par
 * EveryNMonths(3, …) et EveryNMonths(6, …) — les classes Quarterly/Semiannual
 * n'existent pas dans le modèle et provoquaient un échec de compilation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurrenceEditor(
    value: TaskRecurrence,
    onChange: (TaskRecurrence) -> Unit,
) {
    var frequency by remember(value) { mutableStateOf(frequencyOf(value)) }
    var daysOfWeek by remember(value) {
        mutableStateOf((value as? TaskRecurrence.Weekly)?.days ?: setOf(1))
    }
    var dayOfMonth by remember(value) { mutableIntStateOf(initialDayOfMonth(value)) }
    var anchorMonth by remember(value) { mutableIntStateOf(initialAnchorMonth(value)) }
    var anchor by remember(value) { mutableStateOf(initialAnchor(value)) }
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
            Frequency.YEARLY -> TaskRecurrence.Yearly(anchorMonth, dayOfMonth)
            Frequency.SEASONAL -> TaskRecurrence.Seasonal(anchor, offsetDays)
        }
        onChange(recurrence)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Choix de la fréquence ----
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Frequency.entries.forEach { f ->
                FilterChip(
                    selected = frequency == f,
                    onClick = { frequency = f; emitNow() },
                    label = { Text(stringResource(f.labelRes)) },
                )
            }
        }

        when (frequency) {
            Frequency.ONCE -> {
                var showPicker by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { showPicker = true }) {
                    Text(
                        LocalDate.ofEpochDay(epochDay).format(
                            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                                .withLocale(Locale.getDefault()),
                        ),
                    )
                }
                if (showPicker) {
                    val pickerState = rememberDatePickerState(
                        initialSelectedDateMillis = epochDay * MILLIS_PER_DAY,
                    )
                    DatePickerDialog(
                        onDismissRequest = { showPicker = false },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pickerState.selectedDateMillis?.let {
                                        epochDay = it / MILLIS_PER_DAY
                                        emitNow()
                                    }
                                    showPicker = false
                                },
                            ) { Text(stringResource(android.R.string.ok)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showPicker = false }) {
                                Text(stringResource(android.R.string.cancel))
                            }
                        },
                    ) { DatePicker(state = pickerState) }
                }
            }

            Frequency.DAILY -> Unit

            Frequency.WEEKLY -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DayOfWeek.entries.forEach { d ->
                        FilterChip(
                            selected = d.value in daysOfWeek,
                            onClick = {
                                daysOfWeek = if (d.value in daysOfWeek) {
                                    if (daysOfWeek.size > 1) daysOfWeek - d.value else daysOfWeek
                                } else {
                                    daysOfWeek + d.value
                                }
                                emitNow()
                            },
                            label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                        )
                    }
                }
            }

            Frequency.MONTHLY, Frequency.QUARTERLY, Frequency.SEMIANNUAL -> {
                Text(stringResource(R.string.ta_rec_day_of_month), style = MaterialTheme.typography.titleSmall)
                DayOfMonthGrid(selected = dayOfMonth, onSelect = { dayOfMonth = it; emitNow() })
            }

            Frequency.YEARLY -> {
                Text(stringResource(R.string.ta_rec_month), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Month.entries.forEach { m ->
                        FilterChip(
                            selected = anchorMonth == m.value,
                            onClick = { anchorMonth = m.value; emitNow() },
                            label = { Text(m.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                        )
                    }
                }
                Text(stringResource(R.string.ta_rec_day_of_month), style = MaterialTheme.typography.titleSmall)
                DayOfMonthGrid(selected = dayOfMonth, onSelect = { dayOfMonth = it; emitNow() })
            }

            Frequency.SEASONAL -> {
                Text(stringResource(R.string.ta_rec_anchor), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SeasonAnchor.entries.forEach { a ->
                        FilterChip(
                            selected = anchor == a,
                            onClick = { anchor = a; emitNow() },
                            label = { Text(stringResource(anchorLabelRes(a))) },
                        )
                    }
                }
                Text(
                    stringResource(R.string.ta_rec_offset, offsetDays),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = offsetDays.toFloat(),
                    onValueChange = { offsetDays = it.toInt() },
                    onValueChangeFinished = { emitNow() },
                    valueRange = -120f..120f,
                    steps = 239,
                )
            }
        }
    }
}

/** Grille des jours du mois (1..31), 7 par ligne. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayOfMonthGrid(selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..31).toList().chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { d ->
                    FilterChip(
                        selected = selected == d,
                        onClick = { onSelect(d) },
                        label = { Text(d.toString()) },
                    )
                }
            }
        }
    }
}

// ==================== Fréquences UI → modèle de domaine ====================

internal enum class Frequency(@StringRes val labelRes: Int) {
    ONCE(R.string.ta_freq_once),
    DAILY(R.string.ta_freq_daily),
    WEEKLY(R.string.ta_freq_weekly),
    MONTHLY(R.string.ta_freq_monthly),
    QUARTERLY(R.string.ta_freq_quarterly),
    SEMIANNUAL(R.string.ta_freq_semiannual),
    YEARLY(R.string.ta_freq_yearly),
    SEASONAL(R.string.ta_freq_seasonal),
}

private fun frequencyOf(r: TaskRecurrence): Frequency = when (r) {
    is TaskRecurrence.Once -> Frequency.ONCE
    TaskRecurrence.Daily -> Frequency.DAILY
    is TaskRecurrence.Weekly -> Frequency.WEEKLY
    is TaskRecurrence.Monthly -> Frequency.MONTHLY
    is TaskRecurrence.EveryNMonths -> when {
        r.months == 3 -> Frequency.QUARTERLY
        r.months == 6 -> Frequency.SEMIANNUAL
        else -> Frequency.MONTHLY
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

private fun initialAnchor(r: TaskRecurrence): SeasonAnchor =
    (r as? TaskRecurrence.Seasonal)?.anchor ?: SeasonAnchor.LAMBING_START

private fun initialOffsetDays(r: TaskRecurrence): Int =
    (r as? TaskRecurrence.Seasonal)?.offsetDays ?: 0

private fun initialEpochDay(r: TaskRecurrence): Long =
    (r as? TaskRecurrence.Once)?.epochDay ?: LocalDate.now().toEpochDay()

@StringRes
private fun anchorLabelRes(anchor: SeasonAnchor): Int = when (anchor) {
    SeasonAnchor.LAMBING_START -> R.string.ta_anchor_lambing_start
    else -> R.string.ta_anchor_lambing_start
}

private const val MILLIS_PER_DAY = 86_400_000L