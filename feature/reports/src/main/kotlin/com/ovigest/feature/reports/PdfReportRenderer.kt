package com.ovigest.feature.reports

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import com.ovigest.core.common.format.Formatters
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.min

/**
 * Rendu PDF PROFESSIONNEL natif (android.graphics.pdf.PdfDocument — framework, zéro
 * dépendance externe, 100 % hors ligne). A4 portrait 595×842 pt.
 *
 * Structure : couverture à l'identité OVIGEST (bandeau vert, exploitation, titre,
 * destinataire, référence, période) → sommaire paginé avec numéros de page réels →
 * sections numérotées (paragraphes, encadrés d'analyse, cartes d'indicateurs, paires
 * clé/valeur, graphiques natifs barres/courbes/anneau, tableaux pondérés à en-tête
 * répété et lignes zébrées, photos) → signatures → pied de page « Page X / Y ».
 *
 * Deux passes déterministes : la première mesure la pagination réelle (sommaire inclus,
 * son nombre de pages étant calculé à l'avance), la seconde produit le fichier final avec
 * sommaire renseigné et pagination totale. Aucune ligne de tableau coupée en deux pages.
 *
 * RTL/arabe : StaticLayout + TextPaint.textLocale (shaping Noto natif), heuristique
 * FIRSTSTRONG_LTR (paragraphes arabes RTL, dates/nombres LTR) ; colonnes, paires
 * clé/valeur, cartes, légendes et signatures miroitées quand [ReportRenderMeta.rtl].
 * Les axes de graphiques restent LTR (convention de lecture des nombres).
 *
 * API publique inchangée : render(document, meta, output) — les appels historiques
 * (tests instrumentés inclus) compilent et se comportent comme avant, en mieux.
 */
class PdfReportRenderer(
    private val photoResolver: ((String) -> File?)? = null,
) {

    fun render(document: ReportDocument, meta: ReportRenderMeta, output: OutputStream) {
        val photoCache = object : LruCache<String, Bitmap>(PHOTO_CACHE_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
        try {
            val plan = pass(document, meta, photoCache, emptyMap(), 0)
            val pdf = PdfDocument()
            try {
                Ctx(pdf, meta, document, photoCache, photoResolver, plan.sectionPages, plan.totalPages).run()
                pdf.writeTo(output)
            } finally {
                pdf.close()
            }
        } finally {
            photoCache.evictAll()
        }
    }

    private data class Plan(val totalPages: Int, val sectionPages: Map<Int, Int>)

    private fun pass(
        document: ReportDocument,
        meta: ReportRenderMeta,
        photoCache: LruCache<String, Bitmap>,
        sectionPages: Map<Int, Int>,
        totalPages: Int,
    ): Plan {
        val pdf = PdfDocument()
        try {
            val ctx = Ctx(pdf, meta, document, photoCache, photoResolver, sectionPages, totalPages)
            ctx.run()
            return Plan(ctx.pageNumber - 1, ctx.sectionStart.toMap())
        } finally {
            pdf.close()
        }
    }

    private class Ctx(
        val pdf: PdfDocument,
        val meta: ReportRenderMeta,
        val document: ReportDocument,
        val photoCache: LruCache<String, Bitmap>,
        val photoResolver: ((String) -> File?)?,
        val tocTargetPages: Map<Int, Int>,
        val totalPages: Int,
    ) {
        // ── Encres et pinceaux ────────────────────────────────────────────────────────
        val coverFarmPaint = paint(21f, true, Color.WHITE)
        val coverAppPaint = paint(9.5f, true, Color.WHITE)
        val coverOwnerPaint = paint(9.5f, false, Color.WHITE)
        val coverTitlePaint = paint(23f, true, INK)
        val coverSubPaint = paint(11.5f, false, MUTED)
        val chipPaint = paint(8.5f, true, GREEN_DARK)
        val titlePaint = paint(14f, true, INK)
        val sectionNumPaint = paint(11f, true, Color.WHITE)
        val paragraphPaint = paint(10f, false, INK)
        val labelPaint = paint(9.5f, true, MUTED)
        val valuePaint = paint(10f, false, INK)
        val cellPaint = paint(9f, false, INK)
        val headPaint = paint(9f, true, Color.WHITE)
        val metaPaint = paint(8.5f, false, MUTED)
        val smallBold = paint(9f, true, MUTED)
        val kpiLabelPaint = paint(8.5f, true, MUTED)
        val kpiValuePaint = paint(15f, true, INK)
        val kpiHintPaint = paint(8f, false, MUTED)
        val calloutTitlePaint = paint(10f, true, INK)
        val calloutBodyPaint = paint(9.5f, false, INK)
        val axisPaint = paint(7.5f, false, MUTED)
        val legendPaint = paint(8.5f, false, INK)
        val tocPaint = paint(10.5f, false, INK)
        val tocNumPaint = paint(10.5f, true, GREEN_DARK)
        val signatureLabelPaint = paint(9f, true, MUTED)
        val signatureNamePaint = paint(10.5f, false, INK)
        val linePaint = Paint().apply { color = LINE; strokeWidth = 0.6f }
        val accentPaint = Paint().apply { color = GREEN }
        val headBgPaint = Paint().apply { color = GREEN }
        val zebraPaint = Paint().apply { color = ZEBRA }
        val cardPaint = Paint().apply { color = ZEBRA }
        val boxPaint = Paint().apply { color = ZEBRA }
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = LINE; strokeWidth = 0.8f }

        var page: PdfDocument.Page? = null
        var pageNumber = 1
        var y = TOP
        val sectionStart = mutableMapOf<Int, Int>()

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
            maxLines: Int = Int.MAX_VALUE,
        ): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
                .setAlignment(alignment)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setIncludePad(false)
                .setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()

        fun draw(l: StaticLayout, x: Float, atY: Float): Float {
            val c = page!!.canvas
            c.save()
            c.translate(x, atY)
            l.draw(c)
            c.restore()
            return l.height.toFloat()
        }

        val canvas: Canvas get() = page!!.canvas

        // ── Cycle de pages ───────────────────────────────────────────────────────────
        fun startPage(first: Boolean) {
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber - 1).create())
            y = TOP
            if (!first) compactHeader()
        }

        fun finishPage() {
            val p = page ?: return
            if (pageNumber > 1) footer()
            pdf.finishPage(p)
            page = null
            pageNumber++
        }

        fun breakPage() {
            finishPage()
            startPage(first = false)
        }

        fun ensure(height: Float) {
            if (y + height > BOTTOM) breakPage()
        }

        fun compactHeader() {
            val farm = meta.farmName.orEmpty()
            val left = if (meta.rtl) document.title else farm
            val right = if (meta.rtl) farm else document.title
            val lw = CONTENT_W * 0.5f
            draw(layout(left, smallBold, lw, maxLines = 1), MARGIN, y)
            draw(layout(right, smallBold, lw, Layout.Alignment.ALIGN_OPPOSITE, maxLines = 1), MARGIN + lw, y)
            y += 13f
            canvas.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, linePaint)
            canvas.drawLine(MARGIN, y, MARGIN + 60f, y, Paint().apply { color = GREEN; strokeWidth = 1.6f })
            y += 10f
        }

        fun footer() {
            val fy = PAGE_H - 40f
            canvas.drawLine(MARGIN, fy - 8f, MARGIN + CONTENT_W, fy - 8f, linePaint)
            val pageText = if (totalPages > 0) "${meta.pageLabel} $pageNumber / $totalPages" else "${meta.pageLabel} $pageNumber"
            val identity = listOfNotNull(meta.farmName?.takeIf { it.isNotBlank() }, document.reference).joinToString("  ·  ")
            val half = CONTENT_W * 0.55f
            val idX = if (meta.rtl) MARGIN + CONTENT_W - half else MARGIN
            val pgX = if (meta.rtl) MARGIN else MARGIN + half
            draw(layout(identity, metaPaint, half, maxLines = 1), idX, fy)
            draw(layout(pageText, metaPaint, CONTENT_W - half, Layout.Alignment.ALIGN_OPPOSITE, maxLines = 1), pgX, fy)
        }

        // ── Couverture ───────────────────────────────────────────────────────────────
        fun cover() {
            startPage(first = true)
            canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 132f, accentPaint)
            draw(layout(meta.appName, coverAppPaint, CONTENT_W, maxLines = 1), MARGIN, 26f)
            val farm = meta.farmName?.takeIf { it.isNotBlank() } ?: meta.appName
            draw(layout(farm, coverFarmPaint, CONTENT_W, maxLines = 2), MARGIN, 44f)
            meta.ownerName?.takeIf { it.isNotBlank() }?.let {
                draw(layout(it, coverOwnerPaint, CONTENT_W, maxLines = 1), MARGIN, 104f)
            }
            var cy = 156f
            document.audienceLabel?.takeIf { it.isNotBlank() }?.let { audience ->
                val w = chipPaint.measureText(audience) + 20f
                val x = if (meta.rtl) MARGIN + CONTENT_W - w else MARGIN
                canvas.drawRoundRect(RectF(x, cy, x + w, cy + 20f), 10f, 10f, Paint().apply { color = GREEN_LIGHT })
                draw(layout(audience, chipPaint, w - 20f, Layout.Alignment.ALIGN_CENTER, maxLines = 1), x + 10f, cy + 5f)
                cy += 32f
            }
            cy += draw(layout(document.title, coverTitlePaint, CONTENT_W), MARGIN, cy) + 6f
            document.subtitle?.takeIf { it.isNotBlank() }?.let {
                cy += draw(layout(it, coverSubPaint, CONTENT_W), MARGIN, cy) + 6f
            }
            cy += 10f
            val rows = buildList {
                document.reference?.let { add(meta.referenceLabel to it) }
                val from = document.periodFrom
                val to = document.periodTo
                if (from != null && to != null) {
                    val f = runCatching { Formatters.date(LocalDate.parse(from), meta.locale) }.getOrDefault(from)
                    val t = runCatching { Formatters.date(LocalDate.parse(to), meta.locale) }.getOrDefault(to)
                    add(meta.periodLabel to "$f  →  $t")
                }
                val instant = Instant.ofEpochMilli(document.generatedAtEpochMillis).atZone(ZoneId.systemDefault())
                val dateStr = Formatters.date(instant.toLocalDate(), meta.locale)
                val timeStr = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(meta.locale).format(instant)
                add(meta.generatedAtLabel to "$dateStr  ·  $timeStr")
                meta.recipientName?.takeIf { it.isNotBlank() }?.let { add(meta.recipientLabel to it) }
            }
            rows.forEach { (label, value) ->
                val lw = CONTENT_W * 0.32f
                val vw = CONTENT_W - lw - 10f
                val ll = layout(label, labelPaint, lw)
                val vl = layout(value, valuePaint, vw)
                val lx = if (meta.rtl) MARGIN + vw + 10f else MARGIN
                val vx = if (meta.rtl) MARGIN else MARGIN + lw + 10f
                draw(ll, lx, cy)
                draw(vl, vx, cy)
                cy += maxOf(ll.height, vl.height) + 5f
            }
            document.coverNotes?.takeIf { it.isNotBlank() }?.let { notes ->
                cy += 10f
                val l = layout(notes, paragraphPaint, CONTENT_W - 24f)
                canvas.drawRoundRect(RectF(MARGIN, cy, MARGIN + CONTENT_W, cy + l.height + 20f), 6f, 6f, boxPaint)
                draw(l, MARGIN + 12f, cy + 10f)
            }
            meta.confidentialLabel?.takeIf { it.isNotBlank() }?.let {
                draw(layout(it, paint(8.5f, true, AMBER), CONTENT_W), MARGIN, PAGE_H - 96f)
            }
            if (meta.generatedByLabel.isNotBlank()) {
                draw(layout(meta.generatedByLabel, metaPaint, CONTENT_W), MARGIN, PAGE_H - 78f)
            }
            canvas.drawLine(MARGIN, PAGE_H - 60f, MARGIN + CONTENT_W, PAGE_H - 60f, linePaint)
            canvas.drawLine(MARGIN, PAGE_H - 60f, MARGIN + 90f, PAGE_H - 60f, Paint().apply { color = GREEN; strokeWidth = 2f })
            finishPage()
        }

        // ── Sommaire (pagination calculée à l'avance : identique aux deux passes) ────
        fun tocEnabled(): Boolean = document.tableOfContents && document.sections.size >= 2 && meta.tocTitle.isNotBlank()

        fun tocRowsPerPage(): Int = ((BOTTOM - TOP - 44f) / TOC_ROW_H).toInt().coerceAtLeast(1)

        fun toc() {
            val perPage = tocRowsPerPage()
            val pages = PdfLayoutPlanner.tocPages(document.sections.size, perPage)
            repeat(pages) { p ->
                startPage(first = false)
                y += draw(layout(meta.tocTitle, titlePaint, CONTENT_W), MARGIN, y) + 8f
                canvas.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, linePaint)
                y += 12f
                val from = p * perPage
                val until = min(from + perPage, document.sections.size)
                for (i in from until until) {
                    val s = document.sections[i]
                    val numW = 26f
                    val pageW = 30f
                    val titleW = CONTENT_W - numW - pageW - 8f
                    val numX = if (meta.rtl) MARGIN + CONTENT_W - numW else MARGIN
                    val titleX = if (meta.rtl) MARGIN + pageW + 8f else MARGIN + numW
                    val pageX = if (meta.rtl) MARGIN else MARGIN + CONTENT_W - pageW
                    draw(layout("${i + 1}.", tocNumPaint, numW, maxLines = 1), numX, y)
                    draw(layout(s.title, tocPaint, titleW, maxLines = 1), titleX, y)
                    val target = tocTargetPages[i]
                    if (target != null) {
                        draw(layout(target.toString(), tocNumPaint, pageW, Layout.Alignment.ALIGN_OPPOSITE, maxLines = 1), pageX, y)
                    }
                    y += TOC_ROW_H
                }
                finishPage()
            }
        }

        // ── Sections ─────────────────────────────────────────────────────────────────
        fun run() {
            cover()
            if (tocEnabled()) toc()
            document.sections.forEachIndexed { i, s -> section(s, i + 1) }
            document.signature?.let { signature(it) }
            finishPage()
        }

        fun section(s: ReportSection, index: Int) {
            if (s.pageBreakBefore && y > TOP + 40f) breakPage()
            if (s.keepTogether) {
                val h = measureSection(s)
                if (h in 1f..(BOTTOM - TOP - 24f) && y + h > BOTTOM) breakPage()
            }
            ensure(64f)
            sectionStart[index - 1] = pageNumber
            y += 8f
            val numSize = 18f
            val numX = if (meta.rtl) MARGIN + CONTENT_W - numSize else MARGIN
            canvas.drawRoundRect(RectF(numX, y, numX + numSize, y + numSize), 4f, 4f, headBgPaint)
            draw(layout(index.toString(), sectionNumPaint, numSize, Layout.Alignment.ALIGN_CENTER, maxLines = 1), numX, y + 2.5f)
            val textX = if (meta.rtl) MARGIN else MARGIN + numSize + 8f
            y += maxOf(draw(layout(s.title, titlePaint, CONTENT_W - numSize - 8f), textX, y), numSize) + 8f
            s.paragraphs.forEach { p -> paragraph(p) }
            s.callouts.forEach { c -> callout(c) }
            if (s.kpis.isNotEmpty()) kpis(s.kpis)
            if (s.keyValues.isNotEmpty()) keyValues(s.keyValues)
            s.chart?.let { chart(it) }
            s.table?.let { table(it) }
            if (s.photos.isNotEmpty()) photos(s.photos)
            y += 6f
        }

        fun paragraph(text: String) {
            val l = layout(text, paragraphPaint, CONTENT_W)
            ensure(l.height + 4f)
            y += draw(l, MARGIN, y) + 6f
        }

        fun callout(c: ReportCallout) {
            val bg: Int
            val accent: Int
            when (c.severity) {
                CalloutSeverity.INFO -> { bg = GREEN_LIGHT; accent = GREEN }
                CalloutSeverity.WARNING -> { bg = AMBER_LIGHT; accent = AMBER }
                CalloutSeverity.CRITICAL -> { bg = RED_LIGHT; accent = RED }
            }
            val innerW = CONTENT_W - 26f
            val tl = layout(c.title, calloutTitlePaint, innerW)
            val ml = layout(c.message, calloutBodyPaint, innerW)
            val h = tl.height + ml.height + 22f
            ensure(h + 4f)
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + CONTENT_W, y + h), 6f, 6f, Paint().apply { color = bg })
            val barX = if (meta.rtl) MARGIN + CONTENT_W - 3f else MARGIN
            canvas.drawRect(barX, y, barX + 3f, y + h, Paint().apply { color = accent })
            val tx = MARGIN + 13f
            var ty = y + 9f
            ty += draw(tl, tx, ty) + 3f
            draw(ml, tx, ty)
            y += h + 6f
        }

        data class KpiLayouts(
            val label: StaticLayout,
            val value: StaticLayout,
            val hint: StaticLayout?,
            val delta: StaticLayout?,
        ) {
            fun sum(): Float = label.height + value.height + (hint?.height ?: 0) + (delta?.height ?: 0) + 6f
        }

        fun kpiLayouts(k: ReportKpi, width: Float): KpiLayouts {
            val hint = k.hint?.takeIf { it.isNotBlank() }?.let { layout(it, kpiHintPaint, width, maxLines = 2) }
            val delta = k.deltaPercent?.let { d ->
                val positive = d >= 0
                val good = positive == k.higherIsBetter
                val color = if (good) GREEN_DARK else RED
                val text = (if (positive) "+" else "") + Formatters.number(d, meta.locale, 1) + " %"
                layout(text, paint(8.5f, true, color), width, maxLines = 1)
            }
            return KpiLayouts(
                layout(k.label, kpiLabelPaint, width, maxLines = 2),
                layout(k.value, kpiValuePaint, width, maxLines = 1),
                hint,
                delta,
            )
        }

        fun kpis(items: List<ReportKpi>) {
            val cols = PdfLayoutPlanner.gridColumns(CONTENT_W, 148f, 8f)
            val gap = 8f
            val cardW = (CONTENT_W - gap * (cols - 1)) / cols
            var i = 0
            while (i < items.size) {
                val row = items.subList(i, min(i + cols, items.size))
                val measured = row.map { k -> kpiLayouts(k, cardW - 20f) }
                val h = measured.maxOf { it.sum() } + 20f
                ensure(h + 6f)
                row.forEachIndexed { j, _ ->
                    val x = if (meta.rtl) MARGIN + CONTENT_W - (j + 1) * cardW - j * gap else MARGIN + j * (cardW + gap)
                    canvas.drawRoundRect(RectF(x, y, x + cardW, y + h), 6f, 6f, cardPaint)
                    val barX = if (meta.rtl) x + cardW - 3f else x
                    canvas.drawRect(barX, y, barX + 3f, y + h, accentPaint)
                    var ky = y + 9f
                    val m = measured[j]
                    ky += draw(m.label, x + 10f, ky) + 2f
                    ky += draw(m.value, x + 10f, ky) + 1f
                    m.hint?.let { ky += draw(it, x + 10f, ky) + 1f }
                    m.delta?.let { draw(it, x + 10f, ky) }
                }
                y += h + 6f
                i += cols
            }
            y += 2f
        }

        fun keyValues(rows: List<ReportKeyValue>) {
            val gap = 10f
            val labelW = CONTENT_W * 0.42f
            val valueW = CONTENT_W - labelW - gap
            rows.forEachIndexed { idx, kv ->
                val ll = layout(kv.label, labelPaint, labelW - 8f)
                val vl = layout(kv.value, valuePaint, valueW - 8f)
                val h = maxOf(ll.height, vl.height).toFloat() + 6f
                ensure(h)
                if (idx % 2 == 0) canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + h, zebraPaint)
                val lx = if (meta.rtl) MARGIN + valueW + gap else MARGIN
                val vx = if (meta.rtl) MARGIN else MARGIN + labelW + gap
                draw(ll, lx + 4f, y + 3f)
                draw(vl, vx + 4f, y + 3f)
                y += h
            }
            y += 6f
        }

        // ── Tableaux pondérés, zébrés, en-tête répété ────────────────────────────────
        fun table(t: ReportTable) {
            val n = t.headers.size
            if (n == 0) return
            if (t.title.isNotBlank()) {
                val tl = layout(t.title, smallBold, CONTENT_W, maxLines = 1)
                ensure(tl.height + 24f)
                y += draw(tl, MARGIN, y) + 3f
            }
            val widths = PdfLayoutPlanner.columnWidths(CONTENT_W, t.weights, n)
            val xs = FloatArray(n).also { arr ->
                if (meta.rtl) {
                    var right = MARGIN + CONTENT_W
                    for (j in 0 until n) { right -= widths[j]; arr[j] = right }
                } else {
                    var left = MARGIN
                    for (j in 0 until n) { arr[j] = left; left += widths[j] }
                }
            }

            fun cellAlign(j: Int): Layout.Alignment =
                if (j in t.numericColumns) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL

            val headLayouts = t.headers.mapIndexed { j, h -> layout(h, headPaint, widths[j] - 2 * PAD, cellAlign(j)) }
            val headH = (headLayouts.maxOfOrNull { it.height } ?: 0) + 2 * PAD

            fun drawHeader() {
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + headH, headBgPaint)
                headLayouts.forEachIndexed { j, l -> draw(l, xs[j] + PAD, y + PAD) }
                y += headH
            }

            if (t.rows.isEmpty()) {
                ensure(headH + 8f)
                drawHeader()
                y += 10f
                return
            }
            val rowLayouts = t.rows.map { row ->
                row.mapIndexed { j, c -> layout(c, cellPaint, widths.getOrElse(j) { CONTENT_W / n } - 2 * PAD, cellAlign(j)) }
            }
            val heights = rowLayouts.map { rl -> (rl.maxOfOrNull { it.height } ?: 0) + 2 * PAD }
            var i = 0
            while (i < t.rows.size) {
                ensure(headH + heights[i].coerceAtMost(BOTTOM - TOP - headH - 24f))
                drawHeader()
                val capacity = BOTTOM - y
                val take = PdfLayoutPlanner.rowsFitting(heights, i, capacity)
                for (k in i until (i + take)) {
                    if (k % 2 == 1) canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + heights[k], zebraPaint)
                    rowLayouts[k].forEachIndexed { j, l -> draw(l, xs[j] + PAD, y + PAD) }
                    y += heights[k]
                    canvas.drawLine(MARGIN, y, MARGIN + CONTENT_W, y, linePaint)
                }
                i += take
                if (i < t.rows.size) breakPage()
            }
            y += 10f
        }

        // ── Graphiques natifs ────────────────────────────────────────────────────────
        fun chartHeight(c: ReportChart): Float {
            val legendRows = when (c.kind) {
                ChartKind.DONUT -> c.labels.size
                else -> if (c.series.size > 1) 1 else 0
            }
            val plotH = if (c.kind == ChartKind.DONUT) maxOf(140f, c.labels.size * 15f) else 150f
            return 20f + plotH + 16f + legendRows * 15f + 10f
        }

        fun chart(c: ReportChart) {
            if (c.labels.isEmpty() || c.series.isEmpty()) return
            val h = chartHeight(c)
            ensure(h)
            y += draw(layout(c.title + (c.unit?.let { " ($it)" } ?: ""), smallBold, CONTENT_W), MARGIN, y) + 5f
            when (c.kind) {
                ChartKind.BAR, ChartKind.LINE -> cartesian(c)
                ChartKind.DONUT -> donut(c)
            }
            y += 8f
        }

        fun axisLabel(v: Double, max: Double): String =
            Formatters.number(v, meta.locale, if (max >= 10.0) 0 else 1)

        fun cartesian(c: ReportChart) {
            val plotTop = y
            val plotH = 150f
            val plotX = MARGIN + 36f
            val plotW = CONTENT_W - 44f
            val baseY = plotTop + plotH
            val maxRaw = c.series.flatMap { it.values }.maxOrNull() ?: 0.0
            val maxV = PdfLayoutPlanner.niceAxisMax(maxRaw)
            val gridPaint = Paint().apply { color = LINE; strokeWidth = 0.5f }
            for (g in 0..4) {
                val gy = baseY - plotH * g / 4f
                canvas.drawLine(plotX, gy, plotX + plotW, gy, gridPaint)
                val v = maxV * g / 4f
                draw(layout(axisLabel(v, maxV), axisPaint, 32f, Layout.Alignment.ALIGN_OPPOSITE, maxLines = 1), MARGIN, gy - 5f)
            }
            val groups = c.labels.size
            val groupW = plotW / groups
            val seriesCount = c.series.size
            c.series.forEachIndexed { si, series ->
                val color = SERIES_COLORS[si % SERIES_COLORS.size]
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                when (c.kind) {
                    ChartKind.BAR -> {
                        val barW = groupW * 0.7f / seriesCount
                        series.values.take(groups).forEachIndexed { gi, v ->
                            val bh = (v.coerceAtLeast(0.0) / maxV * plotH).toFloat()
                            val bx = plotX + gi * groupW + groupW * 0.15f + si * barW
                            canvas.drawRect(bx, baseY - bh, bx + barW - 1f, baseY, p)
                        }
                    }
                    ChartKind.LINE -> {
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = 1.6f
                        val pts = series.values.take(groups).mapIndexed { gi, v ->
                            (plotX + (gi + 0.5f) * groupW) to (baseY - (v.coerceAtLeast(0.0) / maxV * plotH).toFloat())
                        }
                        for (k in 0 until pts.size - 1) {
                            canvas.drawLine(pts[k].first, pts[k].second, pts[k + 1].first, pts[k + 1].second, p)
                        }
                        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                        pts.forEach { (px, py) -> canvas.drawCircle(px, py, 2.2f, dot) }
                    }
                    else -> Unit
                }
            }
            c.labels.forEachIndexed { gi, label ->
                draw(layout(label, axisPaint, groupW - 2f, Layout.Alignment.ALIGN_CENTER, maxLines = 1), plotX + gi * groupW + 1f, baseY + 3f)
            }
            y = baseY + 16f
            if (seriesCount > 1) {
                var lx = if (meta.rtl) MARGIN + CONTENT_W else MARGIN
                c.series.forEachIndexed { si, series ->
                    val color = SERIES_COLORS[si % SERIES_COLORS.size]
                    val chip = Paint().apply { this.color = color }
                    val text = layout(series.name, legendPaint, 130f, maxLines = 1)
                    val w = min(text.width.toFloat(), 130f) + 16f
                    val cx = if (meta.rtl) lx - w else lx
                    canvas.drawRect(cx, y + 2f, cx + 8f, y + 10f, chip)
                    draw(text, cx + 12f, y)
                    lx = if (meta.rtl) lx - w - 10f else lx + w + 10f
                }
                y += 15f
            }
        }

        fun donut(c: ReportChart) {
            val values = c.series.first().values
            val fractions = PdfLayoutPlanner.donutFractions(values)
            if (fractions.isEmpty()) {
                y += 20f
                return
            }
            val ringR = 52f
            val thickness = 20f
            val plotH = maxOf(140f, c.labels.size * 15f)
            val cy = y + plotH / 2f
            val cx = if (meta.rtl) MARGIN + CONTENT_W - ringR - 14f else MARGIN + ringR + 14f
            val rect = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
            var start = -90f
            fractions.forEachIndexed { i, f ->
                if (f > 0.0) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = thickness
                        color = SERIES_COLORS[i % SERIES_COLORS.size]
                    }
                    canvas.drawArc(rect, start, (f * 360.0).toFloat() - 0.8f, false, p)
                }
                start += (f * 360.0).toFloat()
            }
            val legendX = if (meta.rtl) MARGIN else MARGIN + 2 * ringR + 42f
            val legendW = CONTENT_W - 2 * ringR - 42f
            var ly = y + 4f
            c.labels.forEachIndexed { i, label ->
                if (i >= fractions.size) return@forEachIndexed
                val chip = Paint().apply { color = SERIES_COLORS[i % SERIES_COLORS.size] }
                val chipX = if (meta.rtl) legendX + legendW - 8f else legendX
                canvas.drawRect(chipX, ly + 2f, chipX + 8f, ly + 10f, chip)
                val pct = Formatters.number(fractions[i] * 100.0, meta.locale, 1) + " %"
                val textW = legendW - 64f
                val textX = if (meta.rtl) legendX + 52f else legendX + 12f
                val pctX = if (meta.rtl) legendX else legendX + 12f + textW + 4f
                draw(layout(label, legendPaint, textW, maxLines = 1), textX, ly)
                draw(layout(pct, legendPaint, 48f, Layout.Alignment.ALIGN_OPPOSITE, maxLines = 1), pctX, ly)
                ly += 15f
            }
            y += plotH + 6f
        }

        // ── Photos ───────────────────────────────────────────────────────────────────
        fun photos(items: List<ReportPhoto>) {
            val gap = 8f
            val boxW = (CONTENT_W - gap) / 2f
            val boxH = 150f
            var i = 0
            while (i < items.size) {
                val row = items.subList(i, min(i + 2, items.size))
                val bitmaps = row.map { photo(it.relativePath) }
                if (bitmaps.any { it != null }) {
                    val captions = row.map { item ->
                        item.caption?.takeIf { it.isNotBlank() }?.let { layout(it, kpiHintPaint, boxW, maxLines = 1) }
                    }
                    val h = boxH + 6f + (captions.filterNotNull().maxOfOrNull { it.height } ?: 0)
                    ensure(h + 6f)
                    row.forEachIndexed { j, _ ->
                        val bmp = bitmaps[j] ?: return@forEachIndexed
                        val x = if (meta.rtl) MARGIN + CONTENT_W - (j + 1) * boxW - j * gap else MARGIN + j * (boxW + gap)
                        canvas.drawRoundRect(RectF(x, y, x + boxW, y + boxH), 6f, 6f, boxPaint)
                        val scale = min((boxW - 8f) / bmp.width, (boxH - 8f) / bmp.height)
                        val dw = bmp.width * scale
                        val dh = bmp.height * scale
                        val dx = x + (boxW - dw) / 2f
                        val dy = y + (boxH - dh) / 2f
                        canvas.drawBitmap(bmp, null, RectF(dx, dy, dx + dw, dy + dh), bitmapPaint)
                        captions[j]?.let { draw(it, x, y + boxH + 3f) }
                    }
                    y += h + 6f
                }
                i += 2
            }
            y += 2f
        }

        fun photo(relativePath: String): Bitmap? {
            photoCache.get(relativePath)?.let { return it }
            val resolver = photoResolver ?: return null
            val file = runCatching { resolver(relativePath) }.getOrNull() ?: return null
            val bmp = runCatching { ReportPhotoLoader.load(file) }.getOrNull() ?: return null
            photoCache.put(relativePath, bmp)
            return bmp
        }

        // ── Signatures ───────────────────────────────────────────────────────────────
        fun signature(sig: ReportSignature) {
            val boxH = 92f
            ensure(30f + boxH + 10f)
            y += 6f
            y += draw(layout(meta.signatureTitle, titlePaint, CONTENT_W), MARGIN, y) + 8f
            val gap = 12f
            val boxW = (CONTENT_W - gap) / 2f
            val boxes = listOf(
                Triple(meta.establishedByLabel, sig.establishedByName, if (meta.rtl) MARGIN + boxW + gap else MARGIN),
                Triple(meta.receivedByLabel, sig.receivedByName, if (meta.rtl) MARGIN else MARGIN + boxW + gap),
            )
            boxes.forEach { (label, name, x) ->
                canvas.drawRoundRect(RectF(x, y, x + boxW, y + boxH), 6f, 6f, strokePaint)
                draw(layout(label, signatureLabelPaint, boxW - 16f, maxLines = 1), x + 8f, y + 8f)
                draw(layout(name?.takeIf { it.isNotBlank() } ?: "………………………………", signatureNamePaint, boxW - 16f, maxLines = 1), x + 8f, y + 24f)
                draw(layout(meta.signatureDateLabel + " : ………………………", metaPaint, boxW - 16f, maxLines = 1), x + 8f, y + boxH - 18f)
            }
            y += boxH + 10f
        }

        // ── Pré-mesure keepTogether (mêmes fonctions de mesure que le rendu) ─────────
        fun measureSection(s: ReportSection): Float {
            var h = 42f
            s.paragraphs.forEach { h += layout(it, paragraphPaint, CONTENT_W).height + 6f }
            s.callouts.forEach { c ->
                h += layout(c.title, calloutTitlePaint, CONTENT_W - 26f).height +
                    layout(c.message, calloutBodyPaint, CONTENT_W - 26f).height + 28f
            }
            if (s.kpis.isNotEmpty()) {
                val cols = PdfLayoutPlanner.gridColumns(CONTENT_W, 148f, 8f)
                val cardW = (CONTENT_W - 8f * (cols - 1)) / cols
                s.kpis.chunked(cols).forEach { row ->
                    h += row.maxOf { kpiLayouts(it, cardW - 20f).sum() } + 26f
                }
            }
            if (s.keyValues.isNotEmpty()) {
                val labelW = CONTENT_W * 0.42f
                val valueW = CONTENT_W - labelW - 10f
                s.keyValues.forEach { kv ->
                    h += maxOf(
                        layout(kv.label, labelPaint, labelW - 8f).height,
                        layout(kv.value, valuePaint, valueW - 8f).height,
                    ) + 6f
                }
                h += 6f
            }
            s.chart?.let { h += chartHeight(it) }
            s.table?.let { t ->
                val n = t.headers.size
                if (n > 0) {
                    val widths = PdfLayoutPlanner.columnWidths(CONTENT_W, t.weights, n)
                    val headH = (t.headers.mapIndexed { j, x -> layout(x, headPaint, widths[j] - 2 * PAD).height }.maxOrNull() ?: 0) + 2 * PAD
                    val rowsH = t.rows.sumOf { row ->
                        ((row.mapIndexed { j, c -> layout(c, cellPaint, widths.getOrElse(j) { CONTENT_W / n } - 2 * PAD).height }.maxOrNull() ?: 0) + 2 * PAD).toDouble()
                    }
                    h += headH + rowsH.toFloat() + 14f
                }
            }
            if (s.photos.isNotEmpty()) h += ((s.photos.size + 1) / 2) * 170f
            return h
        }
    }

    private companion object {
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN = 42f
        const val TOP = 46f
        const val CONTENT_W = PAGE_W - 2 * MARGIN
        const val BOTTOM = PAGE_H - 64f
        const val PAD = 4f
        const val TOC_ROW_H = 20f
        const val PHOTO_CACHE_BYTES = 32 * 1024 * 1024

        val GREEN = 0xFF2E7D32.toInt()
        val GREEN_DARK = 0xFF1B5E20.toInt()
        val GREEN_LIGHT = 0xFFE7F2E8.toInt()
        val EARTH = 0xFF795548.toInt()
        val AMBER = 0xFFB26A00.toInt()
        val AMBER_LIGHT = 0xFFFFF3E0.toInt()
        val RED = 0xFFBA1A1A.toInt()
        val RED_LIGHT = 0xFFFFDAD6.toInt()
        val INK = 0xFF1A1C19.toInt()
        val MUTED = 0xFF424940.toInt()
        val LINE = 0xFFC9CFC6.toInt()
        val ZEBRA = 0xFFF3F6F0.toInt()
        val SERIES_COLORS = intArrayOf(GREEN, EARTH, AMBER, 0xFF3E6B8C.toInt(), 0xFF6A4C93.toInt(), 0xFF00695C.toInt())
    }
}