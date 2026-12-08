package com.ovigest.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Périodes des rapports professionnels : bornes « en cours », CUSTOM cohérente sinon null. */
class ReportSelectionTest {

    private val today = LocalDate.of(2026, 12, 9)

    @Test fun month_isFirstOfMonthToToday() {
        val range = ReportPeriod.range(ReportPeriod.MONTH, today, null, null)!!
        assertEquals(LocalDate.of(2026, 12, 1), range.from)
        assertEquals(today, range.to)
    }

    @Test fun last30_is29DaysBackToToday() {
        val range = ReportPeriod.range(ReportPeriod.LAST_30, today, null, null)!!
        assertEquals(today.minusDays(29), range.from)
        assertEquals(today, range.to)
        assertEquals(30, range.lengthDays)
    }

    @Test fun year_isFirstOfYearToToday() {
        val range = ReportPeriod.range(ReportPeriod.YEAR, today, null, null)!!
        assertEquals(LocalDate.of(2026, 1, 1), range.from)
        assertEquals(today, range.to)
    }

    @Test fun custom_validRange() {
        val from = LocalDate.of(2026, 11, 1)
        val to = LocalDate.of(2026, 11, 30)
        val range = ReportPeriod.range(ReportPeriod.CUSTOM, today, from, to)!!
        assertEquals(from, range.from)
        assertEquals(to, range.to)
    }

    @Test fun custom_sameDay_isValid() {
        val range = ReportPeriod.range(ReportPeriod.CUSTOM, today, today, today)!!
        assertEquals(1, range.lengthDays)
    }

    @Test fun custom_reversed_isNull() {
        assertNull(ReportPeriod.range(ReportPeriod.CUSTOM, today, today, today.minusDays(1)))
    }

    @Test fun custom_missingDates_isNull() {
        assertNull(ReportPeriod.range(ReportPeriod.CUSTOM, today, null, today))
        assertNull(ReportPeriod.range(ReportPeriod.CUSTOM, today, today, null))
        assertNull(ReportPeriod.range(ReportPeriod.CUSTOM, today, null, null))
    }
}