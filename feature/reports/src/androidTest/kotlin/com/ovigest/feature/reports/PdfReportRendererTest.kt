package com.ovigest.feature.reports

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Rendu PDF réel (framework) : en-tête %PDF, flux non vide, arabe RTL, table longue paginée.
 * Exécution : ./gradlew :feature:reports:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class PdfReportRendererTest {

    private fun document(rows: Int = 2) = ReportDocument(
        title = "Rapport zootechnique",
        generatedAtEpochMillis = 1_764_000_000_000L,
        periodFrom = "2026-11-01",
        periodTo = "2026-11-30",
        sections = listOf(
            ReportSection(
                title = "Synthèse",
                keyValues = listOf(ReportKeyValue("Effectif vivant", "42"), ReportKeyValue("Fertilité", "85,0 %")),
                table = ReportTable(
                    title = "Pesées",
                    headers = listOf("Date", "Animal", "Poids (kg)"),
                    rows = (1..rows).map { listOf("2026-11-%02d".format((it % 28) + 1), "B$it", "3$it,5") },
                ),
            ),
        ),
    )

    private fun meta(locale: Locale, rtl: Boolean) = ReportRenderMeta(
        farmName = "Ferme Essai", generatedAtLabel = "Généré le",
        periodLabel = "Période", pageLabel = "Page", locale = locale, rtl = rtl,
    )

    private fun render(document: ReportDocument, meta: ReportRenderMeta): ByteArray {
        val out = ByteArrayOutputStream()
        PdfReportRenderer().render(document, meta, out)
        return out.toByteArray()
    }

    @Test fun pdf_french_isValidPdf() {
        val bytes = render(document(), meta(Locale.FRENCH, rtl = false))
        assertTrue(bytes.size > 1000)
        assertEquals("%PDF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
    }

    @Test fun pdf_arabic_rtl_isValidPdf() {
        val ar = ReportDocument(
            title = "تقرير حيواني",
            generatedAtEpochMillis = 1_764_000_000_000L,
            periodFrom = "2026-11-01", periodTo = "2026-11-30",
            sections = listOf(
                ReportSection(
                    title = "الخلاصة",
                    keyValues = listOf(ReportKeyValue("القطيع الحي", "٤٢")),
                    table = ReportTable("الأوزان", listOf("التاريخ", "الحيوان", "الوزن"), listOf(listOf("2026-11-05", "ب001", "32,5"))),
                ),
            ),
        )
        val bytes = render(ar, ReportRenderMeta("ضيعة التجربة", "أُنشئ في", "الفترة", "صفحة", Locale("ar"), rtl = true))
        assertTrue(bytes.size > 1000)
        assertEquals("%PDF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
    }

    @Test fun longTable_producesLargerDocument_thanSinglePage() {
        val small = render(document(rows = 2), meta(Locale.FRENCH, false))
        val large = render(document(rows = 400), meta(Locale.FRENCH, false))
        assertTrue("Une table de 400 lignes doit paginer (flux plus volumineux).", large.size > small.size)
    }
}