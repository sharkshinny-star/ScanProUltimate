package com.example.scanpro.scanner

import org.opencv.core.Point
import kotlin.math.hypot

/**
 * F415 (T97 round 3): the gutter of an open book. On DocScanner's textbook photos the outline often ran along the book's
 * outer edge on the binding side, taking in a strip of the curled facing page (both corners on that side 50 to 110 px
 * off, the other two exact). The fold is a long straight edge just inside that side.
 *
 * For each side of an outline (ordered TL, TR, BR, BL at the edge map's scale) the finder tries inner lines whose ends
 * slide [MIN_INSET] to [MAX_INSET] of the way along the two adjacent sides (each end on its own, so the line may tilt a
 * little against the side) and keeps the one with most of its length on an edge pixel ([edges] non-zero within
 * [REACH] px). The outline is cut there only when exactly one side has such a line ([MIN_SUPPORT]), no other side
 * comes near ([OTHER_SIDE_MAX]) and that side is one of the outline's two longer ones: a printed frame or a table inside
 * a page has lines along two or more sides, ruled lines and heading rules run along the short sides, an open book has
 * one fold along a long side. On DocScanner val the folds reach 0.95 to 1.00, the false lines 0.80 to 0.88. Kept apart
 * from [DocumentEdgeDetector] so it runs in JVM unit tests.
 */
object GutterFinder {
    /** Mean of [gray] over the strip between side [side] and the line [inset] in, minus the mean of the band as wide inside it. */
    private fun stripShade(points: List<Point>, side: Int, inset: Double, gray: ByteArray, cols: Int, rows: Int): Double {
        val a = points[side]; val b = points[(side + 1) % 4]
        val aIn = points[(side + 3) % 4]; val bIn = points[(side + 2) % 4]
        fun at(t: Double, depth: Double): Int? {
            val x0 = a.x + (aIn.x - a.x) * depth; val y0 = a.y + (aIn.y - a.y) * depth
            val x1 = b.x + (bIn.x - b.x) * depth; val y1 = b.y + (bIn.y - b.y) * depth
            val x = (x0 + (x1 - x0) * t).toInt(); val y = (y0 + (y1 - y0) * t).toInt()
            return if (x in 0 until cols && y in 0 until rows) gray[y * cols + x].toInt() and 255 else null
        }
        var strip = 0.0; var ns = 0; var band = 0.0; var nb = 0
        for (k in 0 until 40) {
            val t = 0.1 + 0.8 * k / 39
            for (f in listOf(0.25, 0.5, 0.75)) {
                at(t, inset * f)?.let { strip += it; ns++ }
                at(t, inset * (1 + f))?.let { band += it; nb++ }
            }
        }
        return if (ns == 0 || nb == 0) 0.0 else band / nb - strip / ns
    }


    const val MIN_INSET = 0.03
    const val MAX_INSET = 0.18
    private const val STEP = 0.005
    private const val COARSE_STEP = 0.02
    private const val MAX_TILT = 0.04
    const val MIN_SUPPORT = 0.9
    const val OTHER_SIDE_MAX = 0.6
    private const val REACH = 1
    /**
     * T96 review of F415: the strip beyond a real fold is the facing page, curled and shaded, darker than the paper just
     * inside the fold; a printed margin rule on a flat page has the same paper on both sides, and is not cut. On DocScanner
     * val the folds measure 24.7 to 28.7 levels, the bench's flat pages with a margin rule (`marginrule`, `m_`) 0.0.
     */
    const val MIN_STRIP_SHADE = 12.0
    private const val SAMPLES = 40

    class Cut(val points: List<Point>, val side: Int, val support: Double, val inset: Double, val stripShade: Double)

    /** The outline [points] cut at its gutter, or null when there is no clear one; [gray] (same size, read only when a fold line is found) adds the facing-page check. */
    fun find(points: List<Point>, edges: ByteArray, cols: Int, rows: Int, gray: (() -> ByteArray)? = null): Cut? {
        fun edgeNear(x: Double, y: Double): Boolean {
            val xi = x.toInt(); val yi = y.toInt()
            for (dy in -REACH..REACH) for (dx in -REACH..REACH) {
                val px = xi + dx; val py = yi + dy
                if (px < 0 || py < 0 || px >= cols || py >= rows) continue
                if (edges[py * cols + px].toInt() != 0) return true
            }
            return false
        }
        fun support(a: Point, b: Point): Double = (0 until SAMPLES).count { k ->
            val t = 0.08 + 0.84 * k / (SAMPLES - 1)
            edgeNear(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }.toDouble() / SAMPLES
        if (points.size != 4) return null
        // Shorter sides than this give a line too short to tell a fold from text.
        if ((0 until 4).any { i -> hypot(points[(i + 1) % 4].x - points[i].x, points[(i + 1) % 4].y - points[i].y) < 60.0 }) return null
        // A side along the frame border is where the frame cut the page off, not a book's edge: nothing is searched there.
        val margin = 0.012 * maxOf(cols, rows)
        fun alongBorder(a: Point, b: Point) = (a.x < margin && b.x < margin) || (a.y < margin && b.y < margin) ||
            (a.x > cols - margin && b.x > cols - margin) || (a.y > rows - margin && b.y > rows - margin)
        val best = (0 until 4).map { i ->
            val a = points[i]; val b = points[(i + 1) % 4]
            if (alongBorder(a, b)) return@map Triple(0.0, a, b)
            val aIn = points[(i + 3) % 4]; val bIn = points[(i + 2) % 4]
            var top = Triple(-1.0, a, b); var topT1 = 0.0; var topT2 = 0.0
            fun scan(t1From: Double, t1To: Double, t2From: Double, t2To: Double, step: Double) {
                var t1 = maxOf(MIN_INSET, t1From)
                while (t1 <= minOf(MAX_INSET, t1To) + 1e-9) {
                    var t2 = maxOf(MIN_INSET, t1 - MAX_TILT, t2From)
                    while (t2 <= minOf(MAX_INSET, t1 + MAX_TILT, t2To) + 1e-9) {
                        val p = Point(a.x + (aIn.x - a.x) * t1, a.y + (aIn.y - a.y) * t1)
                        val q = Point(b.x + (bIn.x - b.x) * t2, b.y + (bIn.y - b.y) * t2)
                        val s = support(p, q)
                        if (s > top.first) { top = Triple(s, p, q); topT1 = t1; topT2 = t2 }
                        t2 += step
                    }
                    t1 += step
                }
            }
            // Coarse to fine: every 2 % of the adjacent sides, then every 0.5 % round the best line.
            scan(MIN_INSET, MAX_INSET, MIN_INSET, MAX_INSET, COARSE_STEP)
            if (top.first > 0.0) scan(topT1 - COARSE_STEP, topT1 + COARSE_STEP, topT2 - COARSE_STEP, topT2 + COARSE_STEP, STEP)
            top
        }
        val ranked = best.indices.sortedByDescending { best[it].first }
        val side = ranked[0]
        val (s, p, q) = best[side]
        if (s < MIN_SUPPORT || best[ranked[1]].first > OTHER_SIDE_MAX) return null
        // A book is bound along a page's long side: a line along a short side is a ruled line or a heading rule.
        fun length(i: Int) = hypot(points[(i + 1) % 4].x - points[i].x, points[(i + 1) % 4].y - points[i].y)
        if (length(side) + length((side + 2) % 4) < length((side + 1) % 4) + length((side + 3) % 4)) return null
        val cut = points.toMutableList()
        cut[side] = p; cut[(side + 1) % 4] = q
        val a = points[side]
        val inset = hypot(p.x - a.x, p.y - a.y) / hypot(points[(side + 3) % 4].x - a.x, points[(side + 3) % 4].y - a.y)
        // How much darker the strip beyond the fold is than a band of the same width just inside it (grey levels).
        val shade = if (gray == null) 0.0 else stripShade(points, side, inset, gray(), cols, rows)
        if (gray != null && shade < MIN_STRIP_SHADE) return null
        return Cut(cut, side, s, inset, shade)
    }
}
