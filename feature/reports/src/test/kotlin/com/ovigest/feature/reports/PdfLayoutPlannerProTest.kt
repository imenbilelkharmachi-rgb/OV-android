package com.ovigest.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mise en page professionnelle : colonnes pondérées, grilles, sommaire, axes, anneau. */
class PdfLayoutPlannerProTest {

    @Test fun weightedWidths_sumToContentWidth() {
        val widths = PdfLayoutPlanner.columnWidths(511f, listOf(2f, 1f, 1f), 3)
        assertEquals(3, widths.size)
        assertEquals(511f, widths.sum(), 1e-3f)
        assertEquals(255.5f, widths[0], 1e-3f)
    }

    @Test fun weightedWidths_invalidWeights_fallbackToEqual() {
        val equal = PdfLayoutPlanner.columnWidths(511f, 3)
        assertEquals(equal, PdfLayoutPlanner.columnWidths(511f, listOf(1f, -1f, 1f), 3))
        assertEquals(equal, PdfLayoutPlanner.columnWidths(511f, listOf(1f, 1f), 3))
        assertEquals(equal, PdfLayoutPlanner.columnWidths(511f, emptyList(), 3))
    }

    @Test fun gridColumns_fitMinWidth() {
        assertEquals(3, PdfLayoutPlanner.gridColumns(511f, 148f, 8f))
        assertEquals(1, PdfLayoutPlanner.gridColumns(100f, 148f, 8f))
        assertEquals(1, PdfLayoutPlanner.gridColumns(0f, 148f, 8f))
    }

    @Test fun tocPages_roundsUp() {
        assertEquals(0, PdfLayoutPlanner.tocPages(0, 30))
        assertEquals(1, PdfLayoutPlanner.tocPages(30, 30))
        assertEquals(2, PdfLayoutPlanner.tocPages(31, 30))
        assertEquals(0, PdfLayoutPlanner.tocPages(5, 0))
    }

    @Test fun niceAxisMax_roundsUpTo125Steps() {
        assertEquals(1.0, PdfLayoutPlanner.niceAxisMax(0.0), 1e-9)
        assertEquals(1.0, PdfLayoutPlanner.niceAxisMax(0.7), 1e-9)
        assertEquals(2.0, PdfLayoutPlanner.niceAxisMax(1.5), 1e-9)
        assertEquals(5.0, PdfLayoutPlanner.niceAxisMax(4.2), 1e-9)
        assertEquals(10.0, PdfLayoutPlanner.niceAxisMax(7.0), 1e-9)
        assertEquals(200.0, PdfLayoutPlanner.niceAxisMax(150.0), 1e-9)
        assertEquals(1.0, PdfLayoutPlanner.niceAxisMax(Double.NaN), 1e-9)
    }

    @Test fun donutFractions_sumToOne_ignoreNegatives() {
        val f = PdfLayoutPlanner.donutFractions(listOf(3.0, 1.0, -2.0))
        assertEquals(3, f.size)
        assertEquals(0.75, f[0], 1e-9)
        assertEquals(0.25, f[1], 1e-9)
        assertEquals(0.0, f[2], 1e-9)
        assertTrue(PdfLayoutPlanner.donutFractions(listOf(0.0, -1.0)).isEmpty())
        assertTrue(PdfLayoutPlanner.donutFractions(emptyList()).isEmpty())
    }
}