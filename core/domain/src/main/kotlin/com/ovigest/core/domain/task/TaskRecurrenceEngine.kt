package com.ovigest.core.domain.task

import com.ovigest.core.domain.model.Hemisphere
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskRecurrence
import java.time.LocalDate
import java.time.YearMonth
import java.time.chrono.HijrahChronology
import java.time.chrono.HijrahEra

/**
 * Moteur PUR de matérialisation des échéances (testable JVM, aucune dépendance Android).
 *
 * Saisonnalité exhaustive :
 *  - saisons météorologiques nord ET sud (hiver à cheval sur l'année, décalage de 6 mois) ;
 *  - ancres zootechniques réelles (début/fin de lutte, début des agnelages) ;
 *  - Aïd al-Adha (10 Dhu al-Hijja, calendrier hégirien — estimation ±1 jour, deux Aïd/an gérés) ;
 *  - jours clampés (31 → fin de mois, 29/02 → 28/02) ;
 *  - décalage ±120 jours autour de l'ancre.
 *
 * Honnêteté : une ancre null ne produit AUCUNE occurrence (jamais de date inventée).
 */
object TaskRecurrenceEngine {

    const val MAX_OFFSET_DAYS = 120

    /** Gestation ovine moyenne retenue pour estimer le début des agnelages depuis la lutte. */
    const val GESTATION_DAYS = 150L

    fun occurrences(
        recurrence: TaskRecurrence,
        from: LocalDate,
        to: LocalDate,
        anchors: TaskAnchorContext,
    ): List<LocalDate> {
        if (to.isBefore(from)) return emptyList()
        val result = when (recurrence) {
            TaskRecurrence.Daily -> eachDay(from, to)

            is TaskRecurrence.Weekly -> {
                val days = recurrence.days.filter { it in 1..7 }.toSet()
                if (days.isEmpty()) emptyList()
                else eachDay(from, to).filter { it.dayOfWeek.value in days }
            }

            is TaskRecurrence.Monthly ->
                months(from, to).mapNotNull { clampDay(it, recurrence.day) }.filter { it in from..to }

            is TaskRecurrence.EveryNMonths -> {
                val n = recurrence.months.coerceIn(1, 12)
                val anchor = recurrence.anchorMonth.coerceIn(1, 12)
                months(from.minusMonths(n.toLong()), to)
                    .filter { Math.floorMod(it.monthValue - anchor, n) == 0 }
                    .mapNotNull { clampDay(it, recurrence.day) }
                    .filter { it in from..to }
            }

            is TaskRecurrence.Yearly ->
                (from.year - 1..to.year + 1).mapNotNull { year ->
                    clampDay(YearMonth.of(year, recurrence.month.coerceIn(1, 12)), recurrence.day)
                }.filter { it in from..to }

            is TaskRecurrence.Seasonal -> seasonal(recurrence, from, to, anchors)

            is TaskRecurrence.Once ->
                runCatching { LocalDate.ofEpochDay(recurrence.epochDay) }.getOrNull()
                    ?.takeIf { it in from..to }?.let { listOf(it) } ?: emptyList()
        }
        return result.distinct().sorted()
    }

    /** Prochaine échéance STRICTEMENT après [date] (horizon de recherche : 400 jours). */
    fun nextAfter(recurrence: TaskRecurrence, date: LocalDate, anchors: TaskAnchorContext): LocalDate? =
        occurrences(recurrence, date.plusDays(1), date.plusDays(400), anchors).firstOrNull()

    /**
     * Résout les ancres zootechniques depuis les campagnes réelles.
     * Le début des agnelages est ESTIMÉ (lutte + 150 j) et marqué comme tel.
     */
    fun anchorsFrom(
        today: LocalDate,
        campaigns: List<com.ovigest.core.domain.model.TaskCampaignRef>,
    ): TaskAnchorContext {
        val relevant = campaigns
            .filter { it.end == null || !it.end.isBefore(today.minusDays(120)) }
            .sortedBy { it.start }
        val next = relevant.firstOrNull { !it.start.isBefore(today.minusDays(120)) }
        return TaskAnchorContext(
            matingStart = next?.start,
            matingEnd = next?.end,
            lambingStart = next?.start?.plusDays(GESTATION_DAYS),
            lambingEstimated = next != null,
        )
    }

    private fun eachDay(from: LocalDate, to: LocalDate): List<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()

    private fun months(from: LocalDate, to: LocalDate): List<YearMonth> {
        val start = YearMonth.from(from)
        val end = YearMonth.from(to)
        if (end.isBefore(start)) return emptyList()
        return generateSequence(start) { it.plusMonths(1) }.takeWhile { !it.isAfter(end) }.toList()
    }

    private fun clampDay(month: YearMonth, day: Int): LocalDate =
        month.atDay(day.coerceIn(1, month.lengthOfMonth()))

    private fun seasonal(
        recurrence: TaskRecurrence.Seasonal,
        from: LocalDate,
        to: LocalDate,
        anchors: TaskAnchorContext,
    ): List<LocalDate> {
        val offset = recurrence.offsetDays.coerceIn(-MAX_OFFSET_DAYS, MAX_OFFSET_DAYS).toLong()
        val years = from.year - 1..to.year + 1
        val candidates: List<LocalDate> = when (recurrence.anchor) {
            SeasonAnchor.WINTER, SeasonAnchor.SPRING, SeasonAnchor.SUMMER, SeasonAnchor.AUTUMN ->
                years.map { meteorologicalStart(recurrence.anchor, it, recurrence.hemisphere) }
            SeasonAnchor.MATING_START -> listOfNotNull(anchors.matingStart)
            SeasonAnchor.MATING_END -> listOfNotNull(anchors.matingEnd)
            SeasonAnchor.LAMBING_START -> listOfNotNull(anchors.lambingStart)
            SeasonAnchor.EID_AL_ADHA -> years.flatMap { eidDates(it) }
        }
        return candidates.map { it.plusDays(offset) }.filter { it in from..to }
    }

    /**
     * Début météorologique : printemps 1er mars, été 1er juin, automne 1er sept., hiver 1er déc.
     * Hémisphère sud : décalage de 6 mois (printemps 1er sept., été 1er déc., automne 1er mars,
     * hiver 1er juin). L'hiver nord reste le 1er décembre de l'année balayée : les années y-1..y+1
     * couvrent donc janvier/février.
     */
    private fun meteorologicalStart(anchor: SeasonAnchor, year: Int, hemisphere: Hemisphere): LocalDate {
        val northMonth = when (anchor) {
            SeasonAnchor.SPRING -> 3
            SeasonAnchor.SUMMER -> 6
            SeasonAnchor.AUTUMN -> 9
            else -> 12
        }
        val month = if (hemisphere == Hemisphere.NORTH) northMonth else ((northMonth + 5) % 12) + 1
        return LocalDate.of(year, month, 1)
    }

    /**
     * Aïd al-Adha : 10 Dhu al-Hijja (calendrier hégirien tabulaire).
     * Estimation calendaire ±1 jour (observation locale du croissant).
     * Deux Aïd peuvent tomber la même année grégorienne (~33 ans) : les deux sont retournés.
     */
    private fun eidDates(gregorianYear: Int): List<LocalDate> {
        val hijriYear = HijrahChronology.INSTANCE.date(LocalDate.of(gregorianYear, 7, 1))
            .get(java.time.temporal.ChronoField.YEAR)
        return (hijriYear - 1..hijriYear + 1).mapNotNull { h ->
            runCatching {
                LocalDate.from(HijrahChronology.INSTANCE.date(HijrahEra.AH, h, 12, 10))
            }.getOrNull()
        }.filter { it.year == gregorianYear }.distinct()
    }
}