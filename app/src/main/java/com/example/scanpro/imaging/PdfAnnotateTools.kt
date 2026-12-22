package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.Calendar
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tom_roush.pdfbox.pdmodel.PDResources

/**
 * Annotate PDF (F297): highlights, underlines, strike-throughs, freehand ink, rectangles, arrows and sticky notes,
 * written as real PDF annotations (with appearance streams) that other readers show and can edit or remove.
 *
 * Everything the editor hands over is in normalised display coordinates: 0..1 across and down the page as it is shown
 * (its crop box, turned by /Rotate), the same frame the rendered preview uses. The engine maps them to the page's own
 * coordinates, so placement is right on turned pages and on pages whose crop box does not start at 0,0.
 */
object PdfAnnotateTools {

    enum class Kind { HIGHLIGHT, UNDERLINE, STRIKEOUT, INK, RECTANGLE, ARROW, NOTE, ELLIPSE, LINE, TEXTBOX }

    /**
     * One annotation on [page]. [points] by kind, all normalised display coordinates:
     * text markup: one rectangle (left, top, right, bottom) per line; [Kind.INK]: x, y pairs of one stroke;
     * [Kind.RECTANGLE], [Kind.ELLIPSE] and [Kind.TEXTBOX]: left, top, right, bottom; [Kind.ARROW] and [Kind.LINE]: start
     * x, y, end x, y; [Kind.NOTE]: x, y of the icon's centre. [colour] is ARGB (a text box's text colour); [width] is the
     * stroke width in points; [text] is a note's or text box's contents (or the words marked).
     *
     * [fontSize] (points) is a text box's text size. [source] is -1 for an annotation made in this session; for one the
     * file already had it is that annotation's position in its page's /Annots, so saving replaces it rather than adding
     * a second one. [removed] marks an annotation the file had that the user deleted; it is drawn and counted nowhere and
     * only tells the writer to take the original out.
     */
    data class PageAnnotation(
        val page: Int,
        val kind: Kind,
        val colour: Int,
        val width: Float,
        val points: List<Float>,
        val text: String = "",
        val fontSize: Float = 0f,
        val source: Int = -1,
        val removed: Boolean = false
    )

    /**
     * An annotation already in the file, read back for display; [hasAppearance] when the page preview draws it.
     * [editable] is false for one this editor cannot rewrite without losing something (ink with several strokes, a
     * text box with a callout line): it is shown and kept, not selected.
     */
    data class ExistingAnnotation(val annotation: PageAnnotation, val hasAppearance: Boolean, val editable: Boolean = true)

    /** A word on a page and its box, in normalised display coordinates. */
    data class WordBox(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Highlights are see-through, so the words stay readable in every viewer. */
    const val HIGHLIGHT_OPACITY = 0.4f
    /** A sticky note's icon, in points. */
    const val NOTE_SIZE_PT = 20f
    /** How far (share of the page) a drag's ends may be from a word and still snap to the text. */
    private const val SNAP_REACH = 0.025f

    /** The PDF subtype of a text box; PDFBox 2.0 has no class for it. */
    const val SUB_TYPE_FREE_TEXT = "FreeText"
    /** A text box's text size when none is set, in points. */
    const val DEFAULT_FONT_SIZE_PT = 14f
    /** Space kept between a text box's edge and its text, in points. */
    private const val TEXT_PADDING_PT = 2f
    /** Line height as a multiple of the font size. */
    private const val LINE_SPACING = 1.2f

    internal fun fontSizeOf(item: PageAnnotation): Float = if (item.fontSize > 0f) item.fontSize else DEFAULT_FONT_SIZE_PT

    // ------------------------------------------------------------------ text boxes

    /**
     * A text box's text broken into [lines] to fit a box [widthPt] wide. [latin] when the PDF's built-in Helvetica can
     * write all of it as real text; otherwise (Hindi, Tamil, Telugu...) each line is drawn as a picture with the
     * phone's own font, as the other tools do. The editor draws these same lines, so what is shown is where the
     * lines break in the saved file.
     */
    class TextLayout(val lines: List<String>, val fontSize: Float, val latin: Boolean) {
        val lineHeight: Float get() = fontSize * LINE_SPACING
        val padding: Float get() = TEXT_PADDING_PT
        /** The box height the lines need, in points. */
        val heightPt: Float get() = lines.size * lineHeight + 2f * padding
    }

    /** [text] laid out at [fontSize] points in a box [widthPt] wide. */
    fun layoutText(text: String, fontSize: Float, widthPt: Float): TextLayout {
        val latin = text.isEmpty() || PdfTextImage.canEncode(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, text.replace('\n', ' '))
        val measure: (String) -> Float = if (latin) {
            { line -> com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.getStringWidth(line) / 1000f * fontSize }
        } else {
            { line -> PdfTextImage.widthPt(line, fontSize, bold = false) }
        }
        return TextLayout(wrapLines(text, (widthPt - 2f * TEXT_PADDING_PT).coerceAtLeast(fontSize), measure), fontSize, latin)
    }

    /**
     * [text] broken into lines no wider than [maxWidth] by [measure]: at the newlines the user typed, then at spaces; a
     * word wider than a line is broken between letters. An empty text is one empty line.
     */
    fun wrapLines(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            var line = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (measure(candidate) <= maxWidth) { line = candidate; continue }
                if (line.isNotEmpty()) { out += line; line = "" }
                // A word wider than the box: broken between letters (by code points, so no pair is cut in two).
                var rest = word
                while (rest.isNotEmpty() && measure(rest) > maxWidth) {
                    var cut = 0
                    var next = 0
                    while (next < rest.length) {
                        val end = rest.offsetByCodePoints(next, 1)
                        if (cut > 0 && measure(rest.substring(0, end)) > maxWidth) break
                        cut = end
                        next = end
                    }
                    out += rest.substring(0, cut)
                    rest = rest.substring(cut)
                }
                line = rest
            }
            out += line
        }
        return out
    }

    /** [item] with its box made tall enough for its text on a page [pageWidthPt] x [pageHeightPt]; never shorter than drawn. */
    fun fitTextBox(item: PageAnnotation, pageWidthPt: Float, pageHeightPt: Float): PageAnnotation {
        val p = item.points
        if (item.kind != Kind.TEXTBOX || p.size < 4 || pageWidthPt <= 0f || pageHeightPt <= 0f) return item
        val layout = layoutText(item.text, fontSizeOf(item), (p[2] - p[0]) * pageWidthPt)
        val bottom = maxOf(p[3], minOf(1f, p[1] + layout.heightPt / pageHeightPt))
        return if (bottom == p[3]) item else item.copy(points = listOf(p[0], p[1], p[2], bottom))
    }

    // ------------------------------------------------------------------ geometry

    /** A page as it is shown: its crop box turned clockwise by [rotation] degrees. */
    internal class Shape(val cropBox: PDRectangle, rotation: Int) {
        val rotation = ((rotation % 360) + 360) % 360
        val displayWidth: Float get() = if (rotation % 180 == 0) cropBox.width else cropBox.height
        val displayHeight: Float get() = if (rotation % 180 == 0) cropBox.height else cropBox.width

        /** A normalised display point as a point in the page's own (user space) coordinates. */
        fun toUser(nx: Float, ny: Float): Pair<Float, Float> {
            val dx = nx * displayWidth
            val dy = ny * displayHeight
            val x0 = cropBox.lowerLeftX
            val y0 = cropBox.lowerLeftY
            val w = cropBox.width
            val h = cropBox.height
            return when (rotation) {
                90 -> (x0 + dy) to (y0 + dx)
                180 -> (x0 + w - dx) to (y0 + dy)
                270 -> (x0 + w - dy) to (y0 + h - dx)
                else -> (x0 + dx) to (y0 + h - dy)
            }
        }

        /** A point relative to the crop box's lower-left corner as a normalised display point. */
        fun relativeToDisplay(rx: Float, ry: Float): Pair<Float, Float> {
            val w = cropBox.width
            val h = cropBox.height
            val (dx, dy) = when (rotation) {
                90 -> ry to rx
                180 -> (w - rx) to ry
                270 -> (h - ry) to (w - rx)
                else -> rx to (h - ry)
            }
            return dx / displayWidth to dy / displayHeight
        }

        /** A user-space point as a normalised display point. */
        fun toDisplay(ux: Float, uy: Float): Pair<Float, Float> = relativeToDisplay(ux - cropBox.lowerLeftX, uy - cropBox.lowerLeftY)

        companion object {
            fun of(page: PDPage) = Shape(page.cropBox, page.rotation)
        }
    }

    /** The kinds whose points are one box: left, top, right, bottom. */
    private fun isBox(kind: Kind) = kind == Kind.RECTANGLE || kind == Kind.ELLIPSE || kind == Kind.TEXTBOX

    /** The kinds whose points are one straight line: start x, y, end x, y. */
    private fun isLine(kind: Kind) = kind == Kind.ARROW || kind == Kind.LINE

    /** The smallest rectangle (left, top, right, bottom, normalised) holding [annotation]; for hit tests and selection. */
    fun bounds(annotation: PageAnnotation): FloatArray {
        val p = annotation.points
        if (annotation.kind == Kind.NOTE && p.size >= 2) {
            val half = 0.025f
            return floatArrayOf(p[0] - half, p[1] - half, p[0] + half, p[1] + half)
        }
        if (annotation.kind == Kind.HIGHLIGHT || annotation.kind == Kind.UNDERLINE || annotation.kind == Kind.STRIKEOUT ||
            isBox(annotation.kind)
        ) {
            var l = 1f; var t = 1f; var r = 0f; var b = 0f
            for (i in 0 until p.size / 4) {
                l = minOf(l, p[i * 4], p[i * 4 + 2]); r = maxOf(r, p[i * 4], p[i * 4 + 2])
                t = minOf(t, p[i * 4 + 1], p[i * 4 + 3]); b = maxOf(b, p[i * 4 + 1], p[i * 4 + 3])
            }
            return floatArrayOf(l, t, r, b)
        }
        var l = 1f; var t = 1f; var r = 0f; var b = 0f
        for (i in 0 until p.size / 2) {
            l = minOf(l, p[i * 2]); r = maxOf(r, p[i * 2])
            t = minOf(t, p[i * 2 + 1]); b = maxOf(b, p[i * 2 + 1])
        }
        return floatArrayOf(l, t, r, b)
    }

    /**
     * Which of [annotations] on [page] a tap at ([x], [y]) touches, the top-most first; -1 for none. Strokes and lines
     * count within [reach] of the line itself, not anywhere in their bounding box, so a tap inside a drawn circle of
     * ink does not pick it. Deleted ones ([PageAnnotation.removed]) are not there to touch.
     */
    fun hitTest(annotations: List<PageAnnotation>, page: Int, x: Float, y: Float, reach: Float = 0.02f): Int {
        for (i in annotations.indices.reversed()) {
            val a = annotations[i]
            if (a.page != page || a.removed) continue
            val hit = when (a.kind) {
                Kind.INK -> (0 until a.points.size / 2 - 1).any { s ->
                    segmentDistance(x, y, a.points[s * 2], a.points[s * 2 + 1], a.points[s * 2 + 2], a.points[s * 2 + 3]) <= reach
                } || (a.points.size == 2 && hypot(x - a.points[0], y - a.points[1]) <= reach)
                Kind.ARROW, Kind.LINE -> a.points.size >= 4 && segmentDistance(x, y, a.points[0], a.points[1], a.points[2], a.points[3]) <= reach
                Kind.RECTANGLE -> {
                    val (l, t, r, b) = bounds(a).toList()
                    val inside = x in l - reach..r + reach && y in t - reach..b + reach
                    val deep = x in l + reach..r - reach && y in t + reach..b - reach
                    inside && !deep
                }
                Kind.ELLIPSE -> {
                    val (l, t, r, b) = bounds(a).toList()
                    val rx = (r - l) / 2f
                    val ry = (b - t) / 2f
                    if (rx <= 1e-4f || ry <= 1e-4f) x in l - reach..r + reach && y in t - reach..b + reach
                    else {
                        val k = hypot((x - (l + r) / 2f) / rx, (y - (t + b) / 2f) / ry)
                        kotlin.math.abs(k - 1f) * minOf(rx, ry) <= reach
                    }
                }
                else -> {
                    val (l, t, r, b) = bounds(a).toList()
                    x in l - reach / 2..r + reach / 2 && y in t - reach / 2..b + reach / 2
                }
            }
            if (hit) return i
        }
        return -1
    }

    /**
     * The indexes in [annotations] of the ink strokes on [page] that the path [path] (x, y pairs, a finger dragged or
     * tapped with the eraser) touches, within [reach] of the stroke. Whole strokes only; other kinds are left alone.
     * Segments of the path are tested, not only its samples, so a fast drag cannot jump over a thin line.
     */
    fun inkTouchedBy(annotations: List<PageAnnotation>, page: Int, path: List<Float>, reach: Float = 0.015f): List<Int> {
        if (path.size < 2) return emptyList()
        val out = ArrayList<Int>()
        for ((i, a) in annotations.withIndex()) {
            if (a.page != page || a.removed || a.kind != Kind.INK || a.points.size < 2) continue
            val strokeSegments = maxOf(a.points.size / 2 - 1, 1)
            val pathSegments = maxOf(path.size / 2 - 1, 1)
            var touched = false
            loop@ for (s in 0 until strokeSegments) {
                val ax = a.points[s * 2]; val ay = a.points[s * 2 + 1]
                val bx = a.points.getOrElse(s * 2 + 2) { ax }; val by = a.points.getOrElse(s * 2 + 3) { ay }
                for (q in 0 until pathSegments) {
                    val cx = path[q * 2]; val cy = path[q * 2 + 1]
                    val dx = path.getOrElse(q * 2 + 2) { cx }; val dy = path.getOrElse(q * 2 + 3) { cy }
                    if (segmentsDistance(ax, ay, bx, by, cx, cy, dx, dy) <= reach) { touched = true; break@loop }
                }
            }
            if (touched) out += i
        }
        return out
    }

    /** The least distance between the segments A-B and C-D: zero when they cross. */
    private fun segmentsDistance(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float {
        fun side(px: Float, py: Float, qx: Float, qy: Float, rx: Float, ry: Float) = (qx - px) * (ry - py) - (qy - py) * (rx - px)
        val d1 = side(ax, ay, bx, by, cx, cy)
        val d2 = side(ax, ay, bx, by, dx, dy)
        val d3 = side(cx, cy, dx, dy, ax, ay)
        val d4 = side(cx, cy, dx, dy, bx, by)
        if (((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) && ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))) return 0f
        return minOf(
            minOf(segmentDistance(ax, ay, cx, cy, dx, dy), segmentDistance(bx, by, cx, cy, dx, dy)),
            minOf(segmentDistance(cx, cy, ax, ay, bx, by), segmentDistance(dx, dy, ax, ay, bx, by))
        )
    }

    // ------------------------------------------------------------------ moving and resizing

    /** The share of the page a box may shrink to when resized: smaller than this is a slip of the finger. */
    const val MIN_BOX_SHARE = 0.012f

    /** Whether the user may drag [kind]'s handles: notes and text markup (which follow the words) only move. */
    fun canResize(kind: Kind): Boolean = kind == Kind.INK || isBox(kind) || isLine(kind)

    /** [annotation] moved by ([dx], [dy]) (shares of the page), stopped at the page's edges so it never leaves it. */
    fun translate(annotation: PageAnnotation, dx: Float, dy: Float): PageAnnotation {
        val p = annotation.points
        // A note's icon may overhang the edge a little; its centre is what stays on the page.
        val b = if (annotation.kind == Kind.NOTE && p.size >= 2) floatArrayOf(p[0], p[1], p[0], p[1]) else bounds(annotation)
        fun limit(d: Float, low: Float, high: Float) = if (low > high) 0f else d.coerceIn(low, high)
        val mx = limit(dx, -b[0], 1f - b[2])
        val my = limit(dy, -b[1], 1f - b[3])
        return annotation.copy(points = p.mapIndexed { i, v -> v + if (i % 2 == 0) mx else my })
    }

    /**
     * The handles of [annotation] as x, y pairs: its two ends for a line or arrow (0 start, 1 end), its corners for
     * anything else that can be resized (0 top left, 1 top right, 2 bottom left, 3 bottom right). Empty when it cannot.
     */
    fun handles(annotation: PageAnnotation): List<Float> {
        if (!canResize(annotation.kind) || annotation.points.size < 2) return emptyList()
        if (isLine(annotation.kind)) return annotation.points.take(4)
        return corners(annotation)
    }

    /** The corners of [annotation]'s [bounds]: top left, top right, bottom left, bottom right, as x, y pairs. */
    internal fun corners(annotation: PageAnnotation): List<Float> {
        val (l, t, r, b) = bounds(annotation).toList()
        return listOf(l, t, r, t, l, b, r, b)
    }

    /**
     * [annotation] with handle [index] (see [handles]) dragged to ([x], [y]). A line end follows the point; a box,
     * ink stroke or text box keeps the opposite corner still and is stretched to the point, never smaller than
     * [MIN_BOX_SHARE]. A stroke is scaled point by point, so its shape is kept.
     */
    fun dragHandle(annotation: PageAnnotation, index: Int, x: Float, y: Float): PageAnnotation {
        val px = x.coerceIn(0f, 1f)
        val py = y.coerceIn(0f, 1f)
        if (isLine(annotation.kind)) {
            if (annotation.points.size < 4) return annotation
            val moved = annotation.points.toMutableList()
            moved[index * 2] = px; moved[index * 2 + 1] = py
            return annotation.copy(points = moved)
        }
        return if (canResize(annotation.kind)) dragCorner(annotation, index, x, y) else annotation
    }

    /** [annotation] with corner [index] (see [corners]) dragged to ([x], [y]), the opposite one kept still. */
    internal fun dragCorner(annotation: PageAnnotation, index: Int, x: Float, y: Float): PageAnnotation {
        val px = x.coerceIn(0f, 1f)
        val py = y.coerceIn(0f, 1f)
        val old = bounds(annotation)
        // The corner that stays: the one across from the handle.
        val fixedX = if (index % 2 == 0) old[2] else old[0]
        val fixedY = if (index < 2) old[3] else old[1]
        var nl = minOf(px, fixedX); var nr = maxOf(px, fixedX)
        var nt = minOf(py, fixedY); var nb = maxOf(py, fixedY)
        if (nr - nl < MIN_BOX_SHARE) { if (px < fixedX) nl = nr - MIN_BOX_SHARE else nr = nl + MIN_BOX_SHARE }
        if (nb - nt < MIN_BOX_SHARE) { if (py < fixedY) nt = nb - MIN_BOX_SHARE else nb = nt + MIN_BOX_SHARE }
        return withBounds(annotation, nl, nt, nr, nb)
    }

    /** [annotation] stretched so its [bounds] become the given box; a stroke's points are scaled into it. */
    fun withBounds(annotation: PageAnnotation, l: Float, t: Float, r: Float, b: Float): PageAnnotation {
        if (isBox(annotation.kind)) return annotation.copy(points = listOf(l, t, r, b))
        val old = bounds(annotation)
        val ow = old[2] - old[0]
        val oh = old[3] - old[1]
        val pts = annotation.points.mapIndexed { i, v ->
            if (i % 2 == 0) (if (ow < 1e-4f) (l + r) / 2f else l + (v - old[0]) / ow * (r - l))
            else (if (oh < 1e-4f) (t + b) / 2f else t + (v - old[1]) / oh * (b - t))
        }
        return annotation.copy(points = pts)
    }

    private fun segmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len = dx * dx + dy * dy
        val t = if (len <= 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /**
     * The lines of text a drag from ([sx], [sy]) to ([ex], [ey]) marks, as one rectangle per line (left, top, right,
     * bottom), with the words joined by spaces; null when either end is not near a word (the caller then marks the
     * dragged rectangle). Words are taken in reading order from the one at the start to the one at the end, as a text
     * selection is.
     */
    fun snapToWords(words: List<WordBox>, sx: Float, sy: Float, ex: Float, ey: Float): Pair<List<Float>, String>? {
        if (words.isEmpty()) return null
        fun nearest(x: Float, y: Float): Int? {
            var best = -1
            var bestDistance = Float.MAX_VALUE
            words.forEachIndexed { i, w ->
                val dx = maxOf(w.left - x, 0f, x - w.right)
                val dy = maxOf(w.top - y, 0f, y - w.bottom)
                val d = hypot(dx, dy)
                if (d < bestDistance) { bestDistance = d; best = i }
            }
            return best.takeIf { it >= 0 && bestDistance <= SNAP_REACH }
        }
        val a = nearest(sx, sy) ?: return null
        val b = nearest(ex, ey) ?: return null
        return markWords(words.subList(minOf(a, b), maxOf(a, b) + 1))
    }

    /** The words [chosen], next to each other in reading order, as one rectangle per line and their text. */
    internal fun markWords(chosen: List<WordBox>): Pair<List<Float>, String> {
        val rects = ArrayList<Float>()
        var line: FloatArray? = null
        fun flush() { line?.let { rects.addAll(it.toList()) }; line = null }
        for (w in chosen) {
            val current = line
            if (current != null) {
                val overlap = minOf(current[3], w.bottom) - maxOf(current[1], w.top)
                val smaller = minOf(current[3] - current[1], w.bottom - w.top)
                if (overlap >= smaller * 0.5f) {
                    current[0] = minOf(current[0], w.left); current[2] = maxOf(current[2], w.right)
                    current[1] = minOf(current[1], w.top); current[3] = maxOf(current[3], w.bottom)
                    continue
                }
                flush()
            }
            line = floatArrayOf(w.left, w.top, w.right, w.bottom)
        }
        flush()
        return rects to chosen.joinToString(" ") { it.text }
    }

    /**
     * A freehand stroke with the points that add nothing taken out (Ramer-Douglas-Peucker, [tolerance] as a share of
     * the page), so a long scribble does not become thousands of points. [points] are x, y pairs.
     */
    fun thin(points: List<Float>, tolerance: Float = 0.0015f): List<Float> {
        val n = points.size / 2
        if (n <= 2) return points.take(n * 2)
        val keep = BooleanArray(n)
        keep[0] = true; keep[n - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to n - 1)
        while (stack.isNotEmpty()) {
            val (from, to) = stack.removeLast()
            var worst = -1
            var worstDistance = 0f
            for (i in from + 1 until to) {
                val d = segmentDistance(points[i * 2], points[i * 2 + 1], points[from * 2], points[from * 2 + 1], points[to * 2], points[to * 2 + 1])
                if (d > worstDistance) { worstDistance = d; worst = i }
            }
            if (worst > 0 && worstDistance > tolerance) {
                keep[worst] = true
                stack.addLast(from to worst)
                stack.addLast(worst to to)
            }
        }
        val out = ArrayList<Float>()
        for (i in 0 until n) if (keep[i]) { out += points[i * 2]; out += points[i * 2 + 1] }
        return out
    }

    // ------------------------------------------------------------------ words

    /**
     * The words on page [index] of the PDF in [file], in reading order; empty for a page of pictures. Read for the
     * editor while the user waits, so on [Dispatchers.IO] rather than queued behind a tool job in [BackgroundWork.tools].
     */
    suspend fun pageWords(file: File, index: Int): List<WordBox> = withContext(Dispatchers.IO) {
        runCatching { PdfToolsEngine.openPdf(file).use { doc -> pageWords(doc, index) } }.getOrDefault(emptyList())
    }

    /** The words on page [index] of [doc], in reading order, with boxes as the page is shown. */
    internal fun pageWords(doc: PDDocument, index: Int): List<WordBox> {
        if (index !in 0 until doc.numberOfPages) return emptyList()
        val shape = Shape.of(doc.getPage(index))
        val words = ArrayList<WordBox>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                var run = ArrayList<TextPosition>()
                fun emit() {
                    if (run.isNotEmpty()) wordBox(run, shape)?.let(words::add)
                    run = ArrayList()
                }
                for (p in textPositions) {
                    if (p.unicode.isNullOrBlank()) emit() else run += p
                }
                emit()
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        runCatching { stripper.getText(doc) }
        return words
    }

    /** A word's box as the page is shown: each letter's corners, from a little below the baseline to the cap height. */
    private fun wordBox(run: List<TextPosition>, shape: Shape): WordBox? {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (position in run) {
            val m = position.textMatrix
            // The letter's height in page units, from the "up" side of its rendering matrix: fontSizeInPt leaves out
            // the page's scaling and adds the text's horizontal stretch (review of F297).
            val size = sqrt(m.shearX * m.shearX + m.scaleY * m.scaleY).takeIf { it > 0.01f } ?: (position.heightDir * 1.4f).coerceAtLeast(1f)
            val (ux, uy) = unit(m.scaleX, m.shearY) ?: (1f to 0f)
            val (vx, vy) = unit(m.shearX, m.scaleY) ?: (0f to 1f)
            val advance = position.widthDirAdj
            for ((along, across) in CORNERS) {
                val rx = m.translateX + ux * along * advance + vx * across * size
                val ry = m.translateY + uy * along * advance + vy * across * size
                val (dx, dy) = shape.relativeToDisplay(rx, ry)
                l = minOf(l, dx); r = maxOf(r, dx); t = minOf(t, dy); b = maxOf(b, dy)
            }
        }
        if (r <= l || b <= t) return null
        val text = run.joinToString("") { it.unicode.orEmpty() }
        return WordBox(text, l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    /** Corners of a letter: (share of its advance, share of the font size across the baseline). */
    private val CORNERS = listOf(0f to -0.22f, 1f to -0.22f, 0f to 0.85f, 1f to 0.85f)

    private fun unit(x: Float, y: Float): Pair<Float, Float>? {
        val len = sqrt(x * x + y * y)
        return if (len < 1e-6f) null else (x / len) to (y / len)
    }

    // ------------------------------------------------------------------ writing

    /** Writes a copy of the PDF at [uri] with [annotations] added; the file's own annotations are kept. */
    suspend fun annotatePdf(
        context: Context,
        uri: Uri,
        annotations: List<PageAnnotation>,
        outputFile: File,
        author: String,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(annotations.isNotEmpty(), R.string.annotate_err_none)
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "annot_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (pages, added) = PdfToolsEngine.loadPdf(temp).use { doc ->
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 2, AppStrings.get(R.string.annotate_progress))
                val added = writeAnnotations(doc, annotations, author, Calendar.getInstance())
                onProgress(2, 2, AppStrings.get(R.string.annotate_progress))
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to added
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.annotate_done, added, added)
            )
        } finally {
            temp.delete()
        }
    }

    /**
     * Writes [items] into [doc]'s pages as PDF annotations with appearance streams; returns how many were written.
     * An item that carries a [PageAnnotation.source] stands for an annotation the file already had: the original is
     * taken out (with its pop-up) and, unless the item is [PageAnnotation.removed], the item is written in its place;
     * an item identical to what the file has is left alone, untouched. Everything else the file has is kept.
     */
    internal fun writeAnnotations(doc: PDDocument, items: List<PageAnnotation>, author: String, now: Calendar): Int {
        // First what the user replaced or deleted. Indexes in /Annots are read before anything is added or taken out.
        val originals = HashMap<Pair<Int, Int>, PDAnnotation>()
        val leave = HashSet<Int>()
        val sourced = items.withIndex().filter { it.value.source >= 0 && it.value.page in 0 until doc.numberOfPages }
        for ((pageIndex, onPage) in sourced.groupBy { it.value.page }) {
            val page = doc.getPage(pageIndex)
            val list = runCatching { page.annotations }.getOrNull() ?: continue
            val shape = Shape.of(page)
            val drop = java.util.TreeSet<Int>(java.util.Collections.reverseOrder())
            for ((at, item) in onPage) {
                val original = list.getOrNull(item.source) ?: continue
                val same = !item.removed && runCatching { readOne(original, pageIndex, shape)?.copy(source = item.source) }.getOrNull() == item
                if (same) { leave += at; continue }
                originals[pageIndex to item.source] = original
                drop += item.source
            }
            if (drop.isEmpty()) continue
            // A removed annotation's pop-up window goes with it (found by position: COSArrayList removes by index). A
            // rewritten one keeps its pop-up: it is handed to the new annotation with the comment ([carryOver], M1).
            val deleted = onPage.filter { it.value.removed }.map { it.value.source }.toSet()
            val popups = drop.filter { it in deleted }.mapNotNull { runCatching { (list[it] as? PDAnnotationMarkup)?.popup?.cosObject }.getOrNull() }
            val withPopups = java.util.TreeSet<Int>(java.util.Collections.reverseOrder())
            withPopups += drop
            list.forEachIndexed { index, annotation -> if (popups.any { it === annotation.cosObject }) withPopups += index }
            for (index in withPopups) list.removeAt(index)
            page.annotations = list
        }
        var added = 0
        val rewritten = IdentityHashMap<COSDictionary, PDAnnotationMarkup>()
        for ((at, raw) in items.withIndex()) {
            if (raw.removed || at in leave || raw.page !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(raw.page)
            val shape = Shape.of(page)
            val item = if (raw.kind == Kind.TEXTBOX) fitTextBox(raw, shape.displayWidth, shape.displayHeight) else raw
            val annotation = build(item, shape, author, now) ?: continue
            originals[raw.page to raw.source]?.let { carryOver(it, annotation, item); rewritten[it.cosObject] = annotation }
            if (item.kind != Kind.TEXTBOX) runCatching { annotation.constructAppearances(doc) }
            if (annotation.appearance?.normalAppearance?.isStream != true) drawAppearance(doc, annotation, item, shape)
            val list = page.annotations
            list.add(annotation)
            page.annotations = list
            added++
        }
        val deleted = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        for (original in originals.values) if (original.cosObject !in rewritten) deleted += original.cosObject
        if (deleted.isNotEmpty() || rewritten.isNotEmpty()) runCatching { tidyAfter(doc, deleted, rewritten) }
        return added
    }

    /** Kinds whose comment the editor reads and edits as the item's own text ([readOne]); the others' is carried over. */
    private fun readsText(kind: Kind) = kind in setOf(Kind.HIGHLIGHT, Kind.UNDERLINE, Kind.STRIKEOUT, Kind.TEXTBOX, Kind.NOTE)

    private val RC = COSName.getPDFName("RC")
    private val POPUP = COSName.getPDFName("Popup")
    private val IRT = COSName.getPDFName("IRT")
    private val OBJ = COSName.getPDFName("Obj")
    private val OBJR = COSName.getPDFName("OBJR")
    private val STRUCT_PARENT = COSName.getPDFName("StructParent")
    private val RICH_MEDIA = COSName.getPDFName("RichMedia")
    /** The file an attachment comment holds. */
    private val FILE_SPEC = COSName.getPDFName("FS")

    /**
     * What a rewritten annotation keeps of the one it replaces: its author, date made, name, subject, pop-up, place in
     * the tagged PDF's structure and, for shapes and ink (whose comment the editor does not show), its comment. Rich text
     * goes with it only while the comment is unchanged, so it never shows words the user took out (M1).
     */
    private fun carryOver(original: PDAnnotation, rewritten: PDAnnotationMarkup, item: PageAnnotation) = runCatching {
        val from = original as? PDAnnotationMarkup
        from?.titlePopup?.let { rewritten.titlePopup = it }
        from?.creationDate?.let { rewritten.creationDate = it }
        original.annotationName?.let { rewritten.annotationName = it }
        val old = original.cosObject
        val new = rewritten.cosObject
        if (!readsText(item.kind)) old.getItem(COSName.CONTENTS)?.let { new.setItem(COSName.CONTENTS, it) }
        val same = (new.getString(COSName.CONTENTS) ?: "") == (old.getString(COSName.CONTENTS) ?: "")
        if (same) old.getItem(RC)?.let { new.setItem(RC, it) }
        old.getItem(COSName.SUBJ)?.let { new.setItem(COSName.SUBJ, it) }
        old.getItem(STRUCT_PARENT)?.let { new.setItem(STRUCT_PARENT, it) }
        (old.getDictionaryObject(POPUP) as? COSDictionary)?.let { popup ->
            new.setItem(POPUP, popup)
            popup.setItem(COSName.PARENT, new)
        }
    }

    /**
     * After originals were taken out ([deleted]) or replaced ([rewritten], original to new): nothing in the file keeps
     * what the user took out (M1). Replies (/IRT) to a deleted comment go with it, with their pop-ups; replies to a
     * rewritten one point at the new annotation. The tagged PDF's structure drops (or moves) its reference. Each original
     * left behind is emptied of its words and appearance, so a reference this misses carries nothing.
     */
    private fun tidyAfter(doc: PDDocument, deleted: MutableSet<COSDictionary>, rewritten: IdentityHashMap<COSDictionary, PDAnnotationMarkup>) {
        val pages = (0 until doc.numberOfPages).map { doc.getPage(it) }
        fun annotsOf(page: PDPage) = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray
        fun deref(base: COSBase?): COSBase? = if (base is COSObject) base.getObject() else base
        // Replies to replies too: until no more are found.
        var grew = true
        while (grew) {
            grew = false
            for (page in pages) for (entry in annotsOf(page) ?: continue) {
                val a = deref(entry) as? COSDictionary ?: continue
                if (a in deleted) continue
                val parent = deref(a.getItem(IRT)) as? COSDictionary ?: continue
                if (parent in deleted) { deleted += a; grew = true }
            }
        }
        // Their pop-ups (and any pop-up whose parent went) go too.
        for (page in pages) for (entry in annotsOf(page) ?: continue) {
            val a = deref(entry) as? COSDictionary ?: continue
            val parent = deref(a.getItem(COSName.PARENT)) as? COSDictionary
            if (a.getCOSName(COSName.SUBTYPE)?.name == "Popup" && parent != null && parent in deleted) deleted += a
        }
        for (a in deleted.toList()) (deref(a.getItem(POPUP)) as? COSDictionary)?.let { deleted += it }
        for (page in pages) {
            val annots = annotsOf(page) ?: continue
            var changed = false
            for (i in annots.size() - 1 downTo 0) {
                val a = deref(annots.get(i)) as? COSDictionary ?: continue
                if (a in deleted) { annots.remove(i); changed = true; continue }
                val parent = deref(a.getItem(IRT)) as? COSDictionary
                parent?.let { rewritten[it] }?.let { a.setItem(IRT, it.cosObject) }
                val popupOf = deref(a.getItem(COSName.PARENT)) as? COSDictionary
                popupOf?.let { rewritten[it] }?.let { a.setItem(COSName.PARENT, it.cosObject) }
            }
            if (changed) page.cosObject.setItem(COSName.ANNOTS, annots)
        }
        doc.documentCatalog.cosObject.getDictionaryObject(COSName.STRUCT_TREE_ROOT)?.let { restructure(it, deleted, rewritten) }
        for (a in deleted + rewritten.keys) scrub(a)
    }

    /** Takes [deleted] annotations' references out of the structure tree under [root] and points [rewritten] ones' at the new. */
    internal fun restructure(root: COSBase, deleted: Set<COSDictionary>, rewritten: IdentityHashMap<COSDictionary, PDAnnotationMarkup> = IdentityHashMap()) {
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        fun target(objr: COSDictionary): COSDictionary? {
            if (objr.getCOSName(COSName.TYPE) != OBJR) return null
            return (objr.getDictionaryObject(OBJ) as? COSDictionary)
        }
        /** Whether [kid] (an element's /K entry) is a reference to a deleted annotation, after re-pointing one to a rewritten one. */
        fun gone(kid: COSBase?): Boolean {
            val dict = (if (kid is COSObject) kid.getObject() else kid) as? COSDictionary ?: return false
            val obj = target(dict) ?: return false
            rewritten[obj]?.let { dict.setItem(OBJ, it.cosObject); return false }
            return obj in deleted
        }
        val stack = ArrayDeque<COSBase>()
        stack += root
        while (stack.isNotEmpty()) {
            val node = stack.removeLast().let { if (it is COSObject) it.getObject() else it } ?: continue
            if (!seen.add(node)) continue
            val element = node as? COSDictionary ?: continue
            when (val k = element.getDictionaryObject(COSName.K)) {
                is COSArray -> {
                    for (i in k.size() - 1 downTo 0) if (gone(k.get(i))) k.remove(i)
                    for (i in 0 until k.size()) k.get(i)?.let { stack += it }
                }
                is COSDictionary -> if (gone(k)) element.removeItem(COSName.K) else stack += k
                else -> Unit
            }
        }
    }

    /** Empties an annotation taken out of the page of its words, appearance, attached file and links, so any reference left carries nothing. */
    internal fun scrub(a: COSDictionary) {
        for (key in listOf(COSName.CONTENTS, RC, COSName.AP, POPUP, COSName.SUBJ, COSName.T, RICH_MEDIA, FILE_SPEC, IRT, COSName.PARENT)) a.removeItem(key)
    }

    private fun rgb(colour: Int): PDColor = PDColor(
        floatArrayOf(((colour shr 16) and 0xFF) / 255f, ((colour shr 8) and 0xFF) / 255f, (colour and 0xFF) / 255f),
        PDDeviceRGB.INSTANCE
    )

    private fun border(width: Float) = PDBorderStyleDictionary().apply { this.width = width }

    /** The page-space quad (upper-left, upper-right, lower-left, lower-right as the text reads) of a display rectangle. */
    private fun quad(shape: Shape, l: Float, t: Float, r: Float, b: Float): FloatArray {
        val (x1, y1) = shape.toUser(l, t)
        val (x2, y2) = shape.toUser(r, t)
        val (x3, y3) = shape.toUser(l, b)
        val (x4, y4) = shape.toUser(r, b)
        return floatArrayOf(x1, y1, x2, y2, x3, y3, x4, y4)
    }

    private fun boundsOf(xy: FloatArray, pad: Float = 0f): PDRectangle {
        var l = Float.MAX_VALUE; var b = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var t = -Float.MAX_VALUE
        for (i in 0 until xy.size / 2) {
            l = minOf(l, xy[i * 2]); r = maxOf(r, xy[i * 2]); b = minOf(b, xy[i * 2 + 1]); t = maxOf(t, xy[i * 2 + 1])
        }
        return PDRectangle(l - pad, b - pad, (r - l) + 2 * pad, (t - b) + 2 * pad)
    }

    private fun build(item: PageAnnotation, shape: Shape, author: String, now: Calendar): PDAnnotationMarkup? {
        val p = item.points
        val annotation: PDAnnotationMarkup = when (item.kind) {
            Kind.HIGHLIGHT, Kind.UNDERLINE, Kind.STRIKEOUT -> {
                if (p.size < 4) return null
                val quads = FloatArray(p.size / 4 * 8)
                for (i in 0 until p.size / 4) quad(shape, p[i * 4], p[i * 4 + 1], p[i * 4 + 2], p[i * 4 + 3]).copyInto(quads, i * 8)
                PDAnnotationTextMarkup(
                    when (item.kind) {
                        Kind.HIGHLIGHT -> PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT
                        Kind.UNDERLINE -> PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE
                        else -> PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT
                    }
                ).apply {
                    quadPoints = quads
                    rectangle = boundsOf(quads)
                    if (item.kind == Kind.HIGHLIGHT) constantOpacity = HIGHLIGHT_OPACITY
                    if (item.text.isNotBlank()) contents = item.text
                }
            }
            Kind.INK -> {
                if (p.size < 2) return null
                val path = FloatArray(p.size)
                for (i in 0 until p.size / 2) {
                    val (x, y) = shape.toUser(p[i * 2], p[i * 2 + 1])
                    path[i * 2] = x; path[i * 2 + 1] = y
                }
                PDAnnotationMarkup().apply {
                    cosObject.setName(COSName.SUBTYPE, PDAnnotationMarkup.SUB_TYPE_INK)
                    inkList = arrayOf(path)
                    borderStyle = border(item.width)
                    rectangle = boundsOf(path, item.width)
                }
            }
            Kind.RECTANGLE, Kind.ELLIPSE -> {
                if (p.size < 4) return null
                val corners = quad(shape, p[0], p[1], p[2], p[3])
                PDAnnotationSquareCircle(if (item.kind == Kind.ELLIPSE) PDAnnotationSquareCircle.SUB_TYPE_CIRCLE else PDAnnotationSquareCircle.SUB_TYPE_SQUARE).apply {
                    borderStyle = border(item.width)
                    // The stroke runs along the drawn edge: the rectangle grows by half a stroke each way (PDFBox's
                    // appearance then adds the same again as /RD, inside which the stroke is drawn).
                    rectangle = boundsOf(corners, item.width / 2f)
                }
            }
            Kind.ARROW, Kind.LINE -> {
                if (p.size < 4) return null
                val (x1, y1) = shape.toUser(p[0], p[1])
                val (x2, y2) = shape.toUser(p[2], p[3])
                val arrow = item.kind == Kind.ARROW
                PDAnnotationLine().apply {
                    line = floatArrayOf(x1, y1, x2, y2)
                    endPointEndingStyle = if (arrow) PDAnnotationLine.LE_OPEN_ARROW else PDAnnotationLine.LE_NONE
                    startPointEndingStyle = PDAnnotationLine.LE_NONE
                    borderStyle = border(item.width)
                    rectangle = boundsOf(floatArrayOf(x1, y1, x2, y2), if (arrow) item.width * 6f + 4f else item.width + 2f)
                }
            }
            Kind.TEXTBOX -> {
                if (p.size < 4) return null
                val corners = quad(shape, p[0], p[1], p[2], p[3])
                val (red, green, blue) = rgb(item.colour).components.let { Triple(it[0], it[1], it[2]) }
                PDAnnotationMarkup().apply {
                    cosObject.setName(COSName.SUBTYPE, SUB_TYPE_FREE_TEXT)
                    rectangle = boundsOf(corners)
                    contents = item.text
                    // The text colour and size, as a viewer that redraws the box reads them (no /C: that is the fill).
                    cosObject.setString(COSName.DA, "$red $green $blue rg /Helv ${fontSizeOf(item)} Tf")
                    borderStyle = border(0f)
                }
            }
            Kind.NOTE -> {
                if (p.size < 2) return null
                val (x, y) = shape.toUser(p[0], p[1])
                val half = NOTE_SIZE_PT / 2f
                PDAnnotationText().apply {
                    name = PDAnnotationText.NAME_NOTE
                    contents = item.text
                    rectangle = PDRectangle(x - half, y - half, NOTE_SIZE_PT, NOTE_SIZE_PT)
                }
            }
        }
        if (item.kind != Kind.TEXTBOX) annotation.color = rgb(item.colour)
        annotation.titlePopup = author
        annotation.creationDate = now
        annotation.setModifiedDate(now)
        annotation.annotationName = UUID.randomUUID().toString()
        annotation.isPrinted = true
        return annotation
    }

    /**
     * A plain appearance for a kind this PDFBox build left without one, so every viewer still shows it: the same
     * shapes the editor draws, in page space.
     */
    private fun drawAppearance(doc: PDDocument, annotation: PDAnnotation, item: PageAnnotation, shape: Shape) {
        val rect = annotation.rectangle ?: return
        val stream = PDAppearanceStream(doc).apply {
            bBox = PDRectangle(rect.lowerLeftX, rect.lowerLeftY, rect.width, rect.height)
            resources = PDResources()
        }
        val (r, g, b) = rgb(item.colour).components.let { Triple(it[0], it[1], it[2]) }
        PDPageContentStream(doc, stream).use { cs ->
            cs.setStrokingColor(r, g, b)
            cs.setNonStrokingColor(r, g, b)
            cs.setLineWidth(item.width.coerceAtLeast(0.5f))
            val p = item.points
            fun user(i: Int) = shape.toUser(p[i], p[i + 1])
            when (item.kind) {
                Kind.HIGHLIGHT -> {
                    val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = HIGHLIGHT_OPACITY }
                    cs.setGraphicsStateParameters(gs)
                    for (i in 0 until p.size / 4) {
                        val q = quad(shape, p[i * 4], p[i * 4 + 1], p[i * 4 + 2], p[i * 4 + 3])
                        cs.moveTo(q[0], q[1]); cs.lineTo(q[2], q[3]); cs.lineTo(q[6], q[7]); cs.lineTo(q[4], q[5]); cs.closePath()
                    }
                    cs.fill()
                }
                Kind.UNDERLINE, Kind.STRIKEOUT -> {
                    cs.setLineWidth(1f)
                    for (i in 0 until p.size / 4) {
                        val y = if (item.kind == Kind.UNDERLINE) p[i * 4 + 3] else (p[i * 4 + 1] + p[i * 4 + 3]) / 2f
                        val (ax, ay) = shape.toUser(p[i * 4], y)
                        val (bx, by) = shape.toUser(p[i * 4 + 2], y)
                        cs.moveTo(ax, ay); cs.lineTo(bx, by)
                    }
                    cs.stroke()
                }
                Kind.INK -> {
                    for (i in 0 until p.size / 2) {
                        val (x, y) = user(i * 2)
                        if (i == 0) cs.moveTo(x, y) else cs.lineTo(x, y)
                    }
                    cs.stroke()
                }
                Kind.RECTANGLE -> {
                    val q = quad(shape, p[0], p[1], p[2], p[3])
                    cs.moveTo(q[0], q[1]); cs.lineTo(q[2], q[3]); cs.lineTo(q[6], q[7]); cs.lineTo(q[4], q[5]); cs.closePath()
                    cs.stroke()
                }
                Kind.ELLIPSE -> {
                    val box = boundsOf(quad(shape, p[0], p[1], p[2], p[3]))
                    val rx = box.width / 2f
                    val ry = box.height / 2f
                    val cx = box.lowerLeftX + rx
                    val cy = box.lowerLeftY + ry
                    val kx = rx * KAPPA
                    val ky = ry * KAPPA
                    cs.moveTo(cx + rx, cy)
                    cs.curveTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry)
                    cs.curveTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy)
                    cs.curveTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry)
                    cs.curveTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy)
                    cs.closePath()
                    cs.stroke()
                }
                Kind.LINE -> {
                    val (x1, y1) = user(0)
                    val (x2, y2) = user(2)
                    cs.moveTo(x1, y1); cs.lineTo(x2, y2)
                    cs.stroke()
                }
                Kind.TEXTBOX -> drawTextBox(doc, cs, stream, item, shape)
                Kind.ARROW -> {
                    val (x1, y1) = user(0)
                    val (x2, y2) = user(2)
                    cs.moveTo(x1, y1); cs.lineTo(x2, y2)
                    val len = hypot(x2 - x1, y2 - y1).coerceAtLeast(1f)
                    val ux = (x2 - x1) / len
                    val uy = (y2 - y1) / len
                    val head = item.width * 4f + 4f
                    cs.moveTo(x2 - head * (ux - uy * 0.5f), y2 - head * (uy + ux * 0.5f)); cs.lineTo(x2, y2)
                    cs.lineTo(x2 - head * (ux + uy * 0.5f), y2 - head * (uy - ux * 0.5f))
                    cs.stroke()
                }
                Kind.NOTE -> {
                    cs.addRect(rect.lowerLeftX + 1f, rect.lowerLeftY + 1f, rect.width - 2f, rect.height - 2f)
                    cs.fill()
                }
            }
        }
        annotation.appearance = PDAppearanceDictionary().apply { setNormalAppearance(stream) }
    }

    /** The control-point distance that makes a Bezier curve a quarter of an ellipse. */
    private const val KAPPA = 0.5522848f

    /**
     * A text box's lines in the appearance stream, upright as the page is shown: the page's turn is undone by turning
     * the text, so a box on a page rotated by 90 still reads left to right.
     */
    private fun drawTextBox(doc: PDDocument, cs: PDPageContentStream, stream: PDAppearanceStream, item: PageAnnotation, shape: Shape) {
        val p = item.points
        val dw = shape.displayWidth
        val dh = shape.displayHeight
        val layout = layoutText(item.text, fontSizeOf(item), (p[2] - p[0]) * dw)
        val (ox, oy) = shape.toUser(p[0], p[1])
        // One point along and down the page as shown, in the page's own coordinates.
        val (ax, ay) = shape.toUser(p[0] + 1f / dw, p[1])
        val (bx, by) = shape.toUser(p[0], p[1] + 1f / dh)
        val ux = ax - ox; val uy = ay - oy
        val vx = bx - ox; val vy = by - oy
        val (r, g, b) = rgb(item.colour).components.let { Triple(it[0], it[1], it[2]) }
        val font = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA
        val ascent = layout.fontSize * 0.8f
        layout.lines.forEachIndexed { i, line ->
            if (line.isEmpty()) return@forEachIndexed
            val down = layout.padding + ascent + i * layout.lineHeight
            val baseX = ox + ux * layout.padding + vx * down
            val baseY = oy + uy * layout.padding + vy * down
            if (layout.latin) {
                cs.setNonStrokingColor(r, g, b)
                cs.beginText()
                cs.setFont(font, layout.fontSize)
                cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix(ux, uy, -uy, ux, baseX, baseY))
                cs.showText(line)
                cs.endText()
            } else {
                val stamp = PdfTextImage.create(doc, line, layout.fontSize, item.colour, bold = false)
                // The picture's own corner sits below and left of the baseline start by its padding.
                val ex = baseX - ux * stamp.padPt + uy * stamp.baselinePt
                val ey = baseY - uy * stamp.padPt - ux * stamp.baselinePt
                cs.drawImage(stamp.image, com.tom_roush.pdfbox.util.Matrix(stamp.width * ux, stamp.width * uy, -stamp.height * uy, stamp.height * ux, ex, ey))
            }
        }
    }

    // ------------------------------------------------------------------ reading

    /** The markup annotations already in the PDF at [uri], for display while editing; empty when it cannot be read. */
    suspend fun readAnnotations(context: Context, uri: Uri): List<ExistingAnnotation> = withContext(BackgroundWork.tools) {
        val temp = runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "annot_read_${UUID.randomUUID()}.pdf") }.getOrNull()
            ?: return@withContext emptyList()
        try {
            readAnnotations(temp)
        } finally {
            temp.delete()
        }
    }

    /** The markup annotations already in the PDF [file]; empty when it cannot be read. Call off the main thread. */
    internal fun readAnnotations(file: File): List<ExistingAnnotation> =
        runCatching { PdfToolsEngine.openPdf(file).use { readAnnotations(it) } }.getOrDefault(emptyList())

    /**
     * Whether rewriting [a] from what [readOne] makes of it loses nothing: false for ink with more than one stroke and
     * for a text box with a callout line, which are shown and kept but not edited.
     */
    private fun rewritable(a: PDAnnotation): Boolean = when (a.subtype) {
        PDAnnotationMarkup.SUB_TYPE_INK -> ((a as? PDAnnotationMarkup)?.inkList?.count { it.size >= 2 } ?: 0) == 1
        SUB_TYPE_FREE_TEXT -> !a.cosObject.containsKey(COSName.getPDFName("CL"))
        else -> true
    }

    /** The highlight, underline, strike-through, ink, square, circle, line, text box and note annotations in [doc], in display terms. */
    internal fun readAnnotations(doc: PDDocument): List<ExistingAnnotation> {
        val out = ArrayList<ExistingAnnotation>()
        for (index in 0 until doc.numberOfPages) {
            val page = doc.getPage(index)
            val shape = Shape.of(page)
            val annotations = runCatching { page.annotations }.getOrNull() ?: continue
            for ((at, a) in annotations.withIndex()) {
                val read = runCatching { readOne(a, index, shape) }.getOrNull() ?: continue
                val hasAppearance = runCatching { a.appearance?.normalAppearance != null }.getOrDefault(false)
                out += ExistingAnnotation(read.copy(source = at), hasAppearance, editable = runCatching { rewritable(a) }.getOrDefault(false))
            }
        }
        return out
    }

    private fun colourOf(a: PDAnnotation): Int {
        val c = runCatching { a.color?.components }.getOrNull()
        val (r, g, b) = when {
            c == null || c.isEmpty() -> Triple(1f, 0.84f, 0f)
            c.size >= 3 -> Triple(c[0], c[1], c[2])
            else -> Triple(c[0], c[0], c[0])
        }
        fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    private fun readOne(a: PDAnnotation, page: Int, shape: Shape): PageAnnotation? {
        val colour = colourOf(a)
        val width = runCatching { (a as? PDAnnotationMarkup)?.borderStyle?.width }.getOrNull() ?: 1f
        fun display(x: Float, y: Float): List<Float> = shape.toDisplay(x, y).toList()
        return when (a.subtype) {
            PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT, PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE, PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT -> {
                val q = (a as? PDAnnotationTextMarkup)?.quadPoints ?: return null
                val rects = ArrayList<Float>()
                for (i in 0 until q.size / 8) {
                    val pts = (0 until 4).map { k -> shape.toDisplay(q[i * 8 + k * 2], q[i * 8 + k * 2 + 1]) }
                    rects += pts.minOf { it.first }; rects += pts.minOf { it.second }
                    rects += pts.maxOf { it.first }; rects += pts.maxOf { it.second }
                }
                val kind = when (a.subtype) {
                    PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT -> Kind.HIGHLIGHT
                    PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE -> Kind.UNDERLINE
                    else -> Kind.STRIKEOUT
                }
                PageAnnotation(page, kind, colour, width, rects, a.contents.orEmpty())
            }
            PDAnnotationMarkup.SUB_TYPE_INK -> {
                val paths = (a as? PDAnnotationMarkup)?.inkList ?: return null
                val pts = paths.firstOrNull { it.size >= 2 } ?: return null
                PageAnnotation(page, Kind.INK, colour, width, (0 until pts.size / 2).flatMap { display(pts[it * 2], pts[it * 2 + 1]) })
            }
            PDAnnotationSquareCircle.SUB_TYPE_SQUARE, PDAnnotationSquareCircle.SUB_TYPE_CIRCLE -> {
                val r = a.rectangle ?: return null
                // The stroke runs half its width inside the rectangle less its /RD margins (left, top, right, bottom).
                val half = width / 2f
                val rd = runCatching { (a as? PDAnnotationSquareCircle)?.rectDifferences }.getOrNull()?.takeIf { it.size == 4 } ?: FloatArray(4)
                val c1 = shape.toDisplay(r.lowerLeftX + rd[0] + half, r.lowerLeftY + rd[3] + half)
                val c2 = shape.toDisplay(r.upperRightX - rd[2] - half, r.upperRightY - rd[1] - half)
                val box = listOf(minOf(c1.first, c2.first), minOf(c1.second, c2.second), maxOf(c1.first, c2.first), maxOf(c1.second, c2.second))
                PageAnnotation(page, if (a.subtype == PDAnnotationSquareCircle.SUB_TYPE_CIRCLE) Kind.ELLIPSE else Kind.RECTANGLE, colour, width, box)
            }
            PDAnnotationLine.SUB_TYPE -> {
                val l = (a as? PDAnnotationLine)?.line ?: return null
                if (l.size < 4) return null
                val line = a as PDAnnotationLine
                fun arrowhead(style: String?) = style?.contains("Arrow") == true
                val head = arrowhead(runCatching { line.endPointEndingStyle }.getOrNull())
                val tail = arrowhead(runCatching { line.startPointEndingStyle }.getOrNull())
                when {
                    head -> PageAnnotation(page, Kind.ARROW, colour, width, display(l[0], l[1]) + display(l[2], l[3]))
                    // The head is at the start: the arrow is stored from the head back, so turn it round.
                    tail -> PageAnnotation(page, Kind.ARROW, colour, width, display(l[2], l[3]) + display(l[0], l[1]))
                    else -> PageAnnotation(page, Kind.LINE, colour, width, display(l[0], l[1]) + display(l[2], l[3]))
                }
            }
            SUB_TYPE_FREE_TEXT -> {
                val r = a.rectangle ?: return null
                val c1 = shape.toDisplay(r.lowerLeftX, r.lowerLeftY)
                val c2 = shape.toDisplay(r.upperRightX, r.upperRightY)
                val da = runCatching { a.cosObject.getString(COSName.DA) }.getOrNull().orEmpty()
                val size = Regex("""([0-9.]+)\s+Tf""").find(da)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f } ?: DEFAULT_FONT_SIZE_PT
                val rgb = Regex("""([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+rg""").find(da)?.groupValues
                val grey = Regex("""([0-9.]+)\s+g\b""").find(da)?.groupValues?.get(1)?.toFloatOrNull()
                fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val ink = when {
                    rgb != null -> (0xFF shl 24) or (byte(rgb[1].toFloatOrNull() ?: 0f) shl 16) or (byte(rgb[2].toFloatOrNull() ?: 0f) shl 8) or byte(rgb[3].toFloatOrNull() ?: 0f)
                    grey != null -> (0xFF shl 24) or (byte(grey) shl 16) or (byte(grey) shl 8) or byte(grey)
                    else -> 0xFF000000.toInt()
                }
                val box = listOf(minOf(c1.first, c2.first), minOf(c1.second, c2.second), maxOf(c1.first, c2.first), maxOf(c1.second, c2.second))
                PageAnnotation(page, Kind.TEXTBOX, ink, 0f, box, a.contents.orEmpty(), fontSize = size)
            }
            PDAnnotationText.SUB_TYPE -> {
                val r = a.rectangle ?: return null
                PageAnnotation(page, Kind.NOTE, colour, width, display((r.lowerLeftX + r.upperRightX) / 2f, (r.lowerLeftY + r.upperRightY) / 2f), a.contents.orEmpty())
            }
            else -> null
        }
    }

}
