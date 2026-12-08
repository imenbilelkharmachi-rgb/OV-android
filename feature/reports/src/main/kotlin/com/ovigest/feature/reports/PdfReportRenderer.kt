package com.ovigest.feature.reports

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.ovigest.core.common.format.Formatters
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Rendu PDF NATIF (android.graphics.pdf.PdfDocument — framework, zéro dépendance).
 * - A4 portrait (595×842 pt), marges 40 pt, en-tête exploitation + titre + période + date,
 *   pied de page numéroté, tableaux paginés avec en-tête répété à chaque page.
 * - RTL/arabe : StaticLayout + TextPaint.textLocale (shaping natif Noto), heuristique
 *   FIRSTSTRONG (paragraphes arabes RTL, dates/nombres LTR), colonnes et paires
 *   libellé/valeur miroitées quand [ReportRenderMeta.rtl].
 * - Découpe des tableaux déléguée à PdfLayoutPlanner (pur, testé JVM).
 * Limite documentée : une cellule dont la hauteur dépasse une page entière est dessinée
 * sur sa propre page (clip framework au bord de page).
 */
class PdfReportRenderer {

    fun render(document: ReportDocument, meta: ReportRenderMeta, output: OutputStream) {
        val pdf = PdfDocument()
        try {
            val ctx = Ctx(pdf, meta, document)
            ctx.startPage(first = true)
            document.sections.forEach { ctx.section(it) }
            ctx.finish()
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private class Ctx(
        val pdf: PdfDocument,
        val meta: ReportRenderMeta,
        val document: ReportDocument,
    ) {
        val titlePaint = paint(16f, true, GREEN)
        val sectionPaint = paint(13f, true, INK)
        val labelPaint = paint(10.5f, true, MUTED)
        val valuePaint = paint(10.5f, false, INK)
        val cellPaint = paint(9.5f, false, INK)
        val headPaint = paint(9.5f, true, Color.WHITE)
        val metaPaint = paint(9f, false, MUTED)
        val smallBold = paint(10f, true, MUTED)
        val linePaint = Paint().apply { color = LINE; strokeWidth = 0.6f }
        val accentPaint = Paint().apply { color = GREEN }
        val headBgPaint = Paint().apply { color = GREEN }

        var page: PdfDocument.Page? = null
        var pageNumber = 1
        var y = TOP

        fun paint(size: Float, bold: Boolean, color: Int): TextPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = size
            this.color = color
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            textLocale = meta.locale
        }

        fun layout(
            text: String,
            paint: TextPaint,
            width: Float,
            alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        ): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
                .setAlignment(alignment)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setIncludePad(false)
                .build()

        fun draw(l: StaticLayout, x: Float, atY: Float): Float {
            val canvas = page!!.canvas
            canvas.save()
            canvas.translate(x, atY)
            l.draw(canvas)
            canvas.restore()
            return l.height.toFloat()
        }

        fun rule() {
            page!!.canvas.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, linePaint)
            y += 6f
        }

        fun startPage(first: Boolean) {
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create())
            y = TOP
            if (first) fullHeader() else compactHeader()
        }

        fun finishPage() {
            val p = page ?: return
            val footer = layout("${meta.pageLabel} $pageNumber", metaPaint, CONTENT_W, Layout.Alignment.ALIGN_CENTER)
            draw(footer, MARGIN, PAGE_H - 32f)
            pdf.finishPage(p)
            page = null
            pageNumber++
        }

        fun finish() = finishPage()

        fun ensure(height: Float) {
            if (y + height > BOTTOM) {
                finishPage()
                startPage(first = false)
            }
        }

        fun fullHeader() {
            val farm = meta.farmName
            if (!farm.isNullOrBlank()) {
                y += draw(layout(farm, titlePaint, CONTENT_W), MARGIN, y) + 2f
            }
            y += draw(layout(document.title, sectionPaint, CONTENT_W), MARGIN, y) + 4f
            val generated = Formatters.date(
                LocalDate.ofInstant(Instant.ofEpochMilli(document.generatedAtEpochMillis), ZoneId.systemDefault()),
                meta.locale,
            )
            y += draw(layout("${meta.generatedAtLabel} : $generated", metaPaint, CONTENT_W), MARGIN, y) + 1f
            val from = document.periodFrom
            val to = document.periodTo
            if (from != null && to != null) {
                val f = runCatching { Formatters.date(LocalDate.parse(from), meta.locale) }.getOrDefault(from)
                val t = runCatching { Formatters.date(LocalDate.parse(to), meta.locale) }.getOrDefault(to)
                y += draw(layout("${meta.periodLabel} : $f → $t", metaPaint, CONTENT_W), MARGIN, y) + 1f
            }
            rule()
            y += 4f
        }

        fun compactHeader() {
            y += draw(layout(document.title, smallBold, CONTENT_W), MARGIN, y) + 2f
            rule()
        }

        fun section(s: ReportSection) {
            ensure(26f)
            y += 6f
            val barX = if (meta.rtl) MARGIN + CONTENT_W - 3f else MARGIN
            page!!.canvas.drawRect(barX, y, barX + 3f, y + 15f, accentPaint)
            val textX = if (meta.rtl) MARGIN else MARGIN + 9f
            y += draw(layout(s.title, sectionPaint, CONTENT_W - 9f), textX, y) + 6f
            if (s.keyValues.isNotEmpty()) keyValues(s.keyValues)
            s.table?.let { table(it) }
            y += 4f
        }

        fun keyValues(rows: List<ReportKeyValue>) {
            val gap = 10f
            val labelW = CONTENT_W * 0.42f
            val valueW = CONTENT_W - labelW - gap
            rows.forEach { kv ->
                val ll = layout(kv.label, labelPaint, labelW)
                val vl = layout(kv.value, valuePaint, valueW)
                val h = maxOf(ll.height, vl.height).toFloat()
                ensure(h + 3f)
                val lx = if (meta.rtl) MARGIN + valueW + gap else MARGIN
                val vx = if (meta.rtl) MARGIN else MARGIN + labelW + gap
                draw(ll, lx, y)
                draw(vl, vx, y)
                y += h + 3f
            }
            y += 2f
        }

        fun table(t: ReportTable) {
            val n = t.headers.size
            if (n == 0) return
            val widths = PdfLayoutPlanner.columnWidths(CONTENT_W, n)
            val xs = FloatArray(n).also { arr ->
                if (meta.rtl) {
                    var right = MARGIN + CONTENT_W
                    for (j in 0 until n) { right -= widths[j]; arr[j] = right }
                } else {
                    var left = MARGIN
                    for (j in 0 until n) { arr[j] = left; left += widths[j] }
                }
            }
            val headLayouts = t.headers.mapIndexed { j, h -> layout(h, headPaint, widths[j] - 2 * PAD) }
            val headH = (headLayouts.maxOfOrNull { it.height } ?: 0) + 2 * PAD

            fun drawHeader() {
                page!!.canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + headH, headBgPaint)
                headLayouts.forEachIndexed { j, l -> draw(l, xs[j] + PAD, y + PAD) }
                y += headH
            }

            if (t.rows.isEmpty()) {
                ensure(headH + 8f)
                drawHeader()
                y += 8f
                return
            }

            val rowLayouts = t.rows.map { row ->
                row.mapIndexed { j, c -> layout(c, cellPaint, widths.getOrElse(j) { CONTENT_W / n } - 2 * PAD) }
            }
            val heights = rowLayouts.map { rl -> (rl.maxOfOrNull { it.height } ?: 0) + 2 * PAD }

            var i = 0
            while (i < t.rows.size) {
                ensure(headH + heights[i].coerceAtMost(BOTTOM - TOP - headH))
                drawHeader()
                val capacity = BOTTOM - y
                val take = PdfLayoutPlanner.rowsFitting(heights, i, capacity)
                for (k in i until (i + take)) {
                    rowLayouts[k].forEachIndexed { j, l -> draw(l, xs[j] + PAD, y + PAD) }
                    y += heights[k]
                    page!!.canvas.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, linePaint)
                }
                i += take
                if (i < t.rows.size) {
                    finishPage()
                    startPage(first = false)
                }
            }
            y += 8f
        }
    }

    private companion object {
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN = 40f
        const val TOP = 40f
        const val CONTENT_W = PAGE_W - 2 * MARGIN
        const val BOTTOM = PAGE_H - 56f
        const val PAD = 4f
        val GREEN = 0xFF2E7D32.toInt()
        val INK = 0xFF1A1C19.toInt()
        val MUTED = 0xFF424940.toInt()
        val LINE = 0xFFC9CFC6.toInt()
    }
}