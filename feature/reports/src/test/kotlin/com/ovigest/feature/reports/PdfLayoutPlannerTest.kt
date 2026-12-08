package com.ovigest.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLayoutPlannerTest {

    @Test fun columnWidths_sumToContentWidth() {
        val widths = PdfLayoutPlanner.columnWidths(515f, 7)
        assertEquals(7, widths.size)
        assertEquals(515f, widths.sum(), 1e-3f)
    }

    @Test fun columnWidths_invalidInputs_empty() {
        assertTrue(PdfLayoutPlanner.columnWidths(0f, 3).isEmpty())
        assertTrue(PdfLayoutPlanner.columnWidths(515f, 0).isEmpty())
        assertTrue(PdfLayoutPlanner.columnWidths(-1f, 3).isEmpty())
    }

    @Test fun rowsFitting_exactFit() {
        assertEquals(3, PdfLayoutPlanner.rowsFitting(listOf(10f, 10f, 10f), 0, 30f))
    }

    @Test fun rowsFitting_overflowBreaks() {
        assertEquals(2, PdfLayoutPlanner.rowsFitting(listOf(10f, 10f, 10f), 0, 25f))
    }

    @Test fun rowsFitting_startIndex() {
        assertEquals(2, PdfLayoutPlanner.rowsFitting(listOf(100f, 10f, 10f, 50f), 1, 20f))
    }

    @Test fun rowsFitting_oversizedFirstRow_alone() {
        assertEquals(1, PdfLayoutPlanner.rowsFitting(listOf(500f, 10f), 0, 100f))
    }

    @Test fun rowsFitting_zeroCapacity_returnsOne() {
        assertEquals(1, PdfLayoutPlanner.rowsFitting(listOf(10f, 10f), 0, 0f))
    }

    @Test fun rowsFitting_outOfRange_returnsZero() {
        assertEquals(0, PdfLayoutPlanner.rowsFitting(listOf(10f), 1, 100f))
        assertEquals(0, PdfLayoutPlanner.rowsFitting(emptyList(), 0, 100f))
    }
}