package com.ovigest.core.domain.task

import com.ovigest.core.domain.model.Hemisphere
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskAnchorContext
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskRecurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** LOT ASSISTANT — moteur PUR : récurrences, clamp, saisonnalité N/S, ancres, Aïd. */
class TaskRecurrenceEngineTest {

    private val jan = LocalDate.of(2026, 1, 1)
    private val dec = LocalDate.of(2026, 12, 31)
    private val empty = TaskAnchorContext()

    @Test fun daily_coversEveryDay_inclusive() {
        val days = TaskRecurrenceEngine.occurrences(TaskRecurrence.Daily, jan, jan.plusDays(4), empty)
        assertEquals(5, days.size)
        assertEquals(jan, days.first())
        assertEquals(jan.plusDays(4), days.last())
    }

    @Test fun weekly_isIso_andEmptySetProducesNothing() {
        val r = TaskRecurrence.Weekly(setOf(1, 5))
        val days = TaskRecurrenceEngine.occurrences(r, jan, jan.plusDays(13), empty)
        assertTrue(days.all { it.dayOfWeek.value in setOf(1, 5) })
        assertEquals(4, days.size)
        assertTrue(TaskRecurrenceEngine.occurrences(TaskRecurrence.Weekly(emptySet()), jan, dec, empty).isEmpty())
    }

    @Test fun monthly_clampsDay31_toMonthLength() {
        val days = TaskRecurrenceEngine.occurrences(TaskRecurrence.Monthly(31), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 30), empty)
        assertEquals(listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)), days)
    }

    @Test fun yearly_feb29_clampedOnNonLeapYear() {
        val r = TaskRecurrence.Yearly(2, 29)
        assertEquals(LocalDate.of(2026, 2, 28), TaskRecurrenceEngine.occurrences(r, jan, dec, empty).single())
        assertEquals(LocalDate.of(2028, 2, 29), TaskRecurrenceEngine.occurrences(r, LocalDate.of(2028, 1, 1), LocalDate.of(2028, 12, 31), empty).single())
    }

    @Test fun quarterly_respectsAnchorPhase() {
        val r = TaskRecurrence.EveryNMonths(3, 2, 10) // février, mai, août, novembre
        val days = TaskRecurrenceEngine.occurrences(r, jan, dec, empty)
        assertEquals(listOf(2, 5, 8, 11), days.map { it.monthValue })
        assertTrue(days.all { it.dayOfMonth == 10 })
    }

    @Test fun semiannual_producesTwoDates() {
        assertEquals(2, TaskRecurrenceEngine.occurrences(TaskRecurrence.EveryNMonths(6, 3, 20), jan, dec, empty).size)
    }

    @Test fun seasons_north_areMeteorological() {
        assertEquals(LocalDate.of(2026, 3, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.SPRING, 0), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 6, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.SUMMER, 0), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 9, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.AUTUMN, 0), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 12, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.WINTER, 0), jan, dec, empty).single())
    }

    @Test fun winter_north_coversJanuaryViaPreviousYear() {
        val days = TaskRecurrenceEngine.occurrences(
            TaskRecurrence.Seasonal(SeasonAnchor.WINTER, 41),
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), empty,
        )
        assertEquals(LocalDate.of(2026, 1, 11), days.single()) // 1er déc. 2025 + 41 j
    }

    @Test fun seasons_south_areShiftedSixMonths() {
        val south = Hemisphere.SOUTH
        assertEquals(LocalDate.of(2026, 9, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.SPRING, 0, south), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 12, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.SUMMER, 0, south), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 3, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.AUTUMN, 0, south), jan, dec, empty).single())
        assertEquals(LocalDate.of(2026, 6, 1), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.WINTER, 0, south), jan, dec, empty).single())
    }

    @Test fun offset_isAppliedAndBounded() {
        val r = TaskRecurrence.Seasonal(SeasonAnchor.SPRING, -15)
        assertEquals(LocalDate.of(2026, 2, 14), TaskRecurrenceEngine.occurrences(r, jan, dec, empty).single())
        val extreme = TaskRecurrence.Seasonal(SeasonAnchor.SPRING, 9999)
        assertEquals(LocalDate.of(2026, 6, 29), TaskRecurrenceEngine.occurrences(extreme, jan, dec, empty).single()) // borné à +120
    }

    @Test fun zootechnicalAnchor_null_producesNothing_neverInvented() {
        listOf(SeasonAnchor.MATING_START, SeasonAnchor.MATING_END, SeasonAnchor.LAMBING_START).forEach { anchor ->
            assertTrue(TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(anchor, 0), jan, dec, empty).isEmpty())
        }
    }

    @Test fun zootechnicalAnchor_usesRealDates() {
        val anchors = TaskAnchorContext(
            matingStart = LocalDate.of(2026, 10, 1),
            matingEnd = LocalDate.of(2026, 11, 15),
            lambingStart = LocalDate.of(2027, 2, 28),
        )
        assertEquals(LocalDate.of(2026, 9, 21), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.MATING_START, -10), jan, dec, anchors).single())
        assertEquals(LocalDate.of(2027, 1, 24), TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.LAMBING_START, -35), LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 1), anchors).single())
    }

    @Test fun anchorsFrom_estimatesLambingAt150Days() {
        val campaigns = listOf(TaskCampaignRef("c1", "Lutte 2026", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 15)))
        val anchors = TaskRecurrenceEngine.anchorsFrom(LocalDate.of(2026, 9, 1), campaigns)
        assertEquals(LocalDate.of(2026, 10, 1), anchors.matingStart)
        assertEquals(LocalDate.of(2027, 2, 28), anchors.lambingStart)
        assertTrue(anchors.lambingEstimated)
    }

    @Test fun eid_isInGregorianYear_andFlaggedEstimable() {
        val days = TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.EID_AL_ADHA, 0), jan, dec, empty)
        assertTrue(days.isNotEmpty())
        assertTrue(days.all { it.year == 2026 })
        assertTrue(days.all { it.monthValue in 4..7 }) // fenêtre réaliste pour 2026
    }

    @Test fun eid_offsetMinus60_staysCoherent() {
        val eid = TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.EID_AL_ADHA, 0), jan, dec, empty).first()
        val prep = TaskRecurrenceEngine.occurrences(TaskRecurrence.Seasonal(SeasonAnchor.EID_AL_ADHA, -60), jan, dec, empty)
        assertTrue(prep.isEmpty() || prep.first() == eid.minusDays(60))
    }

    @Test fun once_isSingleAndRangeBounded() {
        val date = LocalDate.of(2026, 6, 15)
        val r = TaskRecurrence.Once(date.toEpochDay())
        assertEquals(date, TaskRecurrenceEngine.occurrences(r, jan, dec, empty).single())
        assertTrue(TaskRecurrenceEngine.occurrences(r, jan, jan.plusDays(1), empty).isEmpty())
    }

    @Test fun invertedRange_isEmpty_andResultsAreSortedDistinct() {
        assertTrue(TaskRecurrenceEngine.occurrences(TaskRecurrence.Daily, dec, jan, empty).isEmpty())
        val days = TaskRecurrenceEngine.occurrences(TaskRecurrence.Weekly(setOf(1, 1, 3)), jan, jan.plusDays(30), empty)
        assertEquals(days, days.sorted().distinct())
    }

    @Test fun nextAfter_isStrictlyAfter() {
        val next = TaskRecurrenceEngine.nextAfter(TaskRecurrence.Monthly(1), LocalDate.of(2026, 1, 1), empty)
        assertEquals(LocalDate.of(2026, 2, 1), next)
    }
}