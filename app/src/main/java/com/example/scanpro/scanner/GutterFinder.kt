package com.example.scanpro.scanner

import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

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

/**
 * Document mode: an outline that takes in a strip of an open book's facing page is cut at the fold, so only the page
 * that was meant is kept. On DocScanner's dev photos of a booklet (D21, D22) the outline ran along the facing page's
 * curled edge, or along the frame border where the frame cut that page off, and both corners on that side were 40 to
 * 90 px out. [GutterFinder] (F415) does this in Book mode from an edge line and one shade number; in Document mode a
 * wrong cut loses part of a normal page, so the cut here needs much more.
 *
 * What a fold looks like, measured on those photos at the detector's working size (900 px): the paper level across
 * the outline (text removed: the 75th percentile along each of [SEGMENTS] stretches of the side) has one dark line
 * 6 to 14 % in from a long side, over the whole height, with brighter paper on both sides of it ([Evidence.valley]). The
 * strip beyond it is the facing page rising out of the gutter: its paper brightens away from the fold in one smooth
 * ramp ([Evidence.ramp]), it is darker than a band as wide just inside the fold ([Evidence.shade]), and no text of the
 * kept page comes near the fold, which runs in that page's inner margin ([Evidence.inkFree]).
 *
 * What it must not be taken for, and what tells them apart (drawn in the bench's `f_` scenes, measured on the dev
 * splits' tables and forms):
 * - a printed rule (a margin rule, a table's border, a line between columns): the same flat paper on both sides, no ramp;
 * - a printed dark band or a column of shaded boxes (SmartDoc's tax forms): a jump back to paper, not a ramp, and print
 *   right beside it;
 * - a tinted margin band or a hard shadow beside a rule (the T96 review's cases): flat, no ramp;
 * - a soft shadow over the page's edge: darker towards the edge, the ramp runs the wrong way;
 * - a crease in a sheet that lies flat again: a thin line, a flat step at most, no ramp;
 * - a thin soft shadow band down the page (a cable, a pen held over it): as dark on both sides, no shade;
 * - two sheets with the desk between them: both paper edges are jumps;
 * - a spread, a sheet folded in half, two columns: the line is in the middle, outside [MAX_INSET]; a receipt is too
 *   narrow ([MIN_ASPECT]); a fold across the short sides is not looked for.
 *
 * Where the frame cuts the facing page off, only its shaded part next to the fold is in the picture and the ramp is
 * weak. Then ([Evidence.onBorder]) the cut needs instead a clearly darker strip ([BORDER_MIN_SHADE]) and a kink
 * ([Evidence.kink]): the strip's top or bottom edge leaves the line of the kept page's edge, as two leaves of a book
 * do and one flat sheet cannot. The strip cut off there is at most [BORDER_MAX_INSET] of the width, elsewhere [MAX_INSET].
 *
 * Works on the blurred grey bytes alone, so it runs in JVM unit tests.
 */
object BookFoldCut {
    /** Stretches along the side the evidence is counted over. */
    const val SEGMENTS = 16
    private const val SAMPLES = 10
    private const val FROM = 0.05
    private const val TO = 0.95

    /** The outline's short sides against its long ones: a receipt is narrower and never an open book's page. */
    const val MIN_ASPECT = 0.58
    /** The same after the cut. */
    const val MIN_KEPT_ASPECT = 0.5
    /** Shorter adjacent sides than this (px) leave too few columns to tell a ramp from a rule. */
    const val MIN_DEPTH = 150.0

    /** The fold's greatest and least distance from the side, as a share of the adjacent sides; the greater end must reach [MIN_INSET]. */
    const val MAX_INSET = 0.2
    const val BORDER_MAX_INSET = 0.14
    const val MIN_INSET = 0.04
    /** How much the fold may lean against the side, as a share of the adjacent sides (the dev photos: up to 0.07). */
    private const val MAX_TILT = 0.09

    /** How far the paper on each side is looked for, and the near reach that makes a line a line, as shares of the adjacent sides. */
    private const val REACH = 0.12
    private const val LINE_REACH = 0.016
    private const val LINE_CAP = 30
    /** The quick look's share of [MIN_LINE] below which the side is not looked at closely. */
    private const val ROUGH_SHARE = 0.6
    /** Mean depth of the line below the paper within [LINE_REACH] on both sides, grey levels (the dev folds: 16.8 to 30). */
    const val MIN_LINE = 12.0

    private const val VALLEY_LEVELS = 15
    private const val RAMP_LEVELS = 12
    private const val RAMP_LENGTH = 0.025
    private const val RAMP_MAX_STEP = 0.4
    private const val INK_LEVELS = 20
    private const val INK_SKIP = 0.012
    private const val INK_WIDTH = 0.02

    /**
     * Stretches of [SEGMENTS] that must show each sign, and the shade in grey levels. The dev folds inside the frame (six
     * photos): valley 16, ramp 15 or 16, ink-free 14 or 15, shade 15 to 25. The other lines of the dev splits (about 290
     * sides with a rule, a table or a form's boxes): ramp 8 at most, and ink-free 9 at most where the ramp is over 5.
     */
    const val MIN_VALLEY = 14
    const val MIN_RAMP = 12
    const val MIN_INK_FREE = 11
    const val MIN_SHADE = 10.0

    /**
     * With the strip cut off by the frame (dev: ramp 9 and 7, shade 32 and 55, kink 9 and 7 px). The fold may run into the
     * outline's corner there, so the valley is asked of the stretches where the strip is at least [BORDER_STRIP_PX] wide
     * (dev: 12 of 13 and 16 of 16), and most stretches must be that wide.
     */
    private const val BORDER_STRIP_PX = 6
    const val BORDER_MIN_WIDE = 10
    const val BORDER_VALLEY_MISSES = 2
    const val BORDER_MIN_RAMP = 4
    const val BORDER_MIN_SHADE = 25.0
    /** The kink as a share of the cut side's length, and in px; flat pages of the dev split: half under 0.1 %, one in ten over 0.5 %. */
    const val MIN_KINK = 0.007
    private const val MIN_KINK_PX = 5.0
    private const val EDGE_STEP = 18.0
    private const val EDGE_MAX_RMS = 3.5

    /**
     * What one long side showed along its best line. [insetStart] and [insetEnd] are the fold's distance from the
     * side at its two corners, as shares of the adjacent sides; [lineScore] is in grey levels; [valley], [ramp] and
     * [inkFree] count stretches of [SEGMENTS]; [shade] is in grey levels; [kink] is in px (0 when it could not be measured).
     */
    class Evidence(
        val side: Int, val onBorder: Boolean, val insetStart: Double, val insetEnd: Double, val lineScore: Double,
        val valley: Int, val ramp: Int, val inkFree: Int, val shade: Double, val kink: Double, val accepted: Boolean
    )

    class Cut(val points: List<Point>, val evidence: Evidence)

    /**
     * The outline [points] (TL, TR, BR, BL at the scale of [gray]) cut at a book's fold, or null when the signs of one are
     * not all there. [gray] is the blurred grey picture, [cols] x [rows], and is asked for only when the outline's shape allows a cut.
     */
    fun find(points: List<Point>, cols: Int, rows: Int, gray: () -> ByteArray): Cut? {
        val found = measure(points, cols, rows, gray).filter { it.evidence.accepted }
        // A fold on both long sides is not one page with a strip of the next.
        return found.singleOrNull()
    }

    /** Both long sides' best lines with what they showed, for the bench and the tests; [find] takes the one that is accepted. */
    fun measure(points: List<Point>, cols: Int, rows: Int, gray: () -> ByteArray): List<Cut> {
        if (points.size != 4 || cols < 8 || rows < 8) return emptyList()
        val length = DoubleArray(4) { dist(points[it], points[(it + 1) % 4]) }
        val firstLong = if (length[0] + length[2] >= length[1] + length[3]) 0 else 1
        val longSum = length[firstLong] + length[firstLong + 2]
        val shortSum = length[firstLong + 1] + length[(firstLong + 3) % 4]
        if (longSum <= 0.0 || shortSum / longSum < MIN_ASPECT || shortSum / 2 < MIN_DEPTH) return emptyList()
        val frame = Frame(gray(), cols, rows)
        if (frame.gray.size < cols * rows) return emptyList()
        return listOf(firstLong, firstLong + 2).mapNotNull { side -> measureSide(points, side, frame) }
    }

    private class Frame(val gray: ByteArray, val cols: Int, val rows: Int) {
        fun at(x: Double, y: Double): Int {
            if (x < 0.0 || y < 0.0) return -1
            val xi = x.toInt(); val yi = y.toInt()
            return if (xi >= cols || yi >= rows) -1 else gray[yi * cols + xi].toInt() and 255
        }
    }

    private fun dist(a: Point, b: Point) = hypot(b.x - a.x, b.y - a.y)

    private fun measureSide(points: List<Point>, side: Int, frame: Frame): Cut? {
        val a = points[side]; val b = points[(side + 1) % 4]
        val aIn = points[(side + 3) % 4]; val bIn = points[(side + 2) % 4]
        val depth = (dist(a, aIn) + dist(b, bIn)) / 2
        val margin = 0.012 * max(frame.cols, frame.rows)
        val onBorder = (a.x < margin && b.x < margin) || (a.y < margin && b.y < margin) ||
            (a.x > frame.cols - margin && b.x > frame.cols - margin) || (a.y > frame.rows - margin && b.y > frame.rows - margin)
        val maxInset = if (onBorder) BORDER_MAX_INSET else MAX_INSET
        val columns = min(((maxInset + REACH) * depth).toInt() + 3, (0.5 * depth).toInt())
        if (columns < 24) return null

        // Most outlines have no line at all here, so a quick look comes first: every second column, half the samples.
        val roughColumns = (columns + 1) / 2
        val rough = Array(SEGMENTS) { IntArray(roughColumns) }
        levels(frame, a, b, aIn, bIn, depth, roughColumns, 2, SAMPLES / 2, rough, null)
        val hint = bestLine(rough, roughColumns, 2, depth, maxInset) ?: return null
        if (hint.score < ROUGH_SHARE * MIN_LINE * SEGMENTS) return null

        val level = Array(SEGMENTS) { IntArray(columns) }
        val ink = Array(SEGMENTS) { IntArray(columns) }
        levels(frame, a, b, aIn, bIn, depth, columns, 1, SAMPLES, level, ink)
        val best = bestLine(level, columns, 1, depth, maxInset) ?: return null
        if (best.score < 0.8 * MIN_LINE * SEGMENTS) return null
        val line = best.strength
        val lineScore = best.score.toDouble() / SEGMENTS

        // What each stretch shows at the line.
        val reach = max(6, (REACH * depth).toInt())
        val skip = max(4, (INK_SKIP * depth).roundToInt())
        val inkWidth = max(4, (INK_WIDTH * depth).toInt())
        var valley = 0; var ramp = 0; var inkFree = 0; var shadeSum = 0.0; var wide = 0
        val foldAt = IntArray(SEGMENTS)
        for (s in 0 until SEGMENTS) {
            val row = level[s]
            val k0 = best.column(s)
            var kf = max(2, k0 - 2)
            for (k in max(2, k0 - 2)..min(columns - 3, k0 + 2)) if (line[s][k] > line[s][kf]) kf = k
            foldAt[s] = kf
            if (kf >= BORDER_STRIP_PX) wide++
            val floor = row[kf]
            if (floor < 0) continue
            val lo = max(1, kf - reach)
            var paperInside = floor
            for (k in kf + 1 until min(columns, kf + reach)) if (row[k] > paperInside) paperInside = row[k]
            var paperStrip = -1
            for (k in lo until kf) if (row[k] > paperStrip) paperStrip = row[k]
            if (paperStrip >= 0 && paperStrip - floor >= VALLEY_LEVELS && paperInside - floor >= VALLEY_LEVELS && line[s][kf] >= 4) valley++
            // The ramp: from just beyond the fold's own dark line out to the strip's brightest paper, in small steps.
            val q = kf - skip
            if (q > lo && row[q] >= 0) {
                var top = -1; var stripTop = lo
                for (k in lo..q) if (row[k] > top) { top = row[k]; stripTop = k }
                val rise = top - row[q]
                var step = 0
                for (k in stripTop until q - 1) if (row[k] >= 0 && row[k + 2] >= 0) step = max(step, abs(row[k + 2] - row[k]))
                if (rise >= RAMP_LEVELS && kf - stripTop >= RAMP_LENGTH * depth && step <= max(8.0, RAMP_MAX_STEP * rise)) ramp++
            }
            var inkNear = 0
            for (k in kf + skip until min(columns, kf + skip + inkWidth)) if (ink[s][k] > inkNear) inkNear = ink[s][k]
            if (inkNear < INK_LEVELS) inkFree++
            var strip = 0.0; var stripCount = 0
            for (k in 1 until kf - 1) if (row[k] >= 0) { strip += row[k]; stripCount++ }
            var band = 0.0; var bandCount = 0
            for (k in kf + 2 until min(columns, 2 * kf + 2)) if (row[k] >= 0) { band += row[k]; bandCount++ }
            if (stripCount > 0 && bandCount > 0) shadeSum += band / bandCount - strip / stripCount
        }
        val shade = shadeSum / SEGMENTS

        // The fold as one straight line through the stretches' darkest columns, out to the side's two corners.
        var st = 0.0; var sk = 0.0; var stt = 0.0; var stk = 0.0
        for (s in 0 until SEGMENTS) {
            val t = FROM + (TO - FROM) * (s + 0.5) / SEGMENTS
            st += t; sk += foldAt[s]; stt += t * t; stk += t * foldAt[s]
        }
        val slope = (SEGMENTS * stk - st * sk) / (SEGMENTS * stt - st * st)
        val offset = (sk - slope * st) / SEGMENTS
        val insetStart = max(0.0, offset) / depth
        val insetEnd = max(0.0, offset + slope) / depth

        // The paper's edge at both ends of the fold: where the kept page's edge runs (the new corner is put on it), and
        // how far the strip's edge leaves that line.
        val sideLength = dist(a, b)
        val startEdge = edgeAtEnd(frame, a, aIn, points, insetStart, sideLength)
        val endEdge = edgeAtEnd(frame, b, bIn, points, insetEnd, sideLength)
        val kink = max(startEdge.kink, endEdge.kink)

        val cut = points.toMutableList()
        cut[side] = startEdge.corner; cut[(side + 1) % 4] = endEdge.corner
        val keptDepth = (dist(cut[side], aIn) + dist(cut[(side + 1) % 4], bIn)) / 2
        val keptAspect = keptDepth / max(1.0, (dist(cut[side], cut[(side + 1) % 4]) + dist(aIn, bIn)) / 2)
        val shaped = keptAspect >= MIN_KEPT_ASPECT && QuadGeometry.isConvex(cut.map { QuadGeometry.P(it.x, it.y) })
        val accepted = shaped && lineScore >= MIN_LINE && inkFree >= MIN_INK_FREE && (
            if (onBorder) wide >= BORDER_MIN_WIDE && valley >= wide - BORDER_VALLEY_MISSES && ramp >= BORDER_MIN_RAMP && shade >= BORDER_MIN_SHADE &&
                kink >= max(MIN_KINK_PX, MIN_KINK * sideLength)
            else valley >= MIN_VALLEY && ramp >= MIN_RAMP && shade >= MIN_SHADE
        )
        return Cut(cut, Evidence(side, onBorder, insetStart, insetEnd, lineScore, valley, ramp, inkFree, shade, kink, accepted))
    }

    /**
     * The paper level of every stretch at [columns] depths, [stride] px apart: the 75th percentile of [samples] places
     * along the stretch, which text does not reach; -1 where the stretch is off the frame. [ink], when asked for, is that
     * level minus the darkest place.
     */
    private fun levels(
        frame: Frame, a: Point, b: Point, aIn: Point, bIn: Point, depth: Double, columns: Int, stride: Int, samples: Int,
        level: Array<IntArray>, ink: Array<IntArray>?
    ) {
        val sorted = IntArray(samples)
        // Where along the side each place is, worked out once: this runs on every frame.
        val along = DoubleArray(SEGMENTS * samples) { i -> FROM + (TO - FROM) * (i / samples + (i % samples + 0.5) / samples) / SEGMENTS }
        for (k in 0 until columns) {
            val u = k * stride / depth
            val x0 = a.x + (aIn.x - a.x) * u; val y0 = a.y + (aIn.y - a.y) * u
            val dx = b.x + (bIn.x - b.x) * u - x0; val dy = b.y + (bIn.y - b.y) * u - y0
            for (s in 0 until SEGMENTS) {
                var n = 0
                for (m in 0 until samples) {
                    val t = along[s * samples + m]
                    val v = frame.at(x0 + dx * t, y0 + dy * t)
                    if (v < 0) continue
                    var i = n
                    while (i > 0 && sorted[i - 1] > v) { sorted[i] = sorted[i - 1]; i-- }
                    sorted[i] = v; n++
                }
                if (n < (samples + 1) / 2) { level[s][k] = -1; ink?.let { it[s][k] = 0 } } else {
                    level[s][k] = sorted[(n - 1) * 3 / 4]
                    ink?.let { it[s][k] = level[s][k] - sorted[0] }
                }
            }
        }
    }

    /** A line through the stretches: column [a] in the first, [b] in the last. [strength] is how far each column is below the paper near it. */
    private class Line(val strength: Array<IntArray>, val score: Int, val a: Int, val b: Int) {
        fun column(s: Int) = a + ((b - a) * s.toDouble() / (SEGMENTS - 1)).roundToInt()
    }

    /**
     * The darkest straight line over all stretches of [level] ([columns] columns, [stride] px apart), within [maxInset]
     * of the side and leaning [MAX_TILT] at most; null when the outline is too narrow to hold one.
     */
    private fun bestLine(level: Array<IntArray>, columns: Int, stride: Int, depth: Double, maxInset: Double): Line? {
        // How far each column is below the paper within the near reach on both sides: a line, whatever is further away.
        val near = max(2, (LINE_REACH * depth / stride).roundToInt().coerceAtLeast(4 / stride))
        val edge = 2 / stride
        val strength = Array(SEGMENTS) { s ->
            val row = level[s]
            IntArray(columns) { k ->
                if (k < edge || k >= columns - edge || row[k] < 0) 0 else {
                    var left = -1; var right = -1
                    for (j in max(0, k - near) until k) if (row[j] > left) left = row[j]
                    for (j in k + 1..min(columns - 1, k + near)) if (row[j] > right) right = row[j]
                    if (left < 0 || right < 0) 0 else max(0, min(left, right) - row[k])
                }
            }
        }
        // The same, the best within 2 px and capped, so a line that bends a little or is very dark in places counts evenly.
        val capped = Array(SEGMENTS) { s ->
            IntArray(columns) { k ->
                var top = 0
                for (j in max(0, k - edge)..min(columns - 1, k + edge)) if (strength[s][j] > top) top = strength[s][j]
                min(LINE_CAP, top)
            }
        }
        val kMin = (3 + stride - 1) / stride; val kMax = min(columns - 1 - kMin, (maxInset * depth / stride).toInt())
        val tilt = (MAX_TILT * depth / stride).toInt(); val minEnd = MIN_INSET * depth / stride
        if (kMax <= kMin) return null
        var bestScore = -1; var bestA = 0; var bestB = 0
        // How far a line that ends d columns further in than it starts has come at each stretch, for every lean allowed.
        val lean = Array(2 * tilt + 1) { d -> IntArray(SEGMENTS) { st -> ((d - tilt) * st.toDouble() / (SEGMENTS - 1)).roundToInt() } }
        fun consider(ka: Int, kb: Int) {
            if (ka < kMin || kb < kMin || ka > kMax || kb > kMax || abs(ka - kb) > tilt || max(ka, kb) < minEnd) return
            val offsets = lean[kb - ka + tilt]
            var sum = 0
            for (s in 0 until SEGMENTS) sum += capped[s][ka + offsets[s]]
            if (sum > bestScore) { bestScore = sum; bestA = ka; bestB = kb }
        }
        // Every 2 px first, then every px round the best line.
        val step = 2 / stride
        var ka = kMin
        while (ka <= kMax) { var kb = max(kMin, ka - tilt); while (kb <= min(kMax, ka + tilt)) { consider(ka, kb); kb += step }; ka += step }
        if (step > 1 && bestScore >= 0) { val coarseA = bestA; val coarseB = bestB; for (da in -2..2) for (db in -2..2) consider(coarseA + da, coarseB + db) }
        return if (bestScore < 0) null else Line(strength, bestScore, bestA, bestB)
    }

    private class EndEdge(val corner: Point, val kink: Double)

    /**
     * One end of the fold: [corner] is the cut side's corner there, [far] the outline's next corner along the adjacent
     * side, [inset] the fold's share of that side. The paper's edge is looked for across the adjacent side, beyond
     * the fold (the kept page) and before it (the strip). Returns the kept page's corner (on its edge when that was found,
     * otherwise on the outline's side) and the kink: the strip's mean distance from the line of the kept page's edge,
     * 0 when either edge was not found or the strip lies on both sides of that line.
     */
    private fun edgeAtEnd(frame: Frame, corner: Point, far: Point, points: List<Point>, inset: Double, sideLength: Double): EndEdge {
        val length = dist(corner, far)
        val dx = (far.x - corner.x) / length; val dy = (far.y - corner.y) / length
        var nx = -dy; var ny = dx
        val cx = points.sumOf { it.x } / 4; val cy = points.sumOf { it.y } / 4
        if ((cx - corner.x) * nx + (cy - corner.y) * ny < 0) { nx = -nx; ny = -ny } // (nx, ny) points into the outline
        val foldAt = inset * length
        val plain = Point(corner.x + dx * foldAt, corner.y + dy * foldAt)
        val range = (0.035 * sideLength).roundToInt().coerceIn(8, 24)
        val profile = DoubleArray(2 * range + 5)

        /** Where the strongest dark-to-light step (into the outline) crosses the adjacent side at [along] px from the corner, or NaN. */
        fun edge(along: Double): Double {
            val px = corner.x + dx * along; val py = corner.y + dy * along
            for (i in profile.indices) {
                val d = i - range - 2
                var sum = 0.0
                for (o in -1..1) {
                    val v = frame.at(px + nx * d + dx * o, py + ny * d + dy * o)
                    if (v < 0) { sum = Double.NaN; break }
                    sum += v
                }
                profile[i] = sum / 3
            }
            var best = -1; var bestStep = EDGE_STEP
            for (i in 2 until profile.size - 2) {
                val step = profile[i + 2] - profile[i - 2]
                if (step >= bestStep) { bestStep = step; best = i }
            }
            if (best < 0) return Double.NaN
            var weight = 0.0; var moment = 0.0
            for (i in max(2, best - 2)..min(profile.size - 3, best + 2)) {
                val step = profile[i + 2] - profile[i - 2]
                if (step > 0) { weight += step; moment += step * i }
            }
            return moment / weight - range - 2
        }

        // The kept page's edge: twelve places beyond the fold, a straight line through them.
        val span = min(max(50.0, 2 * foldAt), 0.5 * length - foldAt)
        if (span < 20.0) return EndEdge(plain, 0.0)
        var n = 0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        val xs = DoubleArray(12); val ys = DoubleArray(12)
        for (i in 0 until 12) {
            val x = foldAt + 5 + span * i / 11
            val e = edge(x)
            if (e.isNaN()) continue
            xs[n] = x; ys[n] = e; n++
            sx += x; sy += e; sxx += x * x; sxy += x * e
        }
        if (n < 8) return EndEdge(plain, 0.0)
        val beta = (n * sxy - sx * sy) / (n * sxx - sx * sx)
        val alpha = (sy - beta * sx) / n
        var square = 0.0
        for (i in 0 until n) { val r = ys[i] - (alpha + beta * xs[i]); square += r * r }
        if (sqrt(square / n) > EDGE_MAX_RMS) return EndEdge(plain, 0.0)
        val shift = alpha + beta * foldAt
        val onEdge = if (abs(shift) <= range) Point(plain.x + nx * shift, plain.y + ny * shift) else plain

        // The strip's edge against that line.
        if (foldAt < 10.0) return EndEdge(onEdge, 0.0)
        var places = 0; var seen = 0; var sum = 0.0; var sumAbs = 0.0
        var x = 3.0
        while (x < foldAt - 3.0) {
            places++
            val e = edge(x)
            if (!e.isNaN()) { val r = e - (alpha + beta * x); seen++; sum += r; sumAbs += abs(r) }
            x += 2.0
        }
        if (seen < 3 || seen < 0.6 * places) return EndEdge(onEdge, 0.0)
        // Every place on one side of the line: a kink or a step, not an edge found now here, now there.
        val kink = if (abs(sum) >= 0.7 * sumAbs) sumAbs / seen else 0.0
        return EndEdge(onEdge, kink)
    }
}
