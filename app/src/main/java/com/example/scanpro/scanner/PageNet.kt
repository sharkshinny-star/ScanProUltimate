package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What goes into the learned page finder and what its answer means: a 256 x 256 colour picture of the frame (shrunk to fit, its rest
 * black) in, three 64 x 64 maps out (the page's surface, its edge, its corners). The maps become four corners and how sure they
 * are. Only OpenCV and Kotlin, so the desktop bench measures what the phone does. The network itself is run by [DocumentSegmenter];
 * it was trained with `scripts/ml-detector/pagenet`, whose `quad.py` does the same steps as [read].
 */
object PageNet {
    /**
     * The switch: with it off the network is never loaded and the outline is the edges' alone. Turning it on needs the owner's yes and
     * the phone checks of R106.
     */
    internal const val IS_ON = false

    const val SIZE = 256
    const val GRID = 64
    const val MAPS = 3
    const val INPUT_FLOATS = SIZE * SIZE * 3
    const val OUTPUT_FLOATS = GRID * GRID * MAPS

    /** The surface counts as page from here. */
    private const val PAGE = 0.5
    /** Two outlines that share this much of their surface are the same page. */
    const val SAME_PAGE = 0.9
    /** Sharing this much is enough when the network is not [CERTAIN]: it means the same page and the edges know better where it ends. */
    private const val ABOUT_THE_SAME = 0.7
    private const val CERTAIN = 0.8f
    /** An outline the network is less sure of than this is not used. */
    const val LEAST_SURE = 0.6f
    /** With no cell above this there is nothing like a page in the frame. */
    const val NOTHING_THERE = 0.3f
    /** The page score of an outline that the edges and the network both found. */
    const val BOTH_AGREE = 0.75f
    /** The maps are read at this many times their size. */
    private const val UP = 4

    /**
     * The page found: [points] as shares of the frame, clockwise from the top left, or null when there is none; [sure] 0 to 1, how
     * well the four corners describe the surface the network marked; [most] its strongest answer anywhere (low: nothing like a page).
     */
    class Found(val points: List<Point>?, val sure: Float, val most: Float)

    /** How far the outline is trusted ([DocumentDetection.confidence]): a crop that asks to be checked at first, ready to shoot when [sure] is high. */
    fun confidence(sure: Float): Float = (0.38f + (sure - 0.6f) * 0.8f).coerceIn(0.35f, 0.9f)

    /** How much it looks like a page ([DocumentDetection.mlPageScore]). */
    fun pageScore(sure: Float): Float = (0.5f + (sure - 0.6f)).coerceIn(0.5f, 0.95f)

    /** Whether the edges' outline, sharing [overlap] of its surface with the network's, stays. */
    fun samePage(overlap: Double, sure: Float): Boolean = overlap >= SAME_PAGE || (sure < CERTAIN && overlap >= ABOUT_THE_SAME)

    /** How much of their surface [a] and [b] share, 0 to 1. */
    fun overlap(a: List<Point>, b: List<Point>): Double {
        val p = MatOfPoint2f(*a.toTypedArray()); val q = MatOfPoint2f(*b.toTypedArray()); val both = Mat()
        try {
            val shared = Imgproc.intersectConvexConvex(p, q, both, true).toDouble()
            return shared / max(areaOf(a) + areaOf(b) - shared, 1e-9)
        } catch (_: Exception) { return 0.0 } finally { p.release(); q.release(); both.release() }
    }

    /** The share of the square the frame [width] x [height] fills. */
    private fun fitted(width: Int, height: Int): Size {
        val f = SIZE.toDouble() / max(width, height)
        return Size((width * f).roundToInt().coerceAtLeast(1).toDouble(), (height * f).roundToInt().coerceAtLeast(1).toDouble())
    }

    /** Fills [out] from the brightness [gray] and the two colour-difference planes (Cb, Cr) of any size; grey without them. */
    fun write(gray: Mat, colourPlanes: Mat?, out: FloatArray): FloatArray {
        require(gray.channels() == 1 && !gray.empty()) { "A single-channel picture is needed" }
        require(out.size >= INPUT_FLOATS) { "The input is too small" }
        val size = fitted(gray.cols(), gray.rows())
        val y = Mat(); val rgb = Mat(); val colour = Mat(); val parts = ArrayList<Mat>()
        try {
            Imgproc.resize(gray, y, size, 0.0, 0.0, if (gray.cols() > size.width) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR)
            if (colourPlanes != null && !colourPlanes.empty() && colourPlanes.channels() == 2) {
                Imgproc.resize(colourPlanes, colour, size, 0.0, 0.0, if (colourPlanes.cols() > size.width) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR)
                Core.split(colour, parts)
                Core.merge(listOf(y, parts[1], parts[0]), colour)
                Imgproc.cvtColor(colour, rgb, Imgproc.COLOR_YCrCb2RGB)
            } else Imgproc.cvtColor(y, rgb, Imgproc.COLOR_GRAY2RGB)
            val w = rgb.cols(); val h = rgb.rows()
            val bytes = ByteArray(w * h * 3)
            rgb.get(0, 0, bytes)
            out.fill(-1f, 0, INPUT_FLOATS)
            for (row in 0 until h) {
                var o = row * SIZE * 3
                var i = row * w * 3
                repeat(w * 3) { out[o++] = (bytes[i++].toInt() and 0xFF) / 127.5f - 1f }
            }
        } finally {
            y.release(); rgb.release(); colour.release(); parts.forEach(Mat::release)
        }
        return out
    }

    /** The page in the network's answer [raw] (row by row, [MAPS] values to a cell) for a frame of [width] x [height]. */
    fun read(raw: FloatArray, width: Int, height: Int): Found {
        require(raw.size >= OUTPUT_FLOATS) { "The answer is too small" }
        val page = FloatArray(GRID * GRID) { raw[it * MAPS] }
        val corners = FloatArray(GRID * GRID) { raw[it * MAPS + 2] }
        val most = page.max()
        val (q, sure) = quad(page, corners) ?: return Found(null, 0f, most)
        val size = fitted(width, height)
        val fw = size.width / SIZE * GRID; val fh = size.height / SIZE * GRID
        return Found(q.map { Point((it.x / fw).coerceIn(0.0, 1.0), (it.y / fh).coerceIn(0.0, 1.0)) }, sure, most)
    }

    private fun quad(page: FloatArray, corners: FloatArray): Pair<List<Point>, Float>? {
        val map = Mat(GRID, GRID, CvType.CV_32F); val big = Mat(); val on = Mat(); val labels = Mat(); val stats = Mat(); val centres = Mat(); val one = Mat()
        val outlines = ArrayList<MatOfPoint>(); val tree = Mat()
        try {
            map.put(0, 0, page)
            val side = (GRID * UP).toDouble()
            Imgproc.resize(map, big, Size(side, side), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Core.compare(big, Scalar(PAGE), on, Core.CMP_GT)
            val n = Imgproc.connectedComponentsWithStats(on, labels, stats, centres, 4, CvType.CV_32S)
            if (n < 2) return null
            val areas = IntArray(n) { k -> IntArray(1).also { stats.get(k, Imgproc.CC_STAT_AREA, it) }[0] }
            val which = (1 until n).maxBy { areas[it] }
            val area = areas[which].toDouble()
            if (area < 0.004 * side * side) return null
            Core.compare(labels, Scalar(which.toDouble()), one, Core.CMP_EQ)
            Imgproc.findContours(one, outlines, tree, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
            val outline = outlines.maxByOrNull { Imgproc.contourArea(it) } ?: return null
            val dots = outline.toArray()
            var q = fourOf(outline, dots)
            if (q == null || areaOf(q) > 1.35 * max(area, 1.0)) {
                val curve = MatOfPoint2f(*dots)
                val box = Array(4) { Point() }
                try { Imgproc.minAreaRect(curve).points(box) } finally { curve.release() }
                q = box.toList()
            }
            q = laid(ordered(q), dots).map { Point((it.x + 0.5) / UP, (it.y + 0.5) / UP) }.toMutableList()
            for (e in 0..3) q[e] = spotted(q[e], corners)
            return ordered(q) to covered(q, page)
        } finally {
            map.release(); big.release(); on.release(); labels.release(); stats.release(); centres.release(); one.release(); tree.release()
            outlines.forEach(Mat::release)
        }
    }

    /** The convex outline of [outline] brought down to four sides; null when it has only three. */
    private fun fourOf(outline: MatOfPoint, dots: Array<Point>): List<Point>? {
        val at = MatOfInt(); val curve = MatOfPoint2f(); val fewer = MatOfPoint2f()
        try {
            Imgproc.convexHull(outline, at)
            curve.fromArray(*at.toArray().map { dots[it] }.toTypedArray())
            Imgproc.approxPolyDP(curve, fewer, 0.004 * Imgproc.arcLength(curve, true), true)
            val h = fewer.toArray().toMutableList()
            if (h.size < 4) return null
            // Sides are taken out one by one (its two neighbours made longer until they meet), the one that adds the least area first.
            while (h.size > 4) {
                var least = Double.MAX_VALUE; var side = -1; var meet = Point()
                for (i in h.indices) {
                    val a = h[(i + h.size - 1) % h.size]; val b = h[i]; val c = h[(i + 1) % h.size]; val d = h[(i + 2) % h.size]
                    val ux = b.x - a.x; val uy = b.y - a.y; val vx = c.x - d.x; val vy = c.y - d.y
                    val den = ux * vy - uy * vx
                    if (abs(den) < 1e-9) continue
                    val t = ((d.x - a.x) * vy - (d.y - a.y) * vx) / den
                    val s = ((d.x - a.x) * uy - (d.y - a.y) * ux) / den
                    if (t < 1 - 1e-6 || s < 1 - 1e-6) continue
                    val x = Point(a.x + ux * t, a.y + uy * t)
                    val more = abs((b.x - x.x) * (c.y - x.y) - (b.y - x.y) * (c.x - x.x)) / 2
                    if (more < least) { least = more; side = i; meet = x }
                }
                if (side < 0) return null
                h[side] = meet
                h.removeAt((side + 1) % h.size)
            }
            return h
        } finally {
            at.release(); curve.release(); fewer.release()
        }
    }

    /** [q] with each side laid through the outline's own points beside it (the middle four fifths). */
    private fun laid(q: List<Point>, dots: Array<Point>): List<Point> {
        val lines = List(4) { e ->
            val p = q[e]; val r = q[(e + 1) % 4]
            val long = max(hypot(r.x - p.x, r.y - p.y), 1e-6)
            val dx = (r.x - p.x) / long; val dy = (r.y - p.y) / long
            val near = dots.filter { c ->
                val t = (c.x - p.x) * dx + (c.y - p.y) * dy; val o = -(c.x - p.x) * dy + (c.y - p.y) * dx
                t > 0.1 * long && t < 0.9 * long && abs(o) < max(3.0, 0.05 * long)
            }
            if (near.size < 8) doubleArrayOf(dx, dy, p.x, p.y) else {
                val cloud = MatOfPoint2f(*near.toTypedArray()); val line = Mat()
                try {
                    Imgproc.fitLine(cloud, line, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
                    val v = FloatArray(4); line.get(0, 0, v)
                    DoubleArray(4) { v[it].toDouble() }
                } finally { cloud.release(); line.release() }
            }
        }
        return List(4) { e ->
            val a = lines[(e + 3) % 4]; val b = lines[e]
            val den = a[0] * b[1] - a[1] * b[0]
            if (abs(den) < 0.1) q[e] else {
                val t = ((b[2] - a[2]) * b[1] - (b[3] - a[3]) * b[0]) / den
                Point(a[2] + a[0] * t, a[3] + a[1] * t).takeIf { hypot(it.x - q[e].x, it.y - q[e].y) < 0.12 * GRID * UP } ?: q[e]
            }
        }
    }

    /** Corner [p] drawn towards the spot the network marked near it in [corners], by how strong that is. */
    private fun spotted(p: Point, corners: FloatArray): Point {
        val x = (p.x - 0.5).toInt(); val y = (p.y - 0.5).toInt()
        val x0 = max(0, x - 3); val x1 = min(GRID, x + 5); val y0 = max(0, y - 3); val y1 = min(GRID, y + 5)
        var best = 0f; var bx = 0; var by = 0
        for (r in y0 until y1) for (c in x0 until x1) if (corners[r * GRID + c] > best) { best = corners[r * GRID + c]; bx = c; by = r }
        if (best <= 0.35f) return p
        var sx = 0.0; var sy = 0.0; var s = 0.0
        for (r in max(0, by - 1)..min(GRID - 1, by + 1)) for (c in max(0, bx - 1)..min(GRID - 1, bx + 1)) {
            val v = corners[r * GRID + c].toDouble().let { it * it }
            sx += c * v; sy += r * v; s += v
        }
        val w = 0.6 * min(1f, best)
        return Point(p.x * (1 - w) + (sx / s + 0.5) * w, p.y * (1 - w) + (sy / s + 0.5) * w)
    }

    /** How far [q] and the surface in [page] are the same, 0 to 1. */
    private fun covered(q: List<Point>, page: FloatArray): Float {
        val inside = Mat.zeros(GRID, GRID, CvType.CV_8U)
        val shape = MatOfPoint(*q.map { Point(((it.x - 0.5) * 16).roundToInt().toDouble(), ((it.y - 0.5) * 16).roundToInt().toDouble()) }.toTypedArray())
        val bytes = ByteArray(GRID * GRID)
        try {
            Imgproc.fillConvexPoly(inside, shape, Scalar(255.0), Imgproc.LINE_AA, 4)
            inside.get(0, 0, bytes)
        } finally { inside.release(); shape.release() }
        var both = 0.0; var a = 0.0; var b = 0.0
        for (k in bytes.indices) {
            val f = (bytes[k].toInt() and 0xFF) / 255.0
            both += min(f, page[k].toDouble()); a += f; b += page[k]
        }
        return (both / max(a + b - both, 1e-6)).toFloat()
    }

    /** Clockwise, from the corner nearest the top left. */
    private fun ordered(q: List<Point>): List<Point> {
        val cx = q.sumOf { it.x } / q.size; val cy = q.sumOf { it.y } / q.size
        val round = q.sortedBy { atan2(it.y - cy, it.x - cx) }
        val first = round.indices.minBy { round[it].x + round[it].y }
        return List(round.size) { round[(first + it) % round.size] }
    }

    private fun areaOf(q: List<Point>): Double = abs(q.indices.sumOf { k -> val a = q[k]; val b = q[(k + 1) % q.size]; a.x * b.y - a.y * b.x }) / 2
}
