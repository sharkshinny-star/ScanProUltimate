package com.example.scanpro.scanner

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * The page round a block printed on it. A ruled table, a framed form or a dense block of text has edges on all four sides, and
 * when the page's own outline does not close (the page runs off the frame, touches another sheet, or lies on a pale desk) that
 * block was the best outline found, so the photo was cut to the table and the rest of the page was lost.
 *
 * The block gives itself away: beside each of its sides there is more paper, as light as the paper between its own print.
 * Then the print is wiped from a half-size copy (a grey closing wider than any stroke or rule), which leaves only what is
 * bigger than print: the page against its surface, however faint. From each side of the block the first straight
 * edge met on the way out is the page's. A side may lie on the frame, for a page cut off by it.
 *
 * Costs a few hundred pixel reads for an outline that is no such block; the search runs only for one that is.
 */
internal object PrintedBlockPage {
    class Page(val points: List<Point>, val support: Double)

    /**
     * The live camera's answers, so the search does not run on every frame: while the same block wins, the page found round it
     * (or that there is none) stands for [REUSED] more frames, moved along with the block. The outline drawn is the one a photo
     * would be cut to, without its cost each time. One per camera, used from its analysis thread only.
     */
    class Memory {
        private var block: List<Point>? = null
        private var page: Page? = null
        private var left = 0

        fun find(block: List<Point>, gray: Mat): Page? {
            val known = this.block
            if (known != null && left > 0 && near(known, block, NEAR * max(gray.cols(), gray.rows()))) {
                left--
                return page?.let { Page(moved(it.points, known, block, gray.cols(), gray.rows()), it.support) }
            }
            return find(block, gray, null).also { this.block = block; page = it; left = REUSED }
        }
    }

    /** How many frames an answer stands for after the one it was found on, and how far (of the long side) the block may move. */
    private const val REUSED = 5
    private const val NEAR = 0.04

    private fun near(a: List<Point>, b: List<Point>, limit: Double) = a.indices.all { hypot(a[it].x - b[it].x, a[it].y - b[it].y) <= limit }

    /** [page] moved, turned and scaled as the block went from [from] to [to]: the best fit to its four corners. */
    private fun moved(page: List<Point>, from: List<Point>, to: List<Point>, cols: Int, rows: Int): List<Point> {
        val fx = from.sumOf { it.x } / 4; val fy = from.sumOf { it.y } / 4; val tx = to.sumOf { it.x } / 4; val ty = to.sumOf { it.y } / 4
        var dot = 0.0; var cross = 0.0; var size = 0.0
        for (i in 0 until 4) {
            val ax = from[i].x - fx; val ay = from[i].y - fy; val bx = to[i].x - tx; val by = to[i].y - ty
            dot += ax * bx + ay * by; cross += ax * by - ay * bx; size += ax * ax + ay * ay
        }
        val c = dot / size.coerceAtLeast(1e-6); val s = cross / size.coerceAtLeast(1e-6)
        return page.map {
            val x = it.x - fx; val y = it.y - fy
            Point((tx + c * x - s * y).coerceIn(0.0, cols - 1.0), (ty + s * x + c * y).coerceIn(0.0, rows - 1.0))
        }
    }

    /** How close to the block's own paper the strip beside a side must be, as shares of the paper's level. */
    private const val PAPER_LOW = 0.88
    private const val PAPER_HIGH = 1.12
    /** How much lighter, as a share of the paper's level, a sheet is than what it lies on, and how dark the shadow of its edge may be. */
    private const val SHEET_STEP = 0.02
    private const val SHADOW_LEAST = 0.02
    private const val SHADOW_MOST = 0.12
    private const val EDGE_SAMPLES = 48
    /** Where that strip lies, in px of the analysis picture: past the rule itself, inside a narrow margin. */
    private const val STRIP_NEAR = 6
    private const val STRIP_FAR = 10
    /** The closing's size on the half-size copy: wider than a heading's strokes and a table's rules, narrower than a margin. */
    private const val PRINT_SIZE = 13.0
    /** How much larger than the block the page must be and may be, and the most of the photo it may fill (more is the photo itself). */
    private const val MIN_GROWTH = 1.06
    private const val MAX_GROWTH = 8.0
    /** The most of the paper between block and page's edge that may be something else: a figure, a pen, a mug. */
    private const val MAX_OTHER = 0.06
    private const val LEAST_LIGHT = 0.7
    /** The least of the block that must be print. */
    private const val LEAST_PRINT = 0.08
    private const val MAX_AREA = 0.985
    private const val MIN_SIDE_SUPPORT = 0.6
    private const val MIN_SUPPORT = 0.7
    private const val SAMPLES = 32

    /** The page round [block] (clockwise corners in [gray], the lightly blurred analysis picture), or null; from [memory] when it still knows. */
    fun find(block: List<Point>, gray: Mat, memory: Memory? = null): Page? {
        if (memory != null) return memory.find(block, gray)
        val cols = gray.cols(); val rows = gray.rows()
        val pixels = ByteArray(cols * rows).also { gray.get(0, 0, it) }
        val paper = paperBeside(block, pixels, cols, rows) ?: return null
        // A sheet on another sheet, a receipt on a blank page, a page on a white folder: it is the page, not what lies under it.
        if (isSheet(block, pixels, cols, rows, paper)) return null
        val half = Mat(); val edges = Mat(); val shade = Mat()
        val print = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(PRINT_SIZE, PRINT_SIZE))
        val grow = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        try {
            Imgproc.resize(gray, half, Size(cols / 2.0, rows / 2.0), 0.0, 0.0, Imgproc.INTER_AREA)
            half.copyTo(shade)
            Imgproc.morphologyEx(half, half, Imgproc.MORPH_CLOSE, print)
            // What the closing wiped away: print, and the thin shadow a sheet casts on another sheet under it.
            Core.subtract(half, shade, shade)
            Imgproc.threshold(shade, shade, max(3.0, paper * SHADE), 255.0, Imgproc.THRESH_BINARY)
            val w = half.cols(); val h = half.rows()
            val inner = block.map { Point(it.x / 2, it.y / 2) }
            val wiped = ByteArray(w * h).also { shade.get(0, 0, it) }
            // A pane of a window or the panel of a door has a frame like a table's, but nothing written in it.
            if (printIn(inner, wiped, w, h) < LEAST_PRINT) return null
            Imgproc.GaussianBlur(half, half, Size(5.0, 5.0), 0.0)
            // The limits follow the paper's level: what counts is the share of its light, so a dim photo works like a bright one.
            Imgproc.Canny(half, edges, max(4.0, paper * EDGE_LOW), max(8.0, paper * EDGE_HIGH))
            Imgproc.dilate(edges, edges, grow)
            val near = ByteArray(w * h).also { edges.get(0, 0, it) }
            Core.bitwise_or(shade, edges, shade) // beside another sheet along one half and the desk along the other
            shade.get(0, 0, wiped)
            // A block cut off by the frame lies on a page cut off by it.
            fun atFrame(i: Int) = inner[i].let { a -> inner[(i + 1) % 4].let { b ->
                (a.x < FRAME && b.x < FRAME) || (a.y < FRAME && b.y < FRAME) || (a.x > w - FRAME && b.x > w - FRAME) || (a.y > h - FRAME && b.y > h - FRAME)
            } }
            val met = (0 until 4).map { i ->
                if (atFrame(i)) Side(inner[i].x, inner[i].y, inner[(i + 1) % 4].x, inner[(i + 1) % 4].y, 0.0, near) else sideBeyond(inner, i, near, wiped, w, h)
            }
            val open = met.filter { it != null && it.support > 0 }.map { it!!.support }
            if (met.count { it != null } < 3 || open.size < 2 || open.average() < MIN_SUPPORT) return null
            val sides = met.mapIndexed { i, side -> side ?: sideFromNeighbours(inner, i, met[(i + 3) % 4]!!, met[(i + 1) % 4]!!, w, h) ?: return null }
            val points = (0 until 4).map { i -> crossing(sides[(i + 3) % 4], sides[i])?.let { Point(it.x * 2, it.y * 2) } ?: return null }
            val area = quadArea(points)
            if (area < quadArea(block) * MIN_GROWTH || area > quadArea(block) * MAX_GROWTH || area > MAX_AREA * cols * rows) return null
            if (!encloses(points, block)) return null
            val slack = 0.03 * max(cols, rows)
            if (points.any { it.x < -slack || it.y < -slack || it.x > cols + slack || it.y > rows + slack }) return null
            val clean = ByteArray(w * h).also { half.get(0, 0, it) }
            if (!paperBetween(points.map { Point(it.x / 2, it.y / 2) }, inner, clean, near, w, h, paper)) return null
            return Page(points.map { Point(it.x.coerceIn(0.0, cols - 1.0), it.y.coerceIn(0.0, rows - 1.0)) }, open.average())
        } finally {
            listOf(half, edges, shade, print, grow).forEach { it.release() }
        }
    }

    /** One side of the page: a line through two points, and the share of it with an edge. */
    private class Side(val ax: Double, val ay: Double, val bx: Double, val by: Double, val support: Double, val map: ByteArray)

    /** The nearest line beyond side [i] of [block], about parallel to it, with an edge along most of it; null when there is none. */
    private fun sideBeyond(block: List<Point>, i: Int, edges: ByteArray, wiped: ByteArray, w: Int, h: Int): Side? {
        val a = block[i]; val b = block[(i + 1) % 4]
        val cx = block.sumOf { it.x } / 4; val cy = block.sumOf { it.y } / 4
        val length = hypot(b.x - a.x, b.y - a.y)
        if (length < 20) return null
        var nx = -(b.y - a.y) / length; var ny = (b.x - a.x) / length
        if ((cx - a.x) * nx + (cy - a.y) * ny > 0) { nx = -nx; ny = -ny } // (nx, ny) points outwards
        val lean = (length * MAX_LEAN).toInt()
        /** The line [out] px beyond the side in its middle, [turn] px further out at its end than there. */
        fun line(out: Int, turn: Int, support: Double, map: ByteArray) =
            Side(a.x + nx * (out - turn), a.y + ny * (out - turn), b.x + nx * (out + turn), b.y + ny * (out + turn), support, map)
        /** The share of [s] with an edge, -1 when most of it is outside the photo; given up early, as 0, once [least] is out of reach. */
        fun supportOf(s: Side, least: Double): Double {
            var seen = 0; var on = 0; val mayMiss = SAMPLES * (1 - least)
            for (k in 0 until SAMPLES) {
                val t = k / (SAMPLES - 1.0)
                val x = (s.ax + (s.bx - s.ax) * t).toInt(); val y = (s.ay + (s.by - s.ay) * t).toInt()
                if (x !in 1 until w - 1 || y !in 1 until h - 1) continue
                seen++; if (s.map[y * w + x].toInt() != 0) on++ else if (seen - on > mayMiss) return 0.0
            }
            return if (seen < SAMPLES / 2) -1.0 else on.toDouble() / seen
        }
        /** The first line met on the way out with [least] of it on [map]; a few px more are tried, for the middle of its band. */
        fun first(map: ByteArray, least: Double): Side? {
            var best: Side? = null; var out = FIRST_STEP; var stop = Int.MAX_VALUE
            while (out <= stop) {
                var seen = false
                for (turn in -lean..lean step 2) {
                    val share = supportOf(line(out, turn, 0.0, map), least)
                    if (share >= 0) seen = true
                    if (share >= least && share > (best?.support ?: 0.0)) best = line(out, turn, share, map)
                }
                if (best != null && stop == Int.MAX_VALUE) stop = out + 4
                if (!seen) break
                out++
            }
            return best
        }
        // A sheet on another sheet has no step in its paper, only its thin shadow: unlike a line of words it has no gaps.
        return first(edges, MIN_SIDE_SUPPORT) ?: first(wiped, UNBROKEN)
    }

    /**
     * Side [i] when no edge was met there: from where the edges of its two neighbours stop, which is the page's corner, or the
     * frame when the page runs off it. Null when they stop nowhere near a side parallel to the block's.
     */
    private fun sideFromNeighbours(block: List<Point>, i: Int, before: Side, after: Side, w: Int, h: Int): Side? {
        /** The last point with an edge on [side], going from beside [from] away from the block's [other] corner. */
        fun end(side: Side, from: Point, other: Point): Point? {
            val length = hypot(side.bx - side.ax, side.by - side.ay)
            var dx = (side.bx - side.ax) / length; var dy = (side.by - side.ay) / length
            if ((from.x - other.x) * dx + (from.y - other.y) * dy < 0) { dx = -dx; dy = -dy }
            val start = (from.x - side.ax) * dx + (from.y - side.ay) * dy
            var last = 0; var gap = 0; var step = 0
            while (gap < MAX_GAP) {
                val x = (side.ax + dx * (start + step)).toInt(); val y = (side.ay + dy * (start + step)).toInt()
                if (x !in 2 until w - 2 || y !in 2 until h - 2) return Point(x.toDouble(), y.toDouble())
                if (side.map[y * w + x].toInt() != 0) { last = step; gap = 0 } else gap++
                step++
            }
            return if (last < FIRST_STEP) null else Point(side.ax + dx * (start + last), side.ay + dy * (start + last))
        }
        val a = block[i]; val b = block[(i + 1) % 4]
        val p = end(before, a, block[(i + 3) % 4]) ?: return null; val q = end(after, b, block[(i + 2) % 4]) ?: return null
        val turn = abs((q.x - p.x) * (b.y - a.y) - (q.y - p.y) * (b.x - a.x)) / (hypot(q.x - p.x, q.y - p.y) * hypot(b.x - a.x, b.y - a.y)).coerceAtLeast(1e-6)
        fun onFrame(o: Point) = o.x < 4 || o.y < 4 || o.x > w - 5 || o.y > h - 5
        return if (turn <= MAX_LEAN * 2 || (onFrame(p) && onFrame(q))) Side(p.x, p.y, q.x, q.y, 0.0, before.map) else null
    }

    private fun crossing(p: Side, q: Side): Point? {
        val px = p.bx - p.ax; val py = p.by - p.ay; val qx = q.bx - q.ax; val qy = q.by - q.ay
        val det = px * qy - py * qx
        if (abs(det) < 1e-6) return null
        val t = ((q.ax - p.ax) * qy - (q.ay - p.ay) * qx) / det
        return Point(p.ax + px * t, p.ay + py * t)
    }

    /** Canny's limits as shares of the paper's level. */
    private const val EDGE_LOW = 0.04
    private const val EDGE_HIGH = 0.09
    /** The first line tried, in px of the half-size copy, and how far a side may lean from the block's (rise over run, half the side). */
    private const val FIRST_STEP = 3
    private const val MAX_LEAN = 0.07
    /** The least darkening, as a share of the paper's level, of a sheet's shadow on another, and how unbroken its line must be. */
    private const val SHADE = 0.05
    private const val UNBROKEN = 0.95
    /** How near the frame, in px of the half-size copy, a side lies on it. */
    private const val FRAME = 6
    /** The longest break, in px of the half-size copy, in an edge that still goes on. */
    private const val MAX_GAP = 28

    /** The paper's level when every side of [block] that is not on the frame has the same paper on its other side; else null. */
    private fun paperBeside(block: List<Point>, pixels: ByteArray, cols: Int, rows: Int): Double? {
        val levels = IntArray(400); var n = 0
        for (i in 0 until 20) for (j in 0 until 20) {
            val u = 0.06 + 0.88 * i / 19; val v = 0.06 + 0.88 * j / 19
            val p = inside(block, u, v)
            if (p.x >= 0 && p.y >= 0 && p.x < cols && p.y < rows) levels[n++] = pixels[p.y.toInt() * cols + p.x.toInt()].toInt() and 0xFF
        }
        if (n < 200) return null
        levels.sort(0, n)
        val paper = levels[n * 85 / 100].toDouble()
        val cx = block.sumOf { it.x } / 4; val cy = block.sumOf { it.y } / 4
        var beside = 0
        for (i in 0 until 4) {
            val a = block[i]; val b = block[(i + 1) % 4]
            val length = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
            var nx = -(b.y - a.y) / length; var ny = (b.x - a.x) / length
            if ((cx - a.x) * nx + (cy - a.y) * ny > 0) { nx = -nx; ny = -ny } // (nx, ny) points outwards
            val strip = ArrayList<Int>(); val within = ArrayList<Int>()
            for (k in 0 until SAMPLES) {
                val t = 0.05 + 0.9 * k / (SAMPLES - 1)
                for (d in STRIP_NEAR..STRIP_FAR step 2) {
                    fun at(sign: Int, to: MutableList<Int>) {
                        val x = (a.x + (b.x - a.x) * t + sign * nx * d).toInt(); val y = (a.y + (b.y - a.y) * t + sign * ny * d).toInt()
                        if (x in 0 until cols && y in 0 until rows) to += pixels[y * cols + x].toInt() and 0xFF
                    }
                    at(1, strip); at(-1, within)
                }
            }
            if (strip.size < SAMPLES) continue // on the frame
            strip.sort(); within.sort()
            // Against the paper just inside this side (light differs across a page), or the block's own when that is all print.
            val own = within.getOrNull(within.size * 85 / 100)?.toDouble() ?: paper
            val outer = strip[strip.size * 90 / 100].toDouble()
            if (outer < min(own, paper) * PAPER_LOW || outer > max(own, paper) * PAPER_HIGH) return null
            beside++
        }
        return paper.takeIf { beside >= 2 }
    }

    /**
     * True when [block] is a sheet of its own on something nearly as light. Its outline is then a step in the paper, lighter
     * inside on every side (light that falls off across a page makes opposite sides differ the other way), or the thin, pale,
     * unbroken shadow of its edge; a printed rule is much darker, and lines of words leave gaps.
     */
    private fun isSheet(block: List<Point>, pixels: ByteArray, cols: Int, rows: Int, paper: Double): Boolean {
        val cx = block.sumOf { it.x } / 4; val cy = block.sumOf { it.y } / 4
        var sides = 0; var steps = 0; var shadows = 0
        for (i in 0 until 4) {
            val a = block[i]; val b = block[(i + 1) % 4]
            val length = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
            var nx = -(b.y - a.y) / length; var ny = (b.x - a.x) / length
            if ((cx - a.x) * nx + (cy - a.y) * ny > 0) { nx = -nx; ny = -ny } // (nx, ny) points outwards
            val outside = ArrayList<Int>(); val within = ArrayList<Int>(); val drops = ArrayList<Double>()
            for (k in 0 until EDGE_SAMPLES) {
                val t = 0.05 + 0.9 * k / (EDGE_SAMPLES - 1)
                /** The level [d] px outside the side, -1 outside the photo. */
                fun at(d: Int): Int {
                    val x = (a.x + (b.x - a.x) * t + nx * d).toInt(); val y = (a.y + (b.y - a.y) * t + ny * d).toInt()
                    return if (x in 0 until cols && y in 0 until rows) pixels[y * cols + x].toInt() and 0xFF else -1
                }
                val out = (STRIP_NEAR..STRIP_FAR step 2).map(::at); val inn = (STRIP_NEAR..STRIP_FAR step 2).map { at(-it) }
                if (out.any { it < 0 } || inn.any { it < 0 }) continue
                outside += out; within += inn
                // How much darker the outline is here than the darker of the papers beside it.
                drops += (min(out.max(), inn.max()) - (1 - STRIP_NEAR until STRIP_NEAR).minOf(::at)) / paper
            }
            if (drops.size < EDGE_SAMPLES / 2) continue // on the frame
            sides++
            outside.sort(); within.sort(); drops.sort()
            if (within[within.size * 85 / 100] - outside[outside.size * 85 / 100] >= paper * SHEET_STEP) steps++
            if (drops[drops.size / 10] >= SHADOW_LEAST && drops[drops.size * 9 / 10] <= SHADOW_MOST) shadows++
        }
        val most = max(2, sides - 1)
        return steps >= most || shadows >= most
    }

    /** The share of the inside of [block] that is print: what the closing wiped away. */
    private fun printIn(block: List<Point>, wiped: ByteArray, w: Int, h: Int): Double {
        var seen = 0; var print = 0
        for (i in 0 until 60) for (j in 0 until 60) {
            val p = inside(block, 0.05 + 0.9 * i / 59, 0.05 + 0.9 * j / 59)
            val x = p.x.toInt(); val y = p.y.toInt()
            if (x !in 0 until w || y !in 0 until h) continue
            seen++; if (wiped[y * w + x].toInt() != 0) print++
        }
        return if (seen == 0) 0.0 else print.toDouble() / seen
    }

    /** The point [u] of the way across and [v] of the way down [q]. */
    private fun inside(q: List<Point>, u: Double, v: Double) = Point(
        (q[0].x * (1 - u) + q[1].x * u) * (1 - v) + (q[3].x * (1 - u) + q[2].x * u) * v,
        (q[0].y * (1 - u) + q[1].y * u) * (1 - v) + (q[3].y * (1 - u) + q[2].y * u) * v,
    )

    /** True when nearly all of [page] outside [block] is plain paper on the print-free copy: no table with things on it. */
    private fun paperBetween(page: List<Point>, block: List<Point>, clean: ByteArray, edges: ByteArray, w: Int, h: Int, paper: Double): Boolean {
        var seen = 0; var other = 0
        for (i in 0 until 40) for (j in 0 until 40) {
            val p = inside(page, 0.04 + 0.92 * i / 39, 0.04 + 0.92 * j / 39)
            val x = p.x.toInt(); val y = p.y.toInt()
            if (x !in 0 until w || y !in 0 until h || holds(block, p)) continue
            val level = clean[y * w + x].toInt() and 0xFF
            seen++; if (edges[y * w + x].toInt() != 0 || level < paper * LEAST_LIGHT) other++
        }
        return other <= seen * MAX_OTHER
    }

    private fun holds(q: List<Point>, p: Point): Boolean = (0 until 4).all { i ->
        val a = q[i]; val b = q[(i + 1) % 4]
        (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) >= 0
    }

    private fun encloses(outer: List<Point>, inner: List<Point>): Boolean {
        val cx = outer.sumOf { it.x } / 4; val cy = outer.sumOf { it.y } / 4
        return inner.all { p ->
            (0 until 4).all { i ->
                val a = outer[i]; val b = outer[(i + 1) % 4]
                fun side(x: Double, y: Double) = (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)
                side(p.x, p.y) * side(cx, cy) >= 0 || abs(side(p.x, p.y)) <= 3.0 * hypot(b.x - a.x, b.y - a.y)
            }
        }
    }

    private fun quadArea(p: List<Point>): Double = abs((0 until 4).sumOf { p[it].x * p[(it + 1) % 4].y - p[(it + 1) % 4].x * p[it].y }) / 2
}
