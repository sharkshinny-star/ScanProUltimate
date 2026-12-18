package com.example.scanpro.imaging

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Pen strokes for Mark up (W1-C): the touch samples (including the in-between ones Android batches into one event) are
 * joined by a centripetal Catmull-Rom curve, which passes through every sample and does not overshoot, and are then
 * thinned again (Ramer-Douglas-Peucker, [TOLERANCE_PT]) so a long scribble stays a few hundred points. The width of a
 * stroke is the pen width chosen by the user; pressure is not read, so a stylus and a finger draw the same line.
 *
 * Points are x, y pairs as a share of the page (0..1), like every other annotation; the page size in points makes the
 * tolerances the same distance on both axes.
 */
object InkSmoothing {
    /** The most a saved stroke may stray from the smoothed curve it came from: 0.3 pt, about a tenth of a millimetre. */
    const val TOLERANCE_PT = 0.3f

    /** A stroke never keeps more points than this, however long the scribble. */
    const val MAX_POINTS = 400

    /** Samples closer together than this are one touch: finger jitter, not a stroke. */
    private const val MIN_STEP_PT = 0.5f

    /**
     * A gap between two samples longer than this stays a straight line: touch samples are a few points apart, so a long
     * gap is a real corner or a stroke too fast to follow, and a curve through it could swing off the drawn line.
     */
    private const val MAX_CURVE_GAP_PT = 24f

    /** One curve point about every this many points of length. */
    private const val CURVE_STEP_PT = 2f
    private const val MAX_SUBDIVISIONS = 8

    /**
     * The stroke [points] (x, y shares of the page) as the smoothed, thinned stroke to save. The first and last sample
     * are kept exactly; with fewer than three distinct samples the stroke is returned as it is.
     */
    fun smooth(
        points: List<Float>,
        pageWidthPt: Float,
        pageHeightPt: Float,
        tolerancePt: Float = TOLERANCE_PT,
        maxPoints: Int = MAX_POINTS
    ): List<Float> {
        val n = points.size / 2
        if (n < 3 || pageWidthPt <= 0f || pageHeightPt <= 0f) return points.take(n * 2)
        val xs = FloatArray(n) { points[it * 2] * pageWidthPt }
        val ys = FloatArray(n) { points[it * 2 + 1] * pageHeightPt }
        val kept = dropJitter(xs, ys)
        if (kept.size < 3) return listOf(points[0], points[1], points[n * 2 - 2], points[n * 2 - 1])
        val curve = catmullRom(kept.map { xs[it] }.toFloatArray(), kept.map { ys[it] }.toFloatArray())
        var tolerance = tolerancePt.coerceAtLeast(0.01f)
        var out = simplify(curve.first, curve.second, tolerance)
        var rounds = 0
        while (out.size > maxPoints && rounds++ < 8) {
            tolerance *= 1.6f
            out = simplify(curve.first, curve.second, tolerance)
        }
        // A stroke that is all corners (a scribble over the whole page) can still be over the cap: keep an even share.
        if (out.size > maxPoints) out = List(maxPoints) { out[(it.toLong() * (out.size - 1) / (maxPoints - 1)).toInt()] }
        val result = ArrayList<Float>(out.size * 2)
        for (i in out) {
            result += (curve.first[i] / pageWidthPt).coerceIn(0f, 1f)
            result += (curve.second[i] / pageHeightPt).coerceIn(0f, 1f)
        }
        // The ends are the user's own samples, not the curve's.
        result[0] = points[0]; result[1] = points[1]
        result[result.size - 2] = points[n * 2 - 2]; result[result.size - 1] = points[n * 2 - 1]
        return result
    }

    /** Indexes of the samples kept: each at least [MIN_STEP_PT] from the last kept one, and always the first and last. */
    private fun dropJitter(xs: FloatArray, ys: FloatArray): List<Int> {
        val kept = ArrayList<Int>()
        kept += 0
        for (i in 1 until xs.size - 1) {
            val k = kept.last()
            if (hypot(xs[i] - xs[k], ys[i] - ys[k]) >= MIN_STEP_PT) kept += i
        }
        val last = xs.size - 1
        val k = kept.last()
        if (hypot(xs[last] - xs[k], ys[last] - ys[k]) < MIN_STEP_PT && kept.size > 1) kept[kept.size - 1] = last else kept += last
        return kept
    }

    /** Centripetal Catmull-Rom through the samples (Barry-Goldman), end tangents from the reflected neighbour. */
    private fun catmullRom(px: FloatArray, py: FloatArray): Pair<FloatArray, FloatArray> {
        val n = px.size
        val ox = ArrayList<Float>()
        val oy = ArrayList<Float>()
        fun x(i: Int) = if (i < 0) 2f * px[0] - px[1] else if (i >= n) 2f * px[n - 1] - px[n - 2] else px[i]
        fun y(i: Int) = if (i < 0) 2f * py[0] - py[1] else if (i >= n) 2f * py[n - 1] - py[n - 2] else py[i]
        ox += px[0]; oy += py[0]
        for (i in 0 until n - 1) {
            val x0 = x(i - 1); val y0 = y(i - 1)
            val x1 = x(i); val y1 = y(i)
            val x2 = x(i + 1); val y2 = y(i + 1)
            val x3 = x(i + 2); val y3 = y(i + 2)
            val t0 = 0f
            val t1 = t0 + sqrt(hypot(x1 - x0, y1 - y0)).coerceAtLeast(1e-3f)
            val t2 = t1 + sqrt(hypot(x2 - x1, y2 - y1)).coerceAtLeast(1e-3f)
            val t3 = t2 + sqrt(hypot(x3 - x2, y3 - y2)).coerceAtLeast(1e-3f)
            val len = hypot(x2 - x1, y2 - y1)
            val steps = if (len > MAX_CURVE_GAP_PT) 1 else ceil(len / CURVE_STEP_PT).toInt().coerceIn(1, MAX_SUBDIVISIONS)
            for (s in 1 until steps) {
                val t = t1 + (t2 - t1) * s / steps
                fun lerp(a: Float, b: Float, ta: Float, tb: Float) = a + (b - a) * ((t - ta) / (tb - ta))
                val a1x = lerp(x0, x1, t0, t1); val a1y = lerp(y0, y1, t0, t1)
                val a2x = lerp(x1, x2, t1, t2); val a2y = lerp(y1, y2, t1, t2)
                val a3x = lerp(x2, x3, t2, t3); val a3y = lerp(y2, y3, t2, t3)
                val b1x = lerp(a1x, a2x, t0, t2); val b1y = lerp(a1y, a2y, t0, t2)
                val b2x = lerp(a2x, a3x, t1, t3); val b2y = lerp(a2y, a3y, t1, t3)
                ox += lerp(b1x, b2x, t1, t2); oy += lerp(b1y, b2y, t1, t2)
            }
            ox += x2; oy += y2
        }
        return ox.toFloatArray() to oy.toFloatArray()
    }

    /** Indexes kept by Ramer-Douglas-Peucker at [tolerance] points; the first and last always. */
    private fun simplify(xs: FloatArray, ys: FloatArray, tolerance: Float): List<Int> {
        val n = xs.size
        val keep = BooleanArray(n)
        keep[0] = true; keep[n - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to n - 1)
        while (stack.isNotEmpty()) {
            val (from, to) = stack.removeLast()
            var worst = -1
            var worstDistance = 0f
            for (i in from + 1 until to) {
                val d = segmentDistance(xs[i], ys[i], xs[from], ys[from], xs[to], ys[to])
                if (d > worstDistance) { worstDistance = d; worst = i }
            }
            if (worst > 0 && worstDistance > tolerance) {
                keep[worst] = true
                stack.addLast(from to worst)
                stack.addLast(worst to to)
            }
        }
        return (0 until n).filter { keep[it] }
    }

    /** Distance from (px, py) to the segment (ax, ay)-(bx, by). */
    internal fun segmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
