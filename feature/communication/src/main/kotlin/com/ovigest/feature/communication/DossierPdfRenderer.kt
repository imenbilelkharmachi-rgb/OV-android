package com.ovigest.feature.communication

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

/**
 * LOT COMMUNICATION — rendu PDF framework (android.graphics.pdf.PdfDocument, aucune dépendance externe,
 * pattern module Rapports) avec PHOTOS intégrées et texte via StaticLayout :
 * shaping + bidi arabes gérés nativement (FIRSTSTRONG_LTR détecte la direction par paragraphe → RTL correct).
 * Mise en page en blocs libellé/valeur (esthétique InfoRow) : sûre en bidi, paginée A4.
 */
class DossierPdfRenderer @Inject constructor() {

    data class Outcome(val file: File, val pages: Int)

    private val pageW = 595
    private val pageH = 842
    private val margin = 36f
    private val contentW = pageW - 2 * margin.toInt()
    private val green = Color.rgb(0x2E, 0x7D, 0x32)

    private val titlePaint = TextPaint().apply { color = Color.WHITE; textSize = 17f; isFakeBoldText = true; isAntiAlias = true }
    private val sectionPaint = TextPaint().apply { color = green; textSize = 13f; isFakeBoldText = true; isAntiAlias = true }
    private val animalPaint = TextPaint().apply { color = Color.WHITE; textSize = 12.5f; isFakeBoldText = true; isAntiAlias = true }
    private val bodyPaint = TextPaint().apply { color = Color.rgb(0x21, 0x25, 0x21); textSize = 10.5f; isAntiAlias = true }
    private val smallPaint = TextPaint().apply { color = Color.rgb(0x6B, 0x74, 0x6B); textSize = 8.5f; isAntiAlias = true }
    private val linePaint = Paint().apply { color = Color.rgb(0xD8, 0xDE, 0xD8); strokeWidth = 0.8f }

    private lateinit var document: PdfDocument
    private lateinit var page: PdfDocument.Page
    private lateinit var canvas: Canvas
    private var y = 0f
    private var pageIndex = 0
    private lateinit var doc: DossierDocument

    fun render(document: DossierDocument, target: File): Outcome {
        doc = document
        this.document = PdfDocument()
        pageIndex = 0
        newPage()
        // Bandeau titre (première page)
        canvas.drawRect(margin, y, pageW - margin, y + 52f, Paint().apply { color = green })
        y += 8f
        drawBlock(doc.title, titlePaint, x = margin + 10f, width = contentW - 20)
        drawBlock(doc.generatedLine, TextPaint(titlePaint).apply { textSize = 9.5f; isFakeBoldText = false }, margin + 10f, contentW - 20)
        y += 12f

        for (animal in doc.animals) renderAnimal(animal)

        finishPage()
        val pages = this.document.pages.size
        FileOutputStream(target).use { this.document.writeTo(it) }
        this.document.close()
        return Outcome(target, pages)
    }

    private fun renderAnimal(a: DossierAnimal) {
        ensure(30f)
        canvas.drawRect(margin, y, pageW - margin, y + 22f, Paint().apply { color = green })
        val header = buildString {
            append(a.code)
            a.name?.takeIf { it.isNotBlank() }?.let { append(" — ").append(it) }
        }
        val saved = y
        y += 4f
        drawBlock(header, animalPaint, margin + 8f, contentW - 16, spacing = 0f)
        y = saved + 26f

        val c = doc.content
        val l = doc.labels
        if (c.identity) {
            section(l.identity)
            kv(l.code, a.code); kv(l.name, a.name); kv(l.earTag, a.earTag)
            kv(l.sex, a.sexLabel); kv(l.category, a.categoryLabel)
            kv(l.birth, a.birthDate); kv(l.status, a.lifeStatusLabel)
        }
        if (c.treatments) {
            section(l.treatments)
            if (a.treatments.isEmpty()) none()
            a.treatments.forEach { t ->
                val parts = buildList {
                    add(t.product)
                    t.dose?.let { add("${l.dose} : $it") }
                    t.routeLabel?.let { add("${l.route} : $it") }
                    if (t.waitMeatDays != null || t.waitMilkDays != null) {
                        add(String.format(doc.locale, l.wait, t.waitMeatDays ?: 0, t.waitMilkDays ?: 0))
                    }
                }
                bullet("${t.date} — ${parts.joinToString(" · ")}")
            }
        }
        if (c.vaccinations) {
            section(l.vaccinations)
            if (a.vaccinations.isEmpty()) none()
            a.vaccinations.forEach { v ->
                val next = v.nextDue?.let { " · " + String.format(doc.locale, l.nextDue, it) } ?: ""
                bullet("${v.date} — ${v.vaccine}$next")
            }
        }
        if (c.observations) {
            section(l.observations)
            if (a.observations.isEmpty()) none()
            a.observations.forEach { o -> bullet("${o.date} · ${o.typeLabel} — ${o.text}") }
        }
        if (c.notes && !a.notes.isNullOrBlank()) {
            section(l.notes)
            drawBlock(a.notes, bodyPaint, margin + 8f, contentW - 16)
        }
        if (c.photos && a.photos.isNotEmpty()) {
            section(l.photos)
            a.photos.forEach { photo -> drawPhoto(photo) }
        }
        y += 10f
    }

    private fun section(title: String) {
        ensure(26f)
        y += 6f
        drawBlock(title, sectionPaint, margin, contentW, spacing = 2f)
        canvas.drawLine(margin, y, pageW - margin, y, linePaint)
        y += 5f
    }

    private fun kv(label: String, value: String?) {
        if (value.isNullOrBlank()) return
        drawBlock("$label : $value", bodyPaint, margin + 8f, contentW - 16)
    }

    private fun bullet(text: String) = drawBlock("• $text", bodyPaint, margin + 8f, contentW - 16)

    private fun none() = drawBlock(doc.labels.none, smallPaint, margin + 8f, contentW - 16)

    private fun drawPhoto(photo: DossierPhoto) {
        val bmp = decode(photo.file) ?: return
        try {
            val maxW = contentW.toFloat()
            val maxH = 300f
            val scale = minOf(maxW / bmp.width, maxH / bmp.height, 1f)
            val w = bmp.width * scale
            val h = bmp.height * scale
            ensure(h + 24f)
            canvas.drawBitmap(bmp, null, android.graphics.RectF(margin + 8f, y, margin + 8f + w, y + h), null)
            y += h + 3f
            if (photo.caption.isNotBlank()) drawBlock(photo.caption, smallPaint, margin + 8f, contentW - 16)
            y += 6f
        } finally {
            bmp.recycle()
        }
    }

    /** Décodage borné (mémoire maîtrisée) + rotation EXIF (photos caméra portrait). */
    private fun decode(file: File): Bitmap? = runCatching {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val rotation = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rotation == 0f) raw else {
            val m = Matrix().apply { postRotate(rotation) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it != raw) raw.recycle() }
        }
    }.getOrNull()

    /** Texte via StaticLayout : wrapping + shaping arabe + bidi mixte, alignement normal (RTL auto). */
    private fun drawBlock(text: String, paint: TextPaint, x: Float, width: Int, spacing: Float = 4f) {
        if (text.isBlank()) return
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false)
            .build()
        ensure(layout.height.toFloat() + spacing)
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        y += layout.height + spacing
    }

    private fun ensure(height: Float) {
        if (y + height > pageH - 40f) {
            finishPage()
            newPage()
        }
    }

    private fun newPage() {
        pageIndex++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIndex).create())
        canvas = page.canvas
        y = margin
        if (pageIndex > 1) {
            drawBlock(doc.title, smallPaint, margin, contentW, spacing = 2f)
            canvas.drawLine(margin, y, pageW - margin, y, linePaint)
            y += 8f
        }
    }

    private fun finishPage() {
        canvas.drawLine(margin, pageH - 30f, pageW - margin, pageH - 30f, linePaint)
        val footer = doc.footer
        val fl = StaticLayout.Builder.obtain(footer, 0, footer.length, smallPaint, contentW / 2)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).build()
        canvas.save(); canvas.translate(margin, pageH - 24f); fl.draw(canvas); canvas.restore()
        val pageText = String.format(doc.locale, doc.pageLabel, pageIndex)
        val pl = StaticLayout.Builder.obtain(pageText, 0, pageText.length, smallPaint, contentW / 2)
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).build()
        canvas.save(); canvas.translate(margin + contentW / 2f, pageH - 24f); pl.draw(canvas); canvas.restore()
        document.finishPage(page)
    }
}