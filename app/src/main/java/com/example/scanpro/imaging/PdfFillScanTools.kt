package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.withContext
import android.annotation.SuppressLint

/**
 * Fill scanned forms (N8): finds the places to write on a flat (scanned) form, and writes what the user types there
 * as real text in the page content, in an embedded font, so it prints with the page and can be searched and copied.
 *
 * Finding works on a rendered page as plain luminance values (pure Kotlin, so tests can build forms without
 * rendering): dark horizontal and vertical strokes are collected from the binarised page, closed rectangles made of
 * them become boxes (small square ones are tick boxes), and long horizontal strokes with clear paper above them are
 * lines to write on. Everything is in normalised display coordinates (0..1 across and down the page as it is shown),
 * the frame of the page preview; writing maps them to the page's own coordinates with [PdfAnnotateTools.Shape], so
 * text lands right on turned pages and on pages whose crop box does not start at 0,0.
 */
object PdfFillScanTools {

    enum class FieldKind { LINE, BOX, CHECKBOX }

    /** A place to write: [left], [top], [right], [bottom] normalised. For a [FieldKind.LINE], [bottom] is the line. */
    data class FormField(val kind: FieldKind, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * W8-E: what a hand-placed stamp is. A [TICK] is also drawn when [FillEntry.tick] is set; a [DATE] or [INITIALS]
     * stamp is text. [NONE] is everything else: typed text, and the ticks that tick a box found on the form (a tap
     * on those takes them off again; a stamp is picked, moved, resized or deleted instead).
     */
    enum class Mark { NONE, TICK, CROSS, DOT, DATE, INITIALS }

    /** What is written on [page]: [text] in the area, or a tick when [tick]. Normalised display coordinates. */
    data class FillEntry(
        val page: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val text: String = "",
        val tick: Boolean = false,
        val mark: Mark = Mark.NONE
    ) {
        /** Placed by hand from the stamp row: can be moved and resized. */
        val isStamp: Boolean get() = mark != Mark.NONE
        /** Drawn as a shape rather than written as text. */
        val isShape: Boolean get() = tick || mark == Mark.CROSS || mark == Mark.DOT
        /** Something to write: a shape, or text that is not blank. */
        val hasContent: Boolean get() = isShape || text.isNotBlank()
    }

    /** Text is never written larger or smaller than this, in points. */
    const val MAX_FONT_PT = 16f
    const val MIN_FONT_PT = 6f
    /** The height (points) of text placed where there is no field. */
    const val FREE_TEXT_PT = 12f
    /** The width pages are rendered at for finding fields. */
    const val DETECT_WIDTH = 1200
    /** W8-E: a stamp's shortest side (points) is kept between these when it is resized. */
    const val STAMP_MIN_PT = 10f
    const val STAMP_MAX_PT = 96f
    /** A stamp's text may grow past [MAX_FONT_PT] when it is made bigger. */
    const val MAX_STAMP_FONT_PT = 48f

    // ------------------------------------------------------------------ finding

    private class Seg(val a0: Int, val a1: Int, var b0: Int, var b1: Int) {
        val length get() = a1 - a0 + 1
        val mid get() = (b0 + b1) / 2f
    }

    /** The fill-in places on [bitmap] (a page as it is shown). */
    fun detectFields(bitmap: Bitmap): List<FormField> {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val luma = IntArray(w * h) { i ->
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            val l = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
            (l * a + 255 * (255 - a)) / 255
        }
        return detectFields(luma, w, h)
    }

    /** The fill-in places on a page given as [luma] (0 black .. 255 white, row by row), normalised. */
    fun detectFields(luma: IntArray, width: Int, height: Int): List<FormField> {
        val threshold = PdfStraightenTools.otsu(luma, width * height).coerceIn(60, 200)
        val ink = BooleanArray(width * height) { luma[it] < threshold }
        val minBox = max(8, width / 110)
        val maxBoxSide = width / 25
        val minSide = max(10, width / 80)
        val minLine = max(40, width / 12)
        val tol = max(3, width / 250)
        val maxThick = max(3, width / 200)

        val horizontal = strokes(ink, width, height, horizontal = true, minRun = minBox, maxThick = maxThick)
        val vertical = strokes(ink, width, height, horizontal = false, minRun = minBox, maxThick = maxThick)

        val found = ArrayList<FormField>()
        val usedH = HashSet<Seg>()
        // Rectangles: a top and a bottom stroke of about the same span, joined by strokes at both ends.
        val byTop = horizontal.sortedBy { it.mid }
        for (i in byTop.indices) {
            val top = byTop[i]
            for (j in i + 1 until byTop.size) {
                val bottom = byTop[j]
                if (bottom.mid - top.mid < minBox - tol) continue
                if (abs(bottom.a0 - top.a0) > tol || abs(bottom.a1 - top.a1) > tol) continue
                val left = min(top.a0, bottom.a0)
                val right = max(top.a1, bottom.a1)
                fun side(x: Int) = vertical.any { v -> abs(v.mid - x) <= tol && v.a0 <= top.mid + tol && v.a1 >= bottom.mid - tol }
                if (!side(left) || !side(right)) continue
                val boxW = right - left
                val boxH = (bottom.mid - top.mid).toInt()
                // Letters such as o or D can look like tiny boxes: a box is at least about 5 points across, and
                // stands clear of other ink (a letter has its neighbours a pixel or two away).
                if (boxW < minSide || boxH < minSide) continue
                if (ring(ink, width, left, top.b0, right, bottom.b1, gap = 2, depth = tol + 2) > 0.15f) continue
                // The inside must be mostly empty paper (a label in a corner is fine).
                val inset = maxThick + 2
                if (density(ink, width, left + inset, top.b1 + inset, right - inset, bottom.b0 - inset) > 0.12f) break
                val square = boxW <= maxBoxSide && boxH <= maxBoxSide && abs(boxW - boxH) <= max(tol, boxW / 5)
                found += FormField(
                    if (square) FieldKind.CHECKBOX else FieldKind.BOX,
                    left.toFloat() / width, top.mid / height, right.toFloat() / width, bottom.mid / height
                )
                usedH += top
                usedH += bottom
                break
            }
        }
        // Lines to write on: long strokes, not part of a box, with paper above them.
        val lineHeight = max(12, width / 30)
        for (seg in horizontal) {
            if (seg in usedH || seg.length < minLine) continue
            if (found.any { f -> f.kind != FieldKind.LINE && seg.mid / height in (f.top - 0.003f)..(f.bottom + 0.003f) && seg.a0.toFloat() / width < f.right && seg.a1.toFloat() / width > f.left }) continue
            val above = density(ink, width, seg.a0, (seg.b0 - lineHeight).coerceAtLeast(0), seg.a1, seg.b0 - 2)
            if (above > 0.05f) continue
            found += FormField(FieldKind.LINE, seg.a0.toFloat() / width, (seg.b0 - lineHeight).coerceAtLeast(0).toFloat() / height, seg.a1.toFloat() / width, seg.mid / height)
        }
        return found.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** Share of ink in a band [depth] pixels wide around a rectangle, starting [gap] pixels outside it. */
    private fun ring(ink: BooleanArray, width: Int, x0: Int, y0: Int, x1: Int, y1: Int, gap: Int, depth: Int): Float {
        val height = ink.size / width
        var n = 0
        var dark = 0
        val ox0 = x0 - gap - depth
        val oy0 = y0 - gap - depth
        val ox1 = x1 + gap + depth
        val oy1 = y1 + gap + depth
        for (y in oy0.coerceAtLeast(0)..oy1.coerceAtMost(height - 1)) for (x in ox0.coerceAtLeast(0)..ox1.coerceAtMost(width - 1)) {
            if (x in (x0 - gap)..(x1 + gap) && y in (y0 - gap)..(y1 + gap)) continue
            n++
            if (ink[y * width + x]) dark++
        }
        return if (n == 0) 0f else dark.toFloat() / n
    }

    /** Share of ink pixels in a rectangle (pixel bounds, inclusive). */
    private fun density(ink: BooleanArray, width: Int, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        if (x1 <= x0 || y1 <= y0) return 0f
        val height = ink.size / width
        var n = 0
        var dark = 0
        for (y in y0.coerceAtLeast(0)..y1.coerceAtMost(height - 1)) for (x in x0.coerceAtLeast(0)..x1.coerceAtMost(width - 1)) {
            n++
            if (ink[y * width + x]) dark++
        }
        return if (n == 0) 0f else dark.toFloat() / n
    }

    /**
     * Straight dark strokes at least [minRun] long, along rows ([horizontal]) or columns, with runs in neighbouring
     * rows (columns) that cover about the same span merged into one stroke up to [maxThick] thick.
     */
    private fun strokes(ink: BooleanArray, width: Int, height: Int, horizontal: Boolean, minRun: Int, maxThick: Int): List<Seg> {
        val lines = if (horizontal) height else width
        val along = if (horizontal) width else height
        val done = ArrayList<Seg>()
        var open = ArrayList<Seg>()
        for (b in 0 until lines) {
            val next = ArrayList<Seg>()
            var a = 0
            while (a < along) {
                if (!ink[if (horizontal) b * width + a else a * width + b]) { a++; continue }
                val start = a
                // Allow one-pixel gaps, which scanned lines often have.
                while (a < along && (ink[if (horizontal) b * width + a else a * width + b] ||
                        (a + 1 < along && ink[if (horizontal) b * width + a + 1 else (a + 1) * width + b]))) a++
                val end = a - 1
                if (end - start + 1 >= minRun) {
                    val match = open.firstOrNull { s -> s.b1 == b - 1 && abs(s.a0 - start) <= 2 && abs(s.a1 - end) <= 2 }
                    if (match != null) {
                        val grown = Seg(min(match.a0, start), max(match.a1, end), match.b0, b)
                        open.remove(match)
                        next += grown
                    } else next += Seg(start, end, b, b)
                }
            }
            for (s in open) if (s.b1 - s.b0 + 1 <= maxThick) done += s
            open = next
        }
        for (s in open) if (s.b1 - s.b0 + 1 <= maxThick) done += s
        return done
    }

    // ------------------------------------------------------------------ writing

    /** Where an entry's text goes: font size (points) and the baseline's start, normalised. */
    data class TextPlacement(
        val size: Float,
        val x: Float,
        val baseline: Float,
        /** True when the text is still wider than its box at the smallest size (B06): it runs past the box's edge. */
        val overflow: Boolean = false
    )

    /** The size and baseline of [entry]'s text on a page shown [pageW] x [pageH] points, using [font]'s widths. */
    fun placement(entry: FillEntry, pageW: Float, pageH: Float, widthOf: (String) -> Float): TextPlacement {
        val boxH = (entry.bottom - entry.top) * pageH
        val boxW = (entry.right - entry.left) * pageW
        var size = (boxH * 0.7f).coerceIn(MIN_FONT_PT, if (entry.isStamp) MAX_STAMP_FONT_PT else MAX_FONT_PT)
        val unit = widthOf(entry.text) // width at 1 pt
        if (unit > 0f && unit * size > boxW * 0.96f) size = (boxW * 0.96f / unit).coerceAtLeast(MIN_FONT_PT)
        val pad = min(2f, boxW * 0.02f) / pageW
        // On a line the text sits just above it; in a box it is centred.
        val baselinePt = entry.bottom * pageH - if (boxH > size * 2.2f) (boxH - size) / 2f - size * 0.1f else max(boxH * 0.18f, size * 0.22f)
        val overflow = unit > 0f && unit * size > boxW * 0.96f + 0.01f
        return TextPlacement(size, entry.left + pad, baselinePt / pageH, overflow)
    }

    /** What a fill wrote (B06, B07): entries written, answers that run past their box, and characters left out. */
    data class FillReport(val written: Int, val overflowing: Int, val droppedChars: Int)

    /** Fonts to write with, in order of preference; each is asked whether it can write the text. */
    fun interface FontSource {
        fun fonts(doc: PDDocument): List<PDFont>
    }

    /** The app's own Roboto, then any device fonts that cover other scripts (Devanagari, Tamil, Telugu and others). */
    class DeviceFonts(private val context: Context) : FontSource {
        // res/font files are plain TrueType files, read as raw resources (as CarriedFonts does).
        @SuppressLint("ResourceType")
        override fun fonts(doc: PDDocument): List<PDFont> {
            val out = ArrayList<PDFont>()
            runCatching { context.resources.openRawResource(R.font.roboto_regular).use { out += PDType0Font.load(doc, it, true) } }
            for (path in SYSTEM_FONTS) {
                val file = File(path)
                if (file.canRead()) runCatching { out += PDType0Font.load(doc, file) }
            }
            return out
        }
    }

    private val SYSTEM_FONTS = listOf(
        "/system/fonts/NotoSansDevanagari-Regular.ttf",
        "/system/fonts/NotoSansTamil-Regular.ttf",
        "/system/fonts/NotoSansTelugu-Regular.ttf",
        "/system/fonts/NotoSansKannada-Regular.ttf",
        "/system/fonts/NotoSansMalayalam-Regular.ttf",
        "/system/fonts/NotoSans-Regular.ttf"
    )

    private fun canWrite(font: PDFont, text: String) = runCatching { font.encode(text); true }.getOrDefault(false)

    /** Writes [entries] into [doc]'s pages as text and ticks; returns how many were written. */
    internal fun writeEntries(doc: PDDocument, entries: List<FillEntry>, source: FontSource, shaper: PdfTextEditor.Shaper? = null): Int =
        writeEntriesReport(doc, entries, source, shaper).written

    internal fun writeEntriesReport(doc: PDDocument, entries: List<FillEntry>, source: FontSource, shaper: PdfTextEditor.Shaper? = null): FillReport {
        val fonts by lazy { source.fonts(doc) }
        var written = 0
        var overflowing = 0
        var dropped = 0
        for ((pageIndex, items) in entries.groupBy { it.page }) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(pageIndex)
            val shape = PdfAnnotateTools.Shape.of(page)
            val pageW = shape.displayWidth
            val pageH = shape.displayHeight
            val angle = Math.toRadians(shape.rotation.toDouble())
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                for (item in items) {
                    if (item.isShape) {
                        when {
                            item.tick -> drawTick(cs, shape, item)
                            item.mark == Mark.CROSS -> drawCross(cs, shape, item)
                            else -> drawDot(cs, shape, item)
                        }
                        written++
                        continue
                    }
                    val text = item.text.replace(Regex("\\s+"), " ").trim()
                    if (text.isEmpty()) continue
                    // Hindi, Tamil and the other scripts joined by shaping are drawn as outlines from the phone's own
                    // fonts: PDFBox writes letters without shaping, so vowel signs and conjuncts landed in the wrong
                    // places although the preview looked right (review of F306).
                    if (shaper != null && PdfTextEditor.needsShaping(text) && drawShaped(cs, shape, item, text, pageW, pageH, c, s, shaper)) {
                        written++
                        continue
                    }
                    val font = fonts.firstOrNull { canWrite(it, text) } ?: fonts.firstOrNull()
                    // Text no listed font can write in full (a symbol, an emoji) is drawn from the phone's own fonts
                    // as outlines first (B07); only what that cannot draw either is left out, and counted.
                    if ((font == null || !canWrite(font, text)) && shaper != null && drawShaped(cs, shape, item, text, pageW, pageH, c, s, shaper)) {
                        written++
                        continue
                    }
                    if (font == null) { dropped += text.count { !it.isWhitespace() }; continue }
                    val writable = if (canWrite(font, text)) text else text.filter { ch -> canWrite(font, ch.toString()) }
                    dropped += text.count { !it.isWhitespace() } - writable.count { !it.isWhitespace() }
                    if (writable.isBlank()) continue
                    val at = placement(item, pageW, pageH) { runCatching { font.getStringWidth(it) / 1000f }.getOrDefault(0f) }
                    if (at.overflow) overflowing++
                    val (ux, uy) = shape.toUser(at.x, at.baseline)
                    cs.setNonStrokingColor(INK_RED, INK_GREEN, INK_BLUE)
                    cs.beginText()
                    cs.setFont(font, at.size)
                    // Upright as the page is shown: turned by the page's own /Rotate.
                    cs.setTextMatrix(Matrix(c, s, -s, c, ux, uy))
                    cs.showText(writable)
                    cs.endText()
                    written++
                }
            }
        }
        return FillReport(written, overflowing, dropped)
    }

    /**
     * [text] as filled outlines at [item]'s place, upright as the page is shown; false when the shaper gave no outline
     * (the font path is then used, as before).
     */
    private fun drawShaped(
        cs: PDPageContentStream, shape: PdfAnnotateTools.Shape, item: FillEntry, text: String,
        pageW: Float, pageH: Float, c: Float, s: Float, shaper: PdfTextEditor.Shaper
    ): Boolean {
        val outline = runCatching { shaper.outline(text, PdfTextEditor.Family.SANS, false, false) }.getOrDefault(emptyList())
        if (outline.isEmpty()) return false
        val at = placement(item, pageW, pageH) { runCatching { shaper.width(it, PdfTextEditor.Family.SANS, false, false) }.getOrDefault(0f) }
        val (ux, uy) = shape.toUser(at.x, at.baseline)
        cs.saveGraphicsState()
        cs.setNonStrokingColor(INK_RED, INK_GREEN, INK_BLUE)
        cs.transform(Matrix(c * at.size, s * at.size, -s * at.size, c * at.size, ux, uy))
        for (contour in outline) {
            cs.moveTo(contour[0], contour[1])
            var i = 2
            while (i + 1 < contour.size) {
                cs.lineTo(contour[i], contour[i + 1])
                i += 2
            }
            cs.closePath()
        }
        cs.fill()
        cs.restoreGraphicsState()
        return true
    }

    /** The editor's ink (0xFF1A237E, a dark pen blue): what is typed and ticked is saved in the colour it was shown in. */
    private const val INK_RED = 0x1A / 255f
    private const val INK_GREEN = 0x23 / 255f
    private const val INK_BLUE = 0x7E / 255f

    /** A tick drawn inside [item]'s box, in the editor's ink. */
    private fun drawTick(cs: PDPageContentStream, shape: PdfAnnotateTools.Shape, item: FillEntry) {
        val w = item.right - item.left
        val h = item.bottom - item.top
        val pts = listOf(0.2f to 0.55f, 0.42f to 0.78f, 0.82f to 0.22f).map { (fx, fy) -> shape.toUser(item.left + w * fx, item.top + h * fy) }
        val sidePt = min(w * shape.displayWidth, h * shape.displayHeight)
        cs.setStrokingColor(INK_RED, INK_GREEN, INK_BLUE)
        cs.setLineWidth((sidePt * 0.12f).coerceIn(0.8f, 3f))
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        cs.moveTo(pts[0].first, pts[0].second)
        cs.lineTo(pts[1].first, pts[1].second)
        cs.lineTo(pts[2].first, pts[2].second)
        cs.stroke()
    }

    /** A cross drawn inside [item]'s box, in the editor's ink: two strokes from corner to corner, a little inside it. */
    private fun drawCross(cs: PDPageContentStream, shape: PdfAnnotateTools.Shape, item: FillEntry) {
        val w = item.right - item.left
        val h = item.bottom - item.top
        fun at(fx: Float, fy: Float) = shape.toUser(item.left + w * fx, item.top + h * fy)
        val sidePt = min(w * shape.displayWidth, h * shape.displayHeight)
        cs.setStrokingColor(INK_RED, INK_GREEN, INK_BLUE)
        cs.setLineWidth((sidePt * 0.12f).coerceIn(0.8f, 4f))
        cs.setLineCapStyle(1)
        for ((a, b) in listOf((0.24f to 0.24f) to (0.76f to 0.76f), (0.76f to 0.24f) to (0.24f to 0.76f))) {
            val from = at(a.first, a.second)
            val to = at(b.first, b.second)
            cs.moveTo(from.first, from.second)
            cs.lineTo(to.first, to.second)
            cs.stroke()
        }
    }

    /** A filled dot in the middle of [item]'s box, in the editor's ink. */
    private fun drawDot(cs: PDPageContentStream, shape: PdfAnnotateTools.Shape, item: FillEntry) {
        val w = item.right - item.left
        val h = item.bottom - item.top
        val radiusPt = min(w * shape.displayWidth, h * shape.displayHeight) * 0.3f
        val rx = radiusPt / shape.displayWidth
        val ry = radiusPt / shape.displayHeight
        val cx = item.left + w / 2f
        val cy = item.top + h / 2f
        val k = 0.5523f
        // Four curves, in display coordinates, mapped to the page's own so a turned page draws a round dot too.
        fun p(dx: Float, dy: Float) = shape.toUser(cx + dx, cy + dy)
        val start = p(rx, 0f)
        cs.setNonStrokingColor(INK_RED, INK_GREEN, INK_BLUE)
        cs.moveTo(start.first, start.second)
        val curves = listOf(
            listOf(rx to k * ry, k * rx to ry, 0f to ry),
            listOf(-k * rx to ry, -rx to k * ry, -rx to 0f),
            listOf(-rx to -k * ry, -k * rx to -ry, 0f to -ry),
            listOf(k * rx to -ry, rx to -k * ry, rx to 0f)
        )
        for (c in curves) {
            val a = p(c[0].first, c[0].second); val b = p(c[1].first, c[1].second); val e = p(c[2].first, c[2].second)
            cs.curveTo(a.first, a.second, b.first, b.second, e.first, e.second)
        }
        cs.closePath()
        cs.fill()
    }

    // ------------------------------------------------------------------ stamps (W8-E)

    /**
     * The area of a stamp placed at ([x], [y]) (normalised): a square of [sidePt] points, centred on the tap and
     * kept on the page, as left, top, right, bottom. A tick, cross or dot is given the same size.
     */
    fun shapeStampArea(x: Float, y: Float, pageW: Float, pageH: Float, sidePt: Float = FREE_TEXT_PT * 1.2f): List<Float> =
        centred(x, y, sidePt / pageW, sidePt / pageH)

    /** The area of a text stamp ([text] at [fontPt] points) centred on ([x], [y]); wide enough that the text is not shrunk. */
    fun textStampArea(x: Float, y: Float, text: String, pageW: Float, pageH: Float, fontPt: Float = FREE_TEXT_PT): List<Float> {
        val widthPt = (text.length * fontPt * 0.62f + 4f).coerceAtLeast(fontPt * 2f)
        return centred(x, y, (widthPt / pageW).coerceAtMost(1f), (fontPt * 1.43f / pageH).coerceAtMost(1f))
    }

    private fun centred(x: Float, y: Float, w: Float, h: Float): List<Float> {
        val hw = (w / 2f).coerceAtMost(0.5f)
        val hh = (h / 2f).coerceAtMost(0.5f)
        // Moved, not cut, at an edge, so the stamp keeps its shape.
        val cx = x.coerceIn(hw, 1f - hw)
        val cy = y.coerceIn(hh, 1f - hh)
        return listOf(cx - hw, cy - hh, cx + hw, cy + hh)
    }

    /** [entry] moved by ([dx], [dy]) (normalised), kept on the page. */
    fun movedBy(entry: FillEntry, dx: Float, dy: Float): FillEntry {
        val w = entry.right - entry.left
        val h = entry.bottom - entry.top
        val left = (entry.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val top = (entry.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return entry.copy(left = left, top = top, right = left + w, bottom = top + h)
    }

    /**
     * [entry] scaled by [factor] about its centre, its shorter side kept between [STAMP_MIN_PT] and [STAMP_MAX_PT]
     * points and the whole of it on the page ([pageW] x [pageH] points).
     */
    fun resizedBy(entry: FillEntry, factor: Float, pageW: Float, pageH: Float): FillEntry {
        val w = entry.right - entry.left
        val h = entry.bottom - entry.top
        val shortPt = min(w * pageW, h * pageH)
        if (shortPt <= 0f) return entry
        val scale = (shortPt * factor).coerceIn(STAMP_MIN_PT, STAMP_MAX_PT) / shortPt
        val nw = (w * scale).coerceAtMost(1f)
        val nh = (h * scale).coerceAtMost(1f)
        val area = centred((entry.left + entry.right) / 2f, (entry.top + entry.bottom) / 2f, nw, nh)
        return entry.copy(left = area[0], top = area[1], right = area[2], bottom = area[3])
    }

    /**
     * R5-c (E15): [area] (left, top, right, bottom) fitted to the detected [field], so a stamp dropped on a field box
     * takes that box's size: a box or tick box is filled (aspect kept, so a cross stays square and a date stays one
     * line), a line only shrinks the stamp to its width and sits it on the line. The short side stays within
     * [STAMP_MIN_PT] and [STAMP_MAX_PT]; the result is centred on the field and kept on the page.
     */
    fun fitToField(area: List<Float>, field: FormField, pageW: Float, pageH: Float): List<Float> {
        val aw = area[2] - area[0]
        val ah = area[3] - area[1]
        val fw = field.right - field.left
        val fh = field.bottom - field.top
        if (aw <= 0f || ah <= 0f || fw <= 0f) return area
        var scale = if (field.kind == FieldKind.LINE) minOf(1f, fw / aw) else minOf(fw / aw, fh / ah)
        val shortPt = min(aw * pageW, ah * pageH)
        scale = (shortPt * scale).coerceIn(STAMP_MIN_PT, STAMP_MAX_PT) / shortPt
        val nw = (aw * scale).coerceAtMost(1f)
        val nh = (ah * scale).coerceAtMost(1f)
        val cx = (field.left + field.right) / 2f
        val cy = if (field.kind == FieldKind.LINE) field.bottom - nh / 2f else (field.top + field.bottom) / 2f
        return centred(cx, cy, nw, nh)
    }

    /** Today's date as the phone's date format writes it (a short numeric date in the user's locale by default). */
    fun dateText(millis: Long, format: java.text.DateFormat): String = format.format(java.util.Date(millis))

    /** The first letters of up to three words of [name], in capitals ("Asha R. Menon" gives "ARM"); empty for a blank name. */
    fun initialsOf(name: String): String =
        name.trim().split(Regex("[\\s.]+")).filter { it.isNotEmpty() }.take(3)
            .joinToString("") { word ->
                val letters = java.text.BreakIterator.getCharacterInstance()
                letters.setText(word)
                word.substring(0, letters.next().coerceAtLeast(1)).uppercase()
            }

    /** Writes a copy of the PDF at [uri] with [entries] written into its pages. */
    suspend fun fillPdf(
        context: Context,
        uri: Uri,
        entries: List<FillEntry>,
        outputFile: File,
        source: FontSource = DeviceFonts(context),
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val wanted = entries.filter { it.hasContent }
        userRequire(wanted.isNotEmpty(), R.string.fill_scan_err_none)
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "fillscan_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (pages, report) = PdfToolsEngine.loadPdf(temp).use { doc ->
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 2, AppStrings.get(R.string.fill_scan_progress))
                val report = writeEntriesReport(doc, wanted, source, PhoneTextShaper)
                onProgress(2, 2, AppStrings.get(R.string.fill_scan_progress))
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to report
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = listOfNotNull(
                    AppStrings.plural(R.plurals.fill_scan_done, report.written, report.written),
                    report.overflowing.takeIf { it > 0 }?.let { AppStrings.plural(R.plurals.fill_scan_note_overflow, it, it) },
                    report.droppedChars.takeIf { it > 0 }?.let { AppStrings.plural(R.plurals.fill_scan_note_dropped, it, it) }
                ).joinToString(" ")
            )
        } finally {
            temp.delete()
        }
    }

    /** The field (index into [fields]) at normalised point [x], [y], allowing a little reach; -1 for none. */
    fun fieldAt(fields: List<FormField>, x: Float, y: Float, reach: Float = 0.01f): Int {
        var best = -1
        var bestArea = Float.MAX_VALUE
        fields.forEachIndexed { i, f ->
            if (x >= f.left - reach && x <= f.right + reach && y >= f.top - reach && y <= f.bottom + reach) {
                val area = (f.right - f.left) * (f.bottom - f.top)
                if (area < bestArea) { bestArea = area; best = i }
            }
        }
        return best
    }
}
