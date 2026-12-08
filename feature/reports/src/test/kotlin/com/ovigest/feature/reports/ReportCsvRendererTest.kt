package com.ovigest.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Garanties CSV : BOM, RFC 4180 (séparateur ';', CRLF), méta localisées, structure préservée. */
class ReportCsvRendererTest {

    private fun doc() = ReportDocument(
        title = "Rapport",
        generatedAtEpochMillis = 0L,
        periodFrom = "2026-11-01",
        periodTo = "2026-11-30",
        sections = listOf(
            ReportSection(
                title = "Synthèse",
                keyValues = listOf(ReportKeyValue("Effectif", "42")),
                table = ReportTable("T", listOf("A", "B"), listOf(listOf("1", "2"))),
            ),
        ),
    )

    @Test fun bom_isFirstCharacter() {
        val csv = ReportCsvRenderer.render(doc(), "Généré le", "Période")
        assertEquals('\uFEFF', csv.first())
    }

    @Test fun metaLabels_areLocalized() {
        val csv = ReportCsvRenderer.render(doc(), "أُنشئ في", "الفترة")
        assertTrue(csv.contains("أُنشئ في;0"))
        assertTrue(csv.contains("الفترة;2026-11-01;2026-11-30"))
    }

    @Test fun nullPeriod_omitsPeriodLine() {
        val csv = ReportCsvRenderer.render(doc().copy(periodFrom = null, periodTo = null), "G", "P")
        assertTrue(!csv.contains("P;"))
    }

    @Test fun escaping_rfc4180() {
        assertEquals("\"a;b\"", ReportCsvRenderer.csvCell("a;b"))
        assertEquals("\"a\"\"b\"", ReportCsvRenderer.csvCell("a\"b"))
        assertEquals("\"a\nb\"", ReportCsvRenderer.csvCell("a\nb"))
        assertEquals("\"a\rb\"", ReportCsvRenderer.csvCell("a\rb"))
        assertEquals("a,b", ReportCsvRenderer.csvCell("a,b")) // la virgule n'est plus le séparateur
        assertEquals("simple", ReportCsvRenderer.csvCell("simple"))
        assertEquals("نص عربي", ReportCsvRenderer.csvCell("نص عربي"))
    }

    @Test fun structure_titleThenMetaThenSections() {
        val lines = ReportCsvRenderer.render(doc(), "G", "P").removePrefix("\uFEFF").lines()
        assertEquals("Rapport", lines[0])
        assertEquals("G;0", lines[1])
        assertEquals("P;2026-11-01;2026-11-30", lines[2])
        assertEquals("", lines[3])
        assertEquals("Synthèse", lines[4])
        assertEquals("Effectif;42", lines[5])
        assertEquals("A;B", lines[6])
        assertEquals("1;2", lines[7])
    }

    @Test fun lineEndings_areCRLF() {
        val csv = ReportCsvRenderer.render(doc(), "G", "P").removePrefix("\uFEFF")
        assertTrue(csv.contains("\r\n"))
        assertTrue(!csv.replace("\r\n", "").contains("\n"))
    }
}