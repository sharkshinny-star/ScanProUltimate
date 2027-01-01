package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The whole sheet, found from where its four straight sides start and stop (F986).
 *
 * The contours of [DocumentEdgeDetector] follow areas that differ from what is round them. On two kinds of picture no such
 * area is the page (owner's phone, 2027-01-01): a page printed half in a strong colour (the coloured half closes, the white
 * half runs into the other papers on the desk), and a white page on a pile of white papers (the pile closes, the page does not).
 * The page's sides are there all the same: faint, but straight, and they stop at its corners.
 *
 * So every pixel votes for the straight line its own brightness step runs along (a weak step nearly as much as a strong one),
 * the best lines of both directions are kept, and every two of each are tried as a page. A side counts only where the step
 * lies across it, so letters and pictures that it happens to cross do not. A line that runs on past a corner is a rule, a fold or
 * the edge of something larger, not the side of that page.
 */
internal object SheetFinder {
    /** [fit]: 0..1, how well the four sides are edged between the corners and end there. [sides]: the edged share of each side.
     *  [goesOn]: how far both neighbours of one of its sides run on past that side, 0..1. */
    class Sheet(val points: List<Point>, val fit: Double, val sides: DoubleArray, val goesOn: Double)

    /** The frame is looked at this small: a side is a long line, so detail only costs time. */
    private const val LONG_SIDE = 480.0
    private const val ANGLES = 90
    private const val STEP = PI / ANGLES
    /** The faintest step that counts, in grey levels, and the step from which a stronger one counts no more. */
    private const val MIN_STEP = 5
    private const val FULL_STEP = 24.0
    private const val LINES = 10
    private const val STRIPS = 12
    private const val PER_STRIP = 2
    /** How far to either side the strips are that a step is compared with. */
    private const val BESIDE = 7
    /** The least edged share of any one side, and the least share of the frame. */
    private const val MIN_SIDE = 0.35
    private const val MIN_AREA = 0.10

    /** The brightness steps of a frame, shrunk; what [find] and [fitOf] look at. */
    private class Steps(gray: Mat) {
        val scale = min(1.0, LONG_SIDE / max(gray.cols(), gray.rows()))
        val width = (gray.cols() * scale).roundToInt().coerceAtLeast(1)
        val height = (gray.rows() * scale).roundToInt().coerceAtLeast(1)
        val dx = ShortArray(width * height)
        val dy = ShortArray(width * height)

        init {
            val small = Mat(); val gx = Mat(); val gy = Mat()
            try {
                Imgproc.resize(gray, small, Size(width.toDouble(), height.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                // In levels across about two pixels: a 3 x 3 Sobel adds up to eight of them.
                Imgproc.Sobel(small, gx, CvType.CV_16S, 1, 0, 3, 0.25)
                Imgproc.Sobel(small, gy, CvType.CV_16S, 0, 1, 3, 0.25)
                gx.get(0, 0, dx); gy.get(0, 0, dy)
            } finally {
                small.release(); gx.release(); gy.release()
            }
        }

        /** The largest step (with its sign) across the direction ([nx], [ny]) within [reach] pixels of ([x], [y]) along it; 0 off the frame. */
        fun across(x: Double, y: Double, nx: Double, ny: Double, reach: Int = 2): Double {
            var best = 0.0
            for (k in -reach..reach) {
                val xi = (x + nx * k).roundToInt(); val yi = (y + ny * k).roundToInt()
                if (xi < 1 || yi < 1 || xi >= width - 1 || yi >= height - 1) continue
                val i = yi * width + xi
                val gx = dx[i].toDouble(); val gy = dy[i].toDouble()
                val along = gx * nx + gy * ny
                // The step has to lie across the line, give or take 25 degrees: a letter's does in few places only.
                if (abs(along) > abs(best) && along * along >= 0.82 * (gx * gx + gy * gy)) best = along
            }
            return best
        }
    }

    private class Line(val nx: Double, val ny: Double, val rho: Double, private val up: FloatArray, private val down: FloatArray, private val t0: Double) {
        /** The share of the line's points from [a] to [b] (positions along it) that lie on a step; points off the frame count as none. */
        fun share(a: Double, b: Double): Double {
            val from = (min(a, b) - t0).roundToInt(); val to = (max(a, b) - t0).roundToInt()
            if (to <= from) return 0.0
            val i = from.coerceIn(0, up.size - 1); val j = to.coerceIn(0, up.size - 1)
            val lighter = up[j] - up[i]; val darker = down[j] - down[i]
            return (max(lighter, darker) + 0.5 * min(lighter, darker)) / (to - from)
        }
        fun at(p: Point) = p.x * -ny + p.y * nx
    }

    /**
     * A clearly better outline than [chosen] (corners in order, in the frame's own pixels), or null. Asked for only where [chosen] is
     * doubtful, its own sides hardly edged or running on past its corners. Either the sheet goes on where [chosen] stops (a page whose
     * coloured part was taken for the whole), or [chosen] runs into the frame's border and the sheet lies inside it (a pile of papers).
     */
    fun better(gray: Mat, chosen: List<Point>): Sheet? {
        val steps = Steps(gray)
        val own = measuredAt(steps, chosen) ?: return null
        val partOnly = own.goesOn >= GOES_ON
        if (own.fit >= DOUBTFUL && !partOnly) return null
        val w = gray.cols().toDouble(); val h = gray.rows().toDouble(); val rim = 0.012 * max(w, h)
        val onBorder = chosen.count { it.x < rim || it.y < rim || it.x > w - rim || it.y > h - rim }
        val reach = 0.04 * max(w, h)
        fun inFrame(p: List<Point>) = p.all { it.x > -rim && it.y > -rim && it.x < w + rim && it.y < h + rim }
        for (s in find(steps, listOf(chosen))) {
            if (s.fit < (if (partOnly) BETTER else MUCH_BETTER) * own.fit) continue
            if (own.fit < DOUBTFUL && s.fit >= max(CLEAR, MUCH_BETTER * own.fit) && onBorder >= 2 && inFrame(s.points) && within(s.points, chosen, reach)) return s
            if (s.fit < CLEAR_ROUND) continue
            val whole = joined(s.points, chosen, 0.015 * max(w, h)) ?: continue
            if (inFrame(whole) && within(chosen, whole, reach) && !within(whole, chosen, reach) && addedIsPage(steps, whole, chosen, reach)) return Sheet(whole, s.fit, s.sides, s.goesOn)
        }
        return null
    }

    /**
     * Whether the sides of [whole] really run on past each side of [chosen] that it moves out: there, a step lies along them that the strips
     * beside them do not have. The grain of a wooden desk has such lines everywhere.
     */
    private fun addedIsPage(steps: Steps, whole: List<Point>, chosen: List<Point>, reach: Double): Boolean = (0 until 4).all { k ->
        val a = whole[k]; val b = whole[(k + 1) % 4]; val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1.0)
        fun away(p: Point) = abs((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / len
        if (away(chosen[k]) + away(chosen[(k + 1) % 4]) < 2 * reach) true
        else alone(steps, a, chosen[k], whole[(k + 3) % 4]) && alone(steps, b, chosen[(k + 1) % 4], whole[(k + 2) % 4])
    }

    /** Whether the side from [corner] towards [end] has a step of its own as far as it is abreast of [until]. */
    private fun alone(steps: Steps, corner: Point, until: Point, end: Point): Boolean {
        val k = steps.scale
        val line = lineThrough(steps, Point(corner.x * k, corner.y * k), Point(end.x * k, end.y * k)) ?: return false
        fun share(shift: Int): Double {
            val l = if (shift == 0) tuned(steps, line.nx, line.ny, line.rho) else line(steps, line.nx, line.ny, line.rho + shift)
            val a = l.at(Point(corner.x * k, corner.y * k)); val b = l.at(Point(until.x * k, until.y * k)); val dir = if (b > a) 1.0 else -1.0
            return if (abs(b - a) < 12) 0.0 else l.share(a + dir * 4, b - dir * 4)
        }
        val own = share(0); val beside = listOf(-16, -10, 10, 16).map(::share).average()
        return own - beside >= ALONE
    }

    /** [sheet] with the sides of [chosen] that lie further out (by [far] pixels on average): where the part was found, its own sides are the page's. */
    private fun joined(sheet: List<Point>, chosen: List<Point>, far: Double): List<Point>? {
        fun through(a: Point, b: Point): Line? {
            val len = hypot(b.x - a.x, b.y - a.y); if (len < 4) return null
            val nx = -(b.y - a.y) / len; val ny = (b.x - a.x) / len
            return Line(nx, ny, nx * a.x + ny * a.y, FloatArray(1), FloatArray(1), 0.0)
        }
        val sides = (0 until 4).map { k ->
            val own = through(sheet[k], sheet[(k + 1) % 4]) ?: return null
            fun inwards(p: Point) = own.nx * p.x + own.ny * p.y - own.rho
            val sign = if (inwards(sheet[(k + 2) % 4]) + inwards(sheet[(k + 3) % 4]) >= 0) 1 else -1
            if (sign * (inwards(chosen[k]) + inwards(chosen[(k + 1) % 4])) < -2 * far) through(chosen[k], chosen[(k + 1) % 4]) ?: return null else own
        }
        return (0 until 4).map { k -> cross(sides[(k + 3) % 4], sides[k]) ?: return null }
    }

    /** Below this fit an outline is doubtful (none of the 112 DocScanner val pages is under 0.31; the owner's three photos are at 0.13 to 0.25). */
    private const val DOUBTFUL = 0.30
    /** The least fit of a sheet inside a pile, and of a sheet that goes on from the part found. */
    private const val CLEAR = 0.42
    private const val CLEAR_ROUND = 0.34
    private const val MUCH_BETTER = 1.7
    /** From here the sides of an outline plainly run on behind one of its sides (DocScanner val: 0.38 at most); then a better sheet is enough. */
    private const val GOES_ON = 0.5
    private const val BETTER = 1.2
    private const val ALONE = 0.45

    /** Whether the corners of [inner] lie in [outer], or at most [slack] pixels outside one of its sides. */
    private fun within(inner: List<Point>, outer: List<Point>, slack: Double): Boolean = (0 until 4).all { k ->
        val a = outer[k]; val b = outer[(k + 1) % 4]; val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1.0)
        fun side(p: Point) = ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / len
        val inwards = if (side(outer[(k + 2) % 4]) + side(outer[(k + 3) % 4]) >= 0) 1.0 else -1.0
        inner.all { side(it) * inwards >= -slack }
    }

    /** Every good sheet of the frame, best first. The sides of [known] outlines (in the frame's own pixels) are tried along with the lines found here. */
    private fun find(steps: Steps, known: List<List<Point>> = emptyList()): List<Sheet> {
        val w = steps.width; val h = steps.height
        val lines = lines(steps).toMutableList()
        known.forEach { quad ->
            for (k in 0 until 4) {
                val a = quad[k]; val b = quad[(k + 1) % 4]
                val line = lineThrough(steps, Point(a.x * steps.scale, a.y * steps.scale), Point(b.x * steps.scale, b.y * steps.scale)) ?: continue
                if (lines.none { same(it, line, w, h) }) lines += line
            }
        }
        // Near upright and near level, each up to 40 degrees off; a page turned more than that is found as before.
        val upright = lines.filter { abs(it.nx) >= abs(it.ny) }; val level = lines.filter { abs(it.nx) < abs(it.ny) }
        if (upright.size < 2 || level.size < 2) return emptyList()
        val cx = w / 2.0; val cy = h / 2.0
        fun xAt(l: Line, y: Double) = (l.rho - l.ny * y) / l.nx
        fun yAt(l: Line, x: Double) = (l.rho - l.nx * x) / l.ny
        val u = upright.sortedBy { xAt(it, cy) }; val v = level.sortedBy { yAt(it, cx) }
        val out = ArrayList<Sheet>()
        val minSide = 0.22 * min(w, h)
        val slack = 0.03 * max(w, h)
        for (i in u.indices) for (j in i + 1 until u.size) {
            if (xAt(u[j], cy) - xAt(u[i], cy) < minSide) continue
            for (k in v.indices) for (m in k + 1 until v.size) {
                if (yAt(v[m], cx) - yAt(v[k], cx) < minSide) continue
                val tl = cross(u[i], v[k]) ?: continue; val tr = cross(u[j], v[k]) ?: continue
                val br = cross(u[j], v[m]) ?: continue; val bl = cross(u[i], v[m]) ?: continue
                val p = listOf(tl, tr, br, bl)
                if (p.any { it.x < -slack || it.y < -slack || it.x > w + slack || it.y > h + slack }) continue
                if (tr.x - tl.x < minSide || br.x - bl.x < minSide || bl.y - tl.y < minSide || br.y - tr.y < minSide) continue
                fit(p, arrayOf(v[k], u[j], v[m], u[i]), w, h)?.let { out += it }
            }
        }
        val back = 1 / steps.scale
        return out.sortedByDescending { rank(it, w, h) }.take(KEPT).map { s -> Sheet(s.points.map { Point(it.x * back, it.y * back) }, s.fit, s.sides, s.goesOn) }
    }

    private const val KEPT = 12

    private fun rank(s: Sheet, w: Int, h: Int) = s.fit * sqrt(QuadGeometry.normalisedArea(s.points.map { QuadGeometry.P(it.x / w, it.y / h) }))

    private fun fit(p: List<Point>, sides: Array<Line>, w: Int, h: Int): Sheet? {
        if (QuadGeometry.normalisedArea(p.map { QuadGeometry.P(it.x / w, it.y / h) }) < MIN_AREA) return null
        return measured(p, sides).takeIf { it.sides.min() >= MIN_SIDE }
    }

    private fun measured(p: List<Point>, sides: Array<Line>): Sheet {
        val shares = DoubleArray(4); val before = DoubleArray(4); val past = DoubleArray(4)
        for (s in 0 until 4) {
            val line = sides[s]; val ta = line.at(p[s]); val tb = line.at(p[(s + 1) % 4]); val len = abs(tb - ta); val dir = if (tb > ta) 1.0 else -1.0
            shares[s] = line.share(ta + dir * 0.03 * len, tb - dir * 0.03 * len)
            val reach = max(10.0, 0.10 * len)
            // The next side's own step is crossed in the first few pixels.
            before[s] = line.share(ta - dir * 4, ta - dir * (4 + reach)); past[s] = line.share(tb + dir * 4, tb + dir * (4 + reach))
        }
        // Where both neighbours of a side run on past it, it is a rule or the end of a printed band: the sheet goes on there.
        val goesOn = (0 until 4).maxOf { s -> min(past[(s + 3) % 4], before[(s + 1) % 4]) }
        val over = (before.sum() + past.sum()) / 8
        return Sheet(p, shares.average() * (1 - 0.5 * over) * (0.5 + 0.5 * shares.min()) * (1 - 0.6 * goesOn), shares, goesOn)
    }

    /** What [find] would say of [quad] (corners in order, in the frame's own pixels). */
    private fun measuredAt(steps: Steps, quad: List<Point>): Sheet? {
        val p = quad.map { Point(it.x * steps.scale, it.y * steps.scale) }
        val sides = Array(4) { s -> lineThrough(steps, p[s], p[(s + 1) % 4]) ?: return null }
        return measured(p, sides)
    }

    private fun lineThrough(steps: Steps, a: Point, b: Point): Line? {
        val len = hypot(b.x - a.x, b.y - a.y); if (len < 4) return null
        var nx = -(b.y - a.y) / len; var ny = (b.x - a.x) / len
        if (nx < 0 || (nx == 0.0 && ny < 0)) { nx = -nx; ny = -ny }
        return line(steps, nx, ny, nx * a.x + ny * a.y)
    }

    /**
     * The line with what lies along it, position by position. A place counts in full where the step stands alone, and for little where
     * the strips beside it are as busy (cloth, print): a side of paper has nothing like itself next to it.
     */
    private fun line(steps: Steps, nx: Double, ny: Double, rho: Double): Line {
        val diag = hypot(steps.width.toDouble(), steps.height.toDouble()); val n = (2 * diag).toInt()
        val up = FloatArray(n + 1); val down = FloatArray(n + 1); val t0 = -diag
        for (i in 0 until n) {
            val t = t0 + i; val x = nx * rho - ny * t; val y = ny * rho + nx * t
            val inside = x >= 1 && y >= 1 && x < steps.width - 1 && y < steps.height - 1
            val step = if (inside) steps.across(x, y, nx, ny) else 0.0
            var worth = 0f
            if (abs(step) >= MIN_STEP) {
                val beside = (if (abs(steps.across(x + nx * BESIDE, y + ny * BESIDE, nx, ny)) >= 0.5 * abs(step)) 1 else 0) +
                    (if (abs(steps.across(x - nx * BESIDE, y - ny * BESIDE, nx, ny)) >= 0.5 * abs(step)) 1 else 0)
                worth = 1f - 0.4f * beside
            }
            up[i + 1] = up[i] + if (step > 0) worth else 0f
            down[i + 1] = down[i] + if (step < 0) worth else 0f
        }
        return Line(nx, ny, rho, up, down, t0)
    }

    private fun lines(steps: Steps): List<Line> {
        val w = steps.width; val h = steps.height
        val offset = hypot(w.toDouble(), h.toDouble()); val bins = (2 * offset / 2).toInt() + 2
        val votes = FloatArray(ANGLES * bins)
        val c = DoubleArray(ANGLES) { cos(it * STEP) }; val s = DoubleArray(ANGLES) { sin(it * STEP) }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val gx = steps.dx[y * w + x].toInt(); val gy = steps.dy[y * w + x].toInt()
            val size = gx * gx + gy * gy
            if (size < MIN_STEP * MIN_STEP) continue
            val weight = (0.5 + 0.5 * min(1.0, sqrt(size.toDouble()) / FULL_STEP)).toFloat()
            var a = atan2(gy.toDouble(), gx.toDouble()); if (a < 0) a += PI
            val mid = (a / STEP).roundToInt()
            for (k in mid - 3..mid + 3) {
                // Past half a turn the same line has its normal the other way round.
                val t = ((k % ANGLES) + ANGLES) % ANGLES
                val r = ((x * c[t] + y * s[t] + offset) / 2).roundToInt()
                votes[t * bins + r] += weight
            }
        }
        val peaks = ArrayList<Triple<Int, Int, Float>>()
        val floor = 0.12f * min(w, h)
        for (t in 0 until ANGLES) for (r in 1 until bins - 1) {
            val v = votes[t * bins + r]
            if (v < floor) continue
            var top = true
            loop@ for (dt in -2..2) for (dr in -2..2) {
                if (dt == 0 && dr == 0) continue
                val tt = t + dt; if (tt < 0 || tt >= ANGLES || r + dr < 0 || r + dr >= bins) continue
                val o = votes[tt * bins + r + dr]
                if (o > v || (o == v && (dt < 0 || (dt == 0 && dr < 0)))) { top = false; break@loop }
            }
            if (top) peaks += Triple(t, r, v)
        }
        peaks.sortByDescending { it.third }
        // The strongest of each direction, and the strongest of every strip of the frame: rows of print would else take all the places.
        val kept = ArrayList<Line>(); var upright = 0; var level = 0
        val strips = Array(2) { IntArray(STRIPS) }
        for ((t, r, v) in peaks) {
            val up = abs(c[t]) >= abs(s[t])
            val middle = if (up) ((r * 2 - offset) - s[t] * h / 2) / c[t] / w else ((r * 2 - offset) - c[t] * w / 2) / s[t] / h
            val strip = strips[if (up) 0 else 1]; val own = (middle * STRIPS).toInt().coerceIn(0, STRIPS - 1)
            if ((if (up) upright else level) >= LINES && strip[own] >= PER_STRIP) continue
            // The normal points right (or down): a line and its turned twin are then one.
            val sign = if (c[t] < 0) -1.0 else 1.0
            val rho = (r * 2 - offset) * sign; val nx = c[t] * sign; val ny = s[t] * sign
            val best = tuned(steps, nx, ny, rho)
            // A weaker peak beside a kept line, over the whole frame, is that line again.
            if (kept.any { same(it, best, w, h) }) continue
            kept += best
            if (up) upright++ else level++
            strip[own]++
        }
        return kept
    }

    /** [nx], [ny], [rho] moved a little to where most of the line lies on a step: a vote is only right to two degrees and two pixels. */
    private fun tuned(steps: Steps, nx: Double, ny: Double, rho: Double): Line {
        val cx = steps.width / 2.0; val cy = steps.height / 2.0; val diag = hypot(steps.width.toDouble(), steps.height.toDouble())
        // Turned about the point of the line nearest the middle of the frame.
        var angle = atan2(ny, nx); var at = rho - nx * cx - ny * cy
        for ((turn, shift) in TUNING) {
            val a0 = angle; val at0 = at; var most = -1.0
            for (da in -2..2) for (dr in -2..2) {
                val x = cos(a0 + da * turn); val y = sin(a0 + da * turn); val off = at0 + dr * shift
                val px0 = cx + x * off; val py0 = cy + y * off
                var sum = 0.0; var t = -diag / 2
                while (t < diag / 2) {
                    val step = abs(steps.across(px0 - y * t, py0 + x * t, x, y, 1))
                    if (step >= MIN_STEP) sum += 10 + min(FULL_STEP, step)
                    t += 3
                }
                // The middle one of equals: a step two pixels wide is met by several.
                val score = sum - 0.5 * (abs(da) + abs(dr))
                if (score > most) { most = score; angle = a0 + da * turn; at = off }
            }
        }
        val x = cos(angle); val y = sin(angle)
        return line(steps, x, y, at + x * cx + y * cy)
    }

    private val TUNING = listOf(STEP / 2 to 1.0, STEP / 6 to 0.5)

    private fun same(a: Line, b: Line, w: Int, h: Int) = endsOf(b, w, h).all { abs(a.nx * it.x + a.ny * it.y - a.rho) < 3 }

    private fun endsOf(l: Line, w: Int, h: Int): List<Point> =
        if (abs(l.nx) >= abs(l.ny)) listOf(Point((l.rho) / l.nx, 0.0), Point((l.rho - l.ny * h) / l.nx, h.toDouble()))
        else listOf(Point(0.0, l.rho / l.ny), Point(w.toDouble(), (l.rho - l.nx * w) / l.ny))

    private fun cross(a: Line, b: Line): Point? {
        val det = a.nx * b.ny - a.ny * b.nx
        if (abs(det) < 0.3) return null
        return Point((a.rho * b.ny - b.rho * a.ny) / det, (a.nx * b.rho - b.nx * a.rho) / det)
    }
}
