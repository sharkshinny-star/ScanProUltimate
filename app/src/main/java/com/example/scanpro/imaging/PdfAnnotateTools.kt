package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.cos.COSName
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

    enum class Kind { HIGHLIGHT, UNDERLINE, STRIKEOUT, INK, RECTANGLE, ARROW, NOTE }

    /**
     * One annotation on [page]. [points] by kind, all normalised display coordinates:
     * text markup: one rectangle (left, top, right, bottom) per line; [Kind.INK]: x, y pairs of one stroke;
     * [Kind.RECTANGLE]: left, top, right, bottom; [Kind.ARROW]: start x, y, end x, y; [Kind.NOTE]: x, y of the icon's
     * centre. [colour] is ARGB; [width] is the stroke width in points; [text] is a note's contents (or the words marked).
     */
    data class PageAnnotation(
        val page: Int,
        val kind: Kind,
        val colour: Int,
        val width: Float,
        val points: List<Float>,
        val text: String = ""
    )

    /** An annotation already in the file, read back for display; [hasAppearance] when the page preview draws it. */
    data class ExistingAnnotation(val annotation: PageAnnotation, val hasAppearance: Boolean)

    /** A word on a page and its box, in normalised display coordinates. */
    data class WordBox(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Highlights are see-through, so the words stay readable in every viewer. */
    const val HIGHLIGHT_OPACITY = 0.4f
    /** A sticky note's icon, in points. */
    const val NOTE_SIZE_PT = 20f
    /** How far (share of the page) a drag's ends may be from a word and still snap to the text. */
    private const val SNAP_REACH = 0.025f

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

    /** The smallest rectangle (left, top, right, bottom, normalised) holding [annotation]; for hit tests and selection. */
    fun bounds(annotation: PageAnnotation): FloatArray {
        val p = annotation.points
        if (annotation.kind == Kind.NOTE && p.size >= 2) {
            val half = 0.025f
            return floatArrayOf(p[0] - half, p[1] - half, p[0] + half, p[1] + half)
        }
        if (annotation.kind == Kind.HIGHLIGHT || annotation.kind == Kind.UNDERLINE || annotation.kind == Kind.STRIKEOUT ||
            annotation.kind == Kind.RECTANGLE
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
     * ink does not pick it.
     */
    fun hitTest(annotations: List<PageAnnotation>, page: Int, x: Float, y: Float, reach: Float = 0.02f): Int {
        for (i in annotations.indices.reversed()) {
            val a = annotations[i]
            if (a.page != page) continue
            val hit = when (a.kind) {
                Kind.INK -> (0 until a.points.size / 2 - 1).any { s ->
                    segmentDistance(x, y, a.points[s * 2], a.points[s * 2 + 1], a.points[s * 2 + 2], a.points[s * 2 + 3]) <= reach
                } || (a.points.size == 2 && hypot(x - a.points[0], y - a.points[1]) <= reach)
                Kind.ARROW -> a.points.size >= 4 && segmentDistance(x, y, a.points[0], a.points[1], a.points[2], a.points[3]) <= reach
                Kind.RECTANGLE -> {
                    val (l, t, r, b) = bounds(a).toList()
                    val inside = x in l - reach..r + reach && y in t - reach..b + reach
                    val deep = x in l + reach..r - reach && y in t + reach..b - reach
                    inside && !deep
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
        val chosen = words.subList(minOf(a, b), maxOf(a, b) + 1)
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

    /** Adds [items] to [doc]'s pages as PDF annotations with appearance streams; returns how many were added. */
    internal fun writeAnnotations(doc: PDDocument, items: List<PageAnnotation>, author: String, now: Calendar): Int {
        var added = 0
        for (item in items) {
            if (item.page !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(item.page)
            val annotation = build(item, Shape.of(page), author, now) ?: continue
            runCatching { annotation.constructAppearances(doc) }
            if (annotation.appearance?.normalAppearance?.isStream != true) drawAppearance(doc, annotation, item, Shape.of(page))
            val list = page.annotations
            list.add(annotation)
            page.annotations = list
            added++
        }
        return added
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
            Kind.RECTANGLE -> {
                if (p.size < 4) return null
                val corners = quad(shape, p[0], p[1], p[2], p[3])
                PDAnnotationSquareCircle(PDAnnotationSquareCircle.SUB_TYPE_SQUARE).apply {
                    borderStyle = border(item.width)
                    // The stroke runs along the drawn edge: the rectangle grows by half a stroke each way (PDFBox's
                    // appearance then adds the same again as /RD, inside which the stroke is drawn).
                    rectangle = boundsOf(corners, item.width / 2f)
                }
            }
            Kind.ARROW -> {
                if (p.size < 4) return null
                val (x1, y1) = shape.toUser(p[0], p[1])
                val (x2, y2) = shape.toUser(p[2], p[3])
                PDAnnotationLine().apply {
                    line = floatArrayOf(x1, y1, x2, y2)
                    endPointEndingStyle = PDAnnotationLine.LE_OPEN_ARROW
                    startPointEndingStyle = PDAnnotationLine.LE_NONE
                    borderStyle = border(item.width)
                    rectangle = boundsOf(floatArrayOf(x1, y1, x2, y2), item.width * 6f + 4f)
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
        annotation.color = rgb(item.colour)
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

    /** The highlight, underline, strike-through, ink, square, line and note annotations in [doc], in display terms. */
    internal fun readAnnotations(doc: PDDocument): List<ExistingAnnotation> {
        val out = ArrayList<ExistingAnnotation>()
        for (index in 0 until doc.numberOfPages) {
            val page = doc.getPage(index)
            val shape = Shape.of(page)
            val annotations = runCatching { page.annotations }.getOrNull() ?: continue
            for (a in annotations) {
                val read = runCatching { readOne(a, index, shape) }.getOrNull() ?: continue
                val hasAppearance = runCatching { a.appearance?.normalAppearance != null }.getOrDefault(false)
                out += ExistingAnnotation(read, hasAppearance)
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
            PDAnnotationSquareCircle.SUB_TYPE_SQUARE -> {
                val r = a.rectangle ?: return null
                // The stroke runs half its width inside the rectangle less its /RD margins (left, top, right, bottom).
                val half = width / 2f
                val rd = runCatching { (a as? PDAnnotationSquareCircle)?.rectDifferences }.getOrNull()?.takeIf { it.size == 4 } ?: FloatArray(4)
                val c1 = shape.toDisplay(r.lowerLeftX + rd[0] + half, r.lowerLeftY + rd[3] + half)
                val c2 = shape.toDisplay(r.upperRightX - rd[2] - half, r.upperRightY - rd[1] - half)
                PageAnnotation(page, Kind.RECTANGLE, colour, width, listOf(minOf(c1.first, c2.first), minOf(c1.second, c2.second), maxOf(c1.first, c2.first), maxOf(c1.second, c2.second)))
            }
            PDAnnotationLine.SUB_TYPE -> {
                val l = (a as? PDAnnotationLine)?.line ?: return null
                if (l.size < 4) return null
                PageAnnotation(page, Kind.ARROW, colour, width, display(l[0], l[1]) + display(l[2], l[3]))
            }
            PDAnnotationText.SUB_TYPE -> {
                val r = a.rectangle ?: return null
                PageAnnotation(page, Kind.NOTE, colour, width, display((r.lowerLeftX + r.upperRightX) / 2f, (r.lowerLeftY + r.upperRightY) / 2f), a.contents.orEmpty())
            }
            else -> null
        }
    }

}
