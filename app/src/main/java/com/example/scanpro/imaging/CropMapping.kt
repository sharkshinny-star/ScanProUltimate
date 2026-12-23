package com.example.scanpro.imaging

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where each point of a cropped page came from in the original photo, matching how [ImageProcessor] renders
 * it: a perspective (straight) crop or a curved one. Points are fractions of the cropped page (u, v) and of
 * the photo (x, y). [aspect] is the photo's width divided by its height, needed because curved crops are
 * spaced by real length along the bent edges.
 */
class CropMapping(crop: CropQuad, private val aspect: Float) {
    private val straight = Homography.squareToQuad(
        crop.topLeft.x, crop.topLeft.y, crop.topRight.x, crop.topRight.y,
        crop.bottomRight.x, crop.bottomRight.y, crop.bottomLeft.x, crop.bottomLeft.y
    )
    private val inverseStraight = straight?.let(Homography::invert)

    // Curved crops: all four edges sampled evenly by length, in photo coordinates scaled to the true aspect.
    private val top: Array<CurvedPage.Pt>?
    private val bottom: Array<CurvedPage.Pt>?
    private val left: Array<CurvedPage.Pt>?
    private val right: Array<CurvedPage.Pt>?

    init {
        if (crop.isCurved) {
            fun pt(p: NormalizedPoint) = CurvedPage.Pt(p.x * aspect, p.y)
            fun edge(a: CurvedPage.Pt, b: CurvedPage.Pt, bow: NormalizedPoint?): Array<CurvedPage.Pt> {
                val mid = CurvedPage.Pt((a.x + b.x) / 2f + (bow?.x ?: 0f) * aspect, (a.y + b.y) / 2f + (bow?.y ?: 0f))
                return CurvedPage.evenlySpaced(a, CurvedPage.control(a, mid, b), b, SAMPLES)
            }
            val tl = pt(crop.topLeft); val tr = pt(crop.topRight); val br = pt(crop.bottomRight); val bl = pt(crop.bottomLeft)
            top = edge(tl, tr, crop.topBow)
            bottom = edge(bl, br, crop.bottomBow)
            left = edge(tl, bl, crop.leftBow)
            right = edge(tr, br, crop.rightBow)
        } else {
            top = null; bottom = null; left = null; right = null
        }
    }

    private fun Array<CurvedPage.Pt>.at(fraction: Float): CurvedPage.Pt {
        val position = fraction.coerceIn(0f, 1f) * (SAMPLES - 1)
        val i = min(position.toInt(), SAMPLES - 2)
        val f = position - i
        return CurvedPage.Pt(this[i].x + (this[i + 1].x - this[i].x) * f, this[i].y + (this[i + 1].y - this[i].y) * f)
    }

    /** Width divided by height of the page this crop gives, from its opposite edges and [PageShape], as rendering sizes it. */
    val pageAspect: Float = run {
        fun length(edge: Array<CurvedPage.Pt>) = (1 until edge.size).sumOf { hypot(edge[it].x - edge[it - 1].x, edge[it].y - edge[it - 1].y).toDouble() }
        fun chord(a: NormalizedPoint, b: NormalizedPoint) = hypot((b.x - a.x) * aspect, b.y - a.y).toDouble()
        val across = (top?.let(::length) ?: chord(crop.topLeft, crop.topRight)) + (bottom?.let(::length) ?: chord(crop.bottomLeft, crop.bottomRight))
        val down = (left?.let(::length) ?: chord(crop.topLeft, crop.bottomLeft)) + (right?.let(::length) ?: chord(crop.topRight, crop.bottomRight))
        val shape = PageShape.stretch(crop, (aspect * 1000f).roundToInt(), 1000)
        if (across > 0.0 && down > 0.0) (across / down).toFloat() / shape else aspect
    }

    /** The photo point shown at (u, v) of the cropped page. */
    fun toSource(u: Float, v: Float): Pair<Float, Float>? {
        val t = top; val b = bottom; val l = left; val r = right
        if (t == null || b == null || l == null || r == null) return straight?.let { Homography.apply(it, u, v) }
        val p = CurvedPage.coons(t.at(u), b.at(u), l.at(v), r.at(v), t.first(), t.last(), b.first(), b.last(), u, v)
        return (p.x / aspect) to p.y
    }

    /** Where the photo point (x, y) lands on the cropped page, or null if it can't be placed. */
    fun fromSource(x: Float, y: Float): Pair<Float, Float>? {
        val guess = inverseStraight?.let { Homography.apply(it, x, y) } ?: return null
        if (top == null) return guess
        // Curved: refine the straight-crop estimate with Gauss-Newton on the forward mapping.
        var u = guess.first
        var v = guess.second
        repeat(25) {
            val p = toSource(u, v) ?: return null
            val ex = p.first - x
            val ey = p.second - y
            if (abs(ex) < 1e-5f && abs(ey) < 1e-5f) return u to v
            val h = 1e-3f
            val pu = toSource(u + h, v) ?: return null
            val pv = toSource(u, v + h) ?: return null
            val a = (pu.first - p.first) / h; val c = (pu.second - p.second) / h
            val b = (pv.first - p.first) / h; val d = (pv.second - p.second) / h
            val det = a * d - b * c
            if (abs(det) < 1e-9f) return null
            u -= (d * ex - b * ey) / det
            v -= (-c * ex + a * ey) / det
        }
        val check = toSource(u, v) ?: return null
        return if (abs(check.first - x) < 1e-3f && abs(check.second - y) < 1e-3f) u to v else null
    }

    /** A photo point placed on the cropped page: [approximate] when it is the straight-crop estimate, not a converged answer. */
    class Placement(val u: Float, val v: Float, val approximate: Boolean)

    /**
     * Like [fromSource], but when the curved refinement does not converge (a strongly bent crop, a point far outside it)
     * it falls back to the straight-crop estimate, marked [Placement.approximate], instead of giving up. Null only when
     * the crop itself cannot be mapped.
     */
    fun place(x: Float, y: Float): Placement? {
        fromSource(x, y)?.let { return Placement(it.first, it.second, false) }
        val guess = inverseStraight?.let { Homography.apply(it, x, y) } ?: return null
        return Placement(guess.first, guess.second, true)
    }

    companion object {
        private const val SAMPLES = 257
    }
}

/** Keeps mark-up over the same content when a page's crop changes. */
object AnnotationRemap {
    /**
     * Moves each box from the page cropped with [oldCrop] to the page cropped with [newCrop]; both are turned by
     * [rotationDegrees] after cropping, as rendering does. A box becomes the smallest upright box around where
     * its corners land, so a redaction still covers everything it covered. Boxes whose content is now cropped
     * away are dropped, and boxes over the edge are cut to the page, but not those that hide something
     * ([PageAnnotation.hidesContent]): they keep their whole size outside the page, so a wider crop later does not
     * show what they hid. Strokes are moved point by point, and stay as thick over their content as they were.
     */
    fun remap(
        annotations: List<PageAnnotation>,
        oldCrop: CropQuad,
        newCrop: CropQuad,
        rotationDegrees: Int,
        aspect: Float
    ): List<PageAnnotation> = remap(annotations, oldCrop, newCrop, rotationDegrees, aspect) { mapping, x, y -> mapping.place(x, y) }

    /**
     * [remap] with the placing of a photo point on the new page given, so the approximate case can be tested. A box
     * with a corner that could only be placed approximately is moved there all the same (left where it was it would sit
     * over the wrong content); a redaction is also grown by [APPROXIMATE_MARGIN] of the page on every side, so a small
     * error in the estimate cannot leave part of what it hid showing.
     */
    internal fun remap(
        annotations: List<PageAnnotation>,
        oldCrop: CropQuad,
        newCrop: CropQuad,
        rotationDegrees: Int,
        aspect: Float,
        place: (CropMapping, Float, Float) -> CropMapping.Placement?
    ): List<PageAnnotation> {
        if (annotations.isEmpty() || oldCrop == newCrop) return annotations
        val from = CropMapping(oldCrop, aspect)
        val to = CropMapping(newCrop, aspect)
        val turns = Math.floorMod(rotationDegrees, 360) / 90
        return annotations.mapNotNull { item ->
            val corners = listOf(
                item.x to item.y, item.x + item.width to item.y,
                item.x to item.y + item.height, item.x + item.width to item.y + item.height
            )
            var approximate = false
            fun move(x: Float, y: Float): Pair<Float, Float>? {
                val (u, v) = unturn(x, y, turns)
                val source = from.toSource(u, v) ?: return null
                val target = place(to, source.first, source.second) ?: return null
                if (target.approximate) approximate = true
                return turn(target.u, target.v, turns).let { (a, b) -> a.coerceIn(-FAR, 1f + FAR) to b.coerceIn(-FAR, 1f + FAR) }
            }
            if (item.strokes.isNotEmpty()) {
                val odd = turns % 2 == 1
                return@mapNotNull moveStrokes(
                    item, if (odd) 1f / from.pageAspect else from.pageAspect, if (odd) 1f / to.pageAspect else to.pageAspect, ::move
                )
            }
            // Only a crop that cannot be mapped at all leaves the box as it was.
            val moved = corners.map { (x, y) -> move(x, y) ?: return@mapNotNull item }
            val pad = if (approximate && item.type == AnnotationType.REDACT) APPROXIMATE_MARGIN else 0f
            val left = moved.minOf { it.first } - pad; val right = moved.maxOf { it.first } + pad
            val top = moved.minOf { it.second } - pad; val bottom = moved.maxOf { it.second } + pad
            if (item.hidesContent) return@mapNotNull item.copy(x = left, y = top, width = right - left, height = bottom - top)
            if (right <= 0f || bottom <= 0f || left >= 1f || top >= 1f) return@mapNotNull null
            val x = max(0f, left); val y = max(0f, top)
            val width = min(1f, right) - x
            val height = min(1f, bottom) - y
            if (width < 0.005f || height < 0.005f) null else item.copy(x = x, y = y, width = width, height = height)
        }
    }

    /**
     * [item]'s strokes with every point moved. The brush is a share of the page width, so it is measured again where the
     * strokes now lie, on pages [oldAspect] and [newAspect] wide for their height: an eraser takes the widest it needs
     * anywhere, so nothing it covered shows, and a pen keeps its usual look. A pen drawing off the page is dropped.
     */
    private fun moveStrokes(item: PageAnnotation, oldAspect: Float, newAspect: Float, move: (Float, Float) -> Pair<Float, Float>?): PageAnnotation? {
        val radius = item.brushSize / 2f
        val widths = mutableListOf<Float>()
        val strokes = item.strokes.filter { it.isNotEmpty() }.map { stroke ->
            stroke.map { p ->
                val x = item.x + p.x * item.width; val y = item.y + p.y * item.height
                val at = move(x, y) ?: return item
                widths += (0 until 8).maxOf { i ->
                    val angle = Math.PI * i / 8
                    val rim = move(x + radius * cos(angle).toFloat(), y + radius * oldAspect * sin(angle).toFloat()) ?: return item
                    2f * hypot(rim.first - at.first, (rim.second - at.second) / newAspect)
                }
                at
            }
        }
        if (strokes.isEmpty()) return item
        val brush = if (item.hidesContent) widths.max() else widths.average().toFloat()
        val points = strokes.flatten()
        val left = points.minOf { it.first } - brush; val right = points.maxOf { it.first } + brush
        val top = points.minOf { it.second } - brush; val bottom = points.maxOf { it.second } + brush
        if (!item.hidesContent && (right <= 0f || bottom <= 0f || left >= 1f || top >= 1f)) return null
        val width = max(right - left, 0.001f); val height = max(bottom - top, 0.001f)
        return item.copy(
            x = left, y = top, width = width, height = height, brushSize = brush,
            strokes = strokes.map { stroke -> stroke.map { NormalizedPoint((it.first - left) / width, (it.second - top) / height) } }
        )
    }

    /** Mark-up is kept at most this many pages away from the page, so a steep crop gives no endless numbers. */
    private const val FAR = 8f

    /** How much a redaction placed only approximately grows on each side, as a fraction of the page. */
    private const val APPROXIMATE_MARGIN = 0.02f

    /** From the turned page back to the page as cropped: each step undoes one quarter turn clockwise. */
    private fun unturn(x: Float, y: Float, turns: Int): Pair<Float, Float> {
        var p = x to y
        repeat(turns) { p = p.second to (1f - p.first) }
        return p
    }

    /** One quarter turn clockwise per step, as [com.example.scanpro.model.PageAnnotation] rotation does. */
    private fun turn(x: Float, y: Float, turns: Int): Pair<Float, Float> {
        var p = x to y
        repeat(turns) { p = (1f - p.second) to p.first }
        return p
    }
}

/** 3×3 projective maps stored row-major. */
internal object Homography {
    /** The map taking the unit square's corners (0,0) (1,0) (1,1) (0,1) to the given quad, or null if degenerate. */
    fun squareToQuad(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): DoubleArray? {
        val dx1 = (x1 - x2).toDouble(); val dx2 = (x3 - x2).toDouble()
        val dy1 = (y1 - y2).toDouble(); val dy2 = (y3 - y2).toDouble()
        val sx = (x0 - x1 + x2 - x3).toDouble(); val sy = (y0 - y1 + y2 - y3).toDouble()
        val (g, h) = if (abs(sx) < 1e-12 && abs(sy) < 1e-12) 0.0 to 0.0 else {
            val det = dx1 * dy2 - dx2 * dy1
            if (abs(det) < 1e-12) return null
            (sx * dy2 - dx2 * sy) / det to (dx1 * sy - sx * dy1) / det
        }
        val a = x1 - x0 + g * x1; val b = x3 - x0 + h * x3
        val d = y1 - y0 + g * y1; val e = y3 - y0 + h * y3
        return doubleArrayOf(a, b, x0.toDouble(), d, e, y0.toDouble(), g, h, 1.0)
    }

    fun apply(m: DoubleArray, x: Float, y: Float): Pair<Float, Float>? {
        val w = m[6] * x + m[7] * y + m[8]
        if (abs(w) < 1e-12) return null
        return ((m[0] * x + m[1] * y + m[2]) / w).toFloat() to ((m[3] * x + m[4] * y + m[5]) / w).toFloat()
    }

    fun invert(m: DoubleArray): DoubleArray? {
        val a = m[0]; val b = m[1]; val c = m[2]; val d = m[3]; val e = m[4]; val f = m[5]; val g = m[6]; val h = m[7]; val i = m[8]
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        if (abs(det) < 1e-12) return null
        return doubleArrayOf(
            (e * i - f * h) / det, (c * h - b * i) / det, (b * f - c * e) / det,
            (f * g - d * i) / det, (a * i - c * g) / det, (c * d - a * f) / det,
            (d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det
        )
    }
}
