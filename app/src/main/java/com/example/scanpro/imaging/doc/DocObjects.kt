package com.example.scanpro.imaging.doc

import android.graphics.Path
import android.graphics.PointF
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.util.Vector
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * The drawn things of a page's own content that are not text (document mode reflow, R2): pictures, paths, drawings
 * (form XObjects), shadings and clips, each with the instructions that draw it and its box in display points. Pictures
 * and paths can be moved down or up with the text they sit among (wrapped in `q … cm … Q`), taken out, or drawn again
 * on a continuation page; the rest only stop the flow.
 */
internal object DocObjects {
    enum class Kind { IMAGE, PATH, FORM, SHADING, CLIP }

    /**
     * Instructions [firstOp] to [lastOp] (counted as the page's content parser counts them) drawing one thing at [rect].
     * [ctm]: the transformation it was drawn with; for a path, its colours (0xRRGGBB, null for none) and line width.
     */
    class PageObject(
        val kind: Kind, val rect: DocRect, val firstOp: Int, val lastOp: Int, val ctm: Matrix,
        val stroke: Int? = null, val fill: Int? = null, val lineWidth: Float = 1f, val name: COSName? = null,
        /** A path of level and upright lines and boxes only (what [FixedItem.Rule] and [FixedItem.Fill] describe); false for curves and slanted lines. */
        val simple: Boolean = true,
        /** A picture under a clip narrower than the page that is not its own ([group]), or under a soft mask: moved, it would be cut or hidden. */
        val clipped: Boolean = false,
        /** For a picture: the box of the clip in force when it is drawn, when that leaves part of the page out; else null. */
        val clip: DocRect? = null,
        /** For a picture whose only clip is its own: the group that sets it, which is moved and resized with the picture. */
        val group: ClipGroup? = null
    ) {
        /** A line or a thin box: a rule, as [FixedItem.Rule] counts one. */
        val thin: Boolean get() = kind == Kind.PATH && minOf(rect.width, rect.height) <= 2.5f
        val movable: Boolean get() = kind == Kind.IMAGE || kind == Kind.PATH
        override fun toString() = "$kind $rect ops $firstOp..$lastOp"
    }

    /**
     * A picture's own clip, as most programs write one: `q x y w h re W n … cm /Name Do Q`, a single rectangle that holds
     * the whole picture, set in the picture's own `q … Q` group before anything is drawn there, with no narrower clip
     * from outside. [qOp] is the instruction number of the group's `q`, [ctm] the transformation in force at it.
     */
    class ClipGroup(val qOp: Int, val ctm: Matrix)

    fun scan(doc: PDDocument, pageIndex: Int): List<PageObject> {
        val page = doc.getPage(pageIndex)
        val out = ArrayList<PageObject>()
        runCatching { Engine(page, out, null).processPage(page) }
        return out
    }

    /** [scan], and into [inner] the boxes of the pictures drawn inside drawings (form XObjects; not the glyphs of a Type 3 font). */
    fun scan(doc: PDDocument, pageIndex: Int, inner: MutableList<DocRect>): List<PageObject> {
        val page = doc.getPage(pageIndex)
        val out = ArrayList<PageObject>()
        runCatching { Engine(page, out, inner).processPage(page) }
        return out
    }

    /**
     * Rewrites page [pageIndex]'s content: each object of [moves] (from [scan] on the content as it is now) moved by its
     * display points down, those in [remove] taken out. Returns the instructions of each removed object, for [drawCopy].
     */
    fun rewrite(
        doc: PDDocument, pageIndex: Int, moves: Map<PageObject, Float>, remove: Collection<PageObject>,
        /** Filled boxes (display points, 0xRRGGBB) drawn where the first removed object was: a table's rules and shading in their new places (R7). */
        redraw: List<Pair<DocRect, Int>> = emptyList()
    ): Map<PageObject, List<Any>> {
        if (moves.isEmpty() && remove.isEmpty()) return emptyMap()
        val page = doc.getPage(pageIndex)
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        // Where each instruction's operands start and where the instruction is, in [tokens].
        val opStart = ArrayList<Int>()
        val opAt = ArrayList<Int>()
        var operandsFrom = 0
        tokens.forEachIndexed { i, t -> if (t is Operator) { opStart += operandsFrom; opAt += i; operandsFrom = i + 1 } }
        val shape = Shape(page)
        val before = HashMap<Int, MutableList<Any>>()
        val after = HashMap<Int, MutableList<Any>>()
        val dropped = HashSet<Int>()
        val copies = HashMap<PageObject, List<Any>>()
        for (o in remove) {
            if (o.firstOp !in opAt.indices || o.lastOp !in opAt.indices) continue
            copies[o] = tokens.subList(opStart[o.firstOp], opAt[o.lastOp] + 1).toList()
            for (k in opStart[o.firstOp]..opAt[o.lastOp]) dropped += k
        }
        if (redraw.isNotEmpty()) {
            val at = remove.filter { it.firstOp in opAt.indices }.minByOrNull { it.firstOp }
            if (at != null) before.getOrPut(opStart[at.firstOp]) { ArrayList() }.addAll(boxTokens(page, redraw))
        }
        for ((o, dy) in moves) {
            if (o in remove || dy == 0f || o.firstOp !in opAt.indices || o.lastOp !in opAt.indices) continue
            val (u, v) = userShift(o.ctm, shape, dy) ?: continue
            before.getOrPut(opStart[o.firstOp]) { ArrayList() }.addAll(listOf(Operator.getOperator("q"), *numbers(1f, 0f, 0f, 1f, u, v), Operator.getOperator("cm")))
            after.getOrPut(opAt[o.lastOp]) { ArrayList() } += Operator.getOperator("Q")
        }
        val out = ArrayList<Any>(tokens.size + 16)
        tokens.forEachIndexed { i, t ->
            before[i]?.let(out::addAll)
            if (i !in dropped) out += t
            after[i]?.let(out::addAll)
        }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        return copies
    }

    /**
     * Draws [obj] (whose instructions [tokens] came from page [from]) on page [to], [dy] display points lower: a picture
     * with its transformation (the picture put in [to]'s resources), a path with its transformation, colours and line
     * width. The other kinds are not drawn.
     */
    fun drawCopy(from: PDPage, to: PDPage, obj: PageObject, tokens: List<Any>, dy: Float): ByteArray? {
        if (!obj.movable) return null
        val shape = Shape(to)
        val (sx, sy) = shape.page(0f, 0f)
        val (tx, ty) = shape.page(0f, dy)
        val moved = Matrix.concatenate(Matrix.getTranslateInstance(tx - sx, ty - sy), obj.ctm)
        val body = ArrayList<Any>()
        body += Operator.getOperator("q")
        body.addAll(numbers(moved.scaleX, moved.shearY, moved.shearX, moved.scaleY, moved.translateX, moved.translateY))
        body += Operator.getOperator("cm")
        if (obj.kind == Kind.IMAGE) {
            val name = obj.name
            if (name != null) {
                val xobject = runCatching { from.resources?.getXObject(name) }.getOrNull() ?: return null
                val resources = to.resources ?: com.tom_roush.pdfbox.pdmodel.PDResources().also { to.resources = it }
                resources.put(name, xobject)
            }
            body.addAll(tokens)
        } else {
            body.addAll(numbers(obj.lineWidth)); body += Operator.getOperator("w")
            obj.stroke?.let { body.addAll(rgb(it)); body += Operator.getOperator("RG") }
            obj.fill?.let { body.addAll(rgb(it)); body += Operator.getOperator("rg") }
            body.addAll(tokens)
        }
        body += Operator.getOperator("Q")
        val bytes = ByteArrayOutputStream()
        ContentStreamWriter(bytes).writeTokens(body)
        return bytes.toByteArray()
    }

    /** `q r g b rg x y w h re f Q` for each of [boxes] (display points on [page]). */
    private fun boxTokens(page: PDPage, boxes: List<Pair<DocRect, Int>>): List<Any> {
        val shape = Shape(page)
        val out = ArrayList<Any>()
        for ((r, colour) in boxes) {
            val (ax, ay) = shape.page(r.left, r.top)
            val (bx, by) = shape.page(r.right, r.bottom)
            out += Operator.getOperator("q")
            out.addAll(rgb(colour)); out += Operator.getOperator("rg")
            out.addAll(numbers(minOf(ax, bx), minOf(ay, by), abs(bx - ax), abs(by - ay))); out += Operator.getOperator("re")
            out += Operator.getOperator("f")
            out += Operator.getOperator("Q")
        }
        return out
    }

    private fun rgb(c: Int): Array<COSBase> = numbers(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)

    private fun numbers(vararg v: Float): Array<COSBase> = Array(v.size) { com.tom_roush.pdfbox.cos.COSFloat(v[it]) }

    /** A move of [dy] display points down, in the user space of [ctm]: what `1 0 0 1 u v cm` before the object takes. */
    private fun userShift(ctm: Matrix, shape: Shape, dy: Float): Pair<Float, Float>? {
        val (ax, ay) = shape.page(0f, 0f)
        val (bx, by) = shape.page(0f, dy)
        val tx = bx - ax
        val ty = by - ay
        val a = ctm.scaleX; val b = ctm.shearY; val c = ctm.shearX; val d = ctm.scaleY
        val det = a * d - b * c
        if (abs(det) < 1e-9f) return null
        return ((d * tx - c * ty) / det) to ((-b * tx + a * ty) / det)
    }

    /** Page coordinates and display points, as [com.example.scanpro.imaging.PdfTextEditor] turns them. */
    internal class Shape(page: PDPage) {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360

        fun point(x: Float, y: Float): Pair<Float, Float> {
            val rx = x - box.lowerLeftX
            val ry = y - box.lowerLeftY
            return when (rotation) {
                90 -> ry to rx
                180 -> (box.width - rx) to ry
                270 -> (box.height - ry) to (box.width - rx)
                else -> rx to (box.height - ry)
            }
        }

        fun page(dx: Float, dy: Float): Pair<Float, Float> {
            val (rx, ry) = when (rotation) {
                90 -> dy to dx
                180 -> (box.width - dx) to dy
                270 -> (box.width - dy) to (box.height - dx)
                else -> dx to (box.height - dy)
            }
            return (box.lowerLeftX + rx) to (box.lowerLeftY + ry)
        }
    }

    private class Engine(page: PDPage, val out: MutableList<PageObject>, val inner: MutableList<DocRect>?) : PDFGraphicsStreamEngine(page) {
        private val shape = Shape(page)
        private var op = -1
        private var depth = 0
        private var pathStart = -1
        private var clipping = false
        private val xs = ArrayList<Float>()
        private val ys = ArrayList<Float>()
        private var current = PointF(0f, 0f)
        private var start = PointF(0f, 0f)
        private var drawingName: COSName? = null
        private var complex = false
        /** Glyphs of a Type 3 font being drawn: their instructions are the font's, not the page's. */
        private var glyphs = 0
        /** The clip in force on the page's own content (its box; null: none) and whether any clip in force leaves part of the page out. */
        private var clip: DocRect? = null
        private var narrow = false
        /** The path being built: how many `re` it has and how many other pieces. */
        private var boxes = 0
        private var pieces = 0

        /** A `q … Q` group that is open: what was in force when it began, the clips set in it and what has been drawn in it so far. */
        private class Level(val qOp: Int, val ctm: Matrix, val clip: DocRect?, val narrow: Boolean) {
            var clips = 0
            var plain = false
            var painted = 0
        }
        private val levels = ArrayList<Level>()

        private fun painted() { for (l in levels) l.painted++ }

        /**
         * PDFBox runs T*, TD, ' and " and the paths' s, b and b* by calling processOperator again for the operators
         * they stand for (h and S for s, say). Those are not instructions of the page's own, so only the outermost call
         * counts: otherwise every later number is out of step with [rewrite]'s count (as in PdfTextEditor, F290).
         * [operands] is null when ' asks for its T*.
         */
        private var nested = 0

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>?) {
            if (depth == 0 && nested == 0) {
                op++
                drawingName = if (operator.name == "Do") operands?.firstOrNull() as? COSName else null
                when (operator.name) {
                    "q" -> levels += Level(op, graphicsState.currentTransformationMatrix.clone(), clip, narrow)
                    "Q" -> levels.removeLastOrNull()?.let { clip = it.clip; narrow = it.narrow }
                    "Tj", "TJ", "'", "\"" -> painted()
                }
            }
            nested++
            try { super.processOperator(operator, operands) } finally { nested-- }
        }

        // A Type 3 font's glyphs are little content streams of their own, run through this same reader: their
        // instructions must not be counted as the page's, nor their shapes and bitmaps taken for the page's.
        override fun showType3Glyph(textRenderingMatrix: Matrix, font: PDType3Font, code: Int, unicode: String?, displacement: Vector) {
            depth++; glyphs++
            try { super.showType3Glyph(textRenderingMatrix, font, code, unicode, displacement) } finally { depth--; glyphs-- }
        }

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun showType3Glyph(textRenderingMatrix: Matrix, font: PDType3Font, code: Int, displacement: Vector) {
            depth++; glyphs++
            try { super.showType3Glyph(textRenderingMatrix, font, code, displacement) } finally { depth--; glyphs-- }
        }

        /** True when [r] leaves none of the page out. */
        private fun wholePage(r: DocRect): Boolean {
            val turned = shape.rotation == 90 || shape.rotation == 270
            val w = if (turned) shape.box.height else shape.box.width
            val h = if (turned) shape.box.width else shape.box.height
            return r.left <= 1f && r.top <= 1f && r.right >= w - 1f && r.bottom >= h - 1f
        }

        private fun rectOf(px: List<Float>, py: List<Float>): DocRect {
            var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (i in px.indices) {
                val (x, y) = shape.point(px[i], py[i])
                l = minOf(l, x); t = minOf(t, y); r = maxOf(r, x); b = maxOf(b, y)
            }
            return DocRect(l, t, r, b)
        }

        private fun corners(m: Matrix, x0: Float, y0: Float, x1: Float, y1: Float): DocRect {
            val px = ArrayList<Float>(); val py = ArrayList<Float>()
            for ((u, v) in listOf(x0 to y0, x1 to y0, x0 to y1, x1 to y1)) {
                px += m.scaleX * u + m.shearX * v + m.translateX
                py += m.shearY * u + m.scaleY * v + m.translateY
            }
            return rectOf(px, py)
        }

        override fun showForm(form: PDFormXObject) {
            if (depth == 0) {
                val m = graphicsState.currentTransformationMatrix.clone()
                val bbox = form.bBox
                val rect = if (bbox == null) DocRect(0f, 0f, 0f, 0f) else {
                    val fm = Matrix.concatenate(m, form.matrix)
                    corners(fm, bbox.lowerLeftX, bbox.lowerLeftY, bbox.upperRightX, bbox.upperRightY)
                }
                out += PageObject(Kind.FORM, rect, op, op, m)
                painted()
            }
            depth++
            try { super.showForm(form) } finally { depth-- }
        }

        override fun showTransparencyGroup(form: PDTransparencyGroup) {
            if (depth == 0) {
                val m = graphicsState.currentTransformationMatrix.clone()
                val bbox = form.bBox
                val rect = if (bbox == null) DocRect(0f, 0f, 0f, 0f) else corners(Matrix.concatenate(m, form.matrix), bbox.lowerLeftX, bbox.lowerLeftY, bbox.upperRightX, bbox.upperRightY)
                out += PageObject(Kind.FORM, rect, op, op, m)
                painted()
            }
            depth++
            try { super.showTransparencyGroup(form) } finally { depth-- }
        }

        override fun drawImage(pdImage: PDImage) {
            val m = graphicsState.currentTransformationMatrix.clone()
            val rect = corners(m, 0f, 0f, 1f, 1f)
            if (depth != 0) {
                if (glyphs == 0) inner?.add(rect)
                return
            }
            val c = clip
            val masked = runCatching { graphicsState.softMask != null }.getOrDefault(false)
            // The group that set the clip in force, when the picture is all that is drawn under it: the nearest open
            // group with a clip, nothing drawn in it yet, one plain rectangle that holds the whole picture, and no
            // narrower clip from outside it.
            val setter = levels.lastOrNull { it.clips > 0 }
            val own = narrow && !masked && c != null && setter != null && setter.clips == 1 && setter.plain && setter.painted == 0 && !setter.narrow &&
                rect.left >= c.left - 1f && rect.top >= c.top - 1f && rect.right <= c.right + 1f && rect.bottom <= c.bottom + 1f
            out += PageObject(
                Kind.IMAGE, rect, op, op, m, name = drawingName, clipped = masked || (narrow && !own), clip = if (narrow) c else null,
                group = if (own && setter != null) ClipGroup(setter.qOp, setter.ctm) else null
            )
            painted()
        }

        private fun point(x: Float, y: Float) {
            if (depth != 0) return
            if (pathStart < 0) pathStart = op
            xs += x; ys += y
        }

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            for (p in listOf(p0, p1, p2, p3)) point(p.x, p.y)
            if (depth == 0) boxes++
            current = PointF(p0.x, p0.y); start = current
        }
        override fun moveTo(x: Float, y: Float) { point(x, y); if (depth == 0) pieces++; current = PointF(x, y); start = current }
        override fun lineTo(x: Float, y: Float) {
            if (abs(x - current.x) > 0.01f && abs(y - current.y) > 0.01f) complex = true
            point(x, y); if (depth == 0) pieces++; current = PointF(x, y)
        }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { complex = true; point(x1, y1); point(x2, y2); point(x3, y3); if (depth == 0) pieces++; current = PointF(x3, y3) }
        override fun getCurrentPoint(): PointF = current
        override fun closePath() { current = start }
        override fun clip(windingRule: Path.FillType) { if (depth == 0) clipping = true }
        override fun endPath() = paint(stroke = false, fill = false)
        override fun strokePath() = paint(stroke = true, fill = false)
        override fun fillPath(windingRule: Path.FillType) = paint(stroke = false, fill = true)
        override fun fillAndStrokePath(windingRule: Path.FillType) = paint(stroke = true, fill = true)
        override fun shadingFill(shadingName: COSName?) {
            if (depth != 0) return
            out += PageObject(Kind.SHADING, DocRect(-1e5f, -1e5f, 1e5f, 1e5f), op, op, graphicsState.currentTransformationMatrix.clone())
            painted()
        }

        private fun paint(stroke: Boolean, fill: Boolean) {
            if (depth == 0 && pathStart >= 0 && xs.isNotEmpty()) {
                val m = graphicsState.currentTransformationMatrix.clone()
                val rect = rectOf(xs, ys)
                val kind = if (clipping) Kind.CLIP else Kind.PATH
                if (clipping) {
                    val c = clip
                    clip = if (c == null) rect else DocRect(maxOf(c.left, rect.left), maxOf(c.top, rect.top), minOf(c.right, rect.right), minOf(c.bottom, rect.bottom))
                    // Anything but one rectangle that covers the page leaves part of it out.
                    if (complex || boxes != 1 || pieces != 0 || !wholePage(rect)) narrow = true
                    levels.lastOrNull()?.let { it.clips++; it.plain = it.clips == 1 && boxes == 1 && pieces == 0 && !complex }
                }
                if (stroke || fill) painted()
                // A stroke reaches half its width past the path.
                val half = if (stroke) graphicsState.lineWidth * maxOf(abs(m.scaleX), abs(m.scaleY)) / 2f else 0f
                val r = DocRect(rect.left - half, rect.top - half, rect.right + half, rect.bottom + half)
                if (kind == Kind.CLIP || stroke || fill) {
                    out += PageObject(
                        kind, r, pathStart, op, m,
                        stroke = if (stroke) runCatching { graphicsState.strokingColor.toRGB() and 0xFFFFFF }.getOrDefault(0) else null,
                        fill = if (fill) runCatching { graphicsState.nonStrokingColor.toRGB() and 0xFFFFFF }.getOrDefault(0) else null,
                        lineWidth = graphicsState.lineWidth, simple = !complex
                    )
                }
            }
            if (depth == 0) { pathStart = -1; clipping = false; complex = false; boxes = 0; pieces = 0; xs.clear(); ys.clear() }
        }
    }
}
