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
    const val MAX_CURVE_GAP_PT = 24f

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
        maxPoints: Int = MAX_POINTS,
        curveGapPt: Float = MAX_CURVE_GAP_PT
    ): List<Float> {
        val n = points.size / 2
        if (n < 3 || pageWidthPt <= 0f || pageHeightPt <= 0f) return points.take(n * 2)
        val xs = FloatArray(n) { points[it * 2] * pageWidthPt }
        val ys = FloatArray(n) { points[it * 2 + 1] * pageHeightPt }
        val kept = dropJitter(xs, ys)
        if (kept.size < 3) return listOf(points[0], points[1], points[n * 2 - 2], points[n * 2 - 1])
        val curve = catmullRom(kept.map { xs[it] }.toFloatArray(), kept.map { ys[it] }.toFloatArray(), curveGapPt)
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
    private fun catmullRom(px: FloatArray, py: FloatArray, curveGapPt: Float = MAX_CURVE_GAP_PT): Pair<FloatArray, FloatArray> {
        val n = px.size
        val ox = ArrayList<Float>()
        val oy = ArrayList<Float>()
        fun x(i: Int) = if (i < 0) 2f * px[0] - px[1] else if (i >= n) 2f * px[n - 1] - px[n - 2] else px[i]
        fun y(i: Int) = if (i < 0) 2f * py[0] - py[1] else if (i >= n) 2f * py[n - 1] - py[n - 2] else py[i]
        ox += px[0]; oy += py[0]
        val emit = Emit { ex, ey -> ox += ex; oy += ey }
        for (i in 0 until n - 1) appendSegment(x(i - 1), y(i - 1), x(i), y(i), x(i + 1), y(i + 1), x(i + 2), y(i + 2), emit, curveGapPt)
        return ox.toFloatArray() to oy.toFloatArray()
    }

    /**
     * Appends the curve from sample 1 to sample 2 (its end point included, its start point not) to [ox], [oy]; samples 0
     * and 3 are the neighbours that shape it. The one place the curve is computed, so the live preview and the saved
     * stroke are the same curve.
     */
    /** Where [appendSegment] puts each point of the curve. */
    private fun interface Emit { fun put(x: Float, y: Float) }

    private fun appendSegment(
        x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
        emit: Emit,
        curveGapPt: Float = MAX_CURVE_GAP_PT
    ) {
        val t0 = 0f
        val t1 = t0 + sqrt(hypot(x1 - x0, y1 - y0)).coerceAtLeast(1e-3f)
        val t2 = t1 + sqrt(hypot(x2 - x1, y2 - y1)).coerceAtLeast(1e-3f)
        val t3 = t2 + sqrt(hypot(x3 - x2, y3 - y2)).coerceAtLeast(1e-3f)
        val len = hypot(x2 - x1, y2 - y1)
        // A caller that follows faster strokes (the signature pad) gets as many more points as its longer gap needs.
        val most = (MAX_SUBDIVISIONS * curveGapPt / MAX_CURVE_GAP_PT).toInt()
        val steps = if (len > curveGapPt) 1 else ceil(len / CURVE_STEP_PT).toInt().coerceIn(1, most)
        for (s in 1 until steps) {
            val t = t1 + (t2 - t1) * s / steps
            fun lerp(a: Float, b: Float, ta: Float, tb: Float) = a + (b - a) * ((t - ta) / (tb - ta))
            val a1x = lerp(x0, x1, t0, t1); val a1y = lerp(y0, y1, t0, t1)
            val a2x = lerp(x1, x2, t1, t2); val a2y = lerp(y1, y2, t1, t2)
            val a3x = lerp(x2, x3, t2, t3); val a3y = lerp(y2, y3, t2, t3)
            val b1x = lerp(a1x, a2x, t0, t2); val b1y = lerp(a1y, a2y, t0, t2)
            val b2x = lerp(a2x, a3x, t1, t3); val b2y = lerp(a2y, a3y, t1, t3)
            emit.put(lerp(b1x, b2x, t1, t2), lerp(b1y, b2y, t1, t2))
        }
        emit.put(x2, y2)
    }

    /** The smoothed curve through [points] before it is thinned, as x, y shares; for comparing with [Live] in tests. */
    internal fun dense(points: List<Float>, pageWidthPt: Float, pageHeightPt: Float): List<Float> {
        val n = points.size / 2
        if (n < 3) return points.take(n * 2)
        val xs = FloatArray(n) { points[it * 2] * pageWidthPt }
        val ys = FloatArray(n) { points[it * 2 + 1] * pageHeightPt }
        val kept = dropJitter(xs, ys)
        if (kept.size < 3) return listOf(points[0], points[1], points[n * 2 - 2], points[n * 2 - 1])
        val curve = catmullRom(kept.map { xs[it] }.toFloatArray(), kept.map { ys[it] }.toFloatArray())
        return curve.first.indices.flatMap { listOf(curve.first[it] / pageWidthPt, curve.second[it] / pageHeightPt) }
    }

    /**
     * The stroke under the pen, smoothed as it grows (review of Edit PDF round 1, m8). Smoothing the whole stroke on
     * every frame took longer the longer the stroke and stuttered on a long scribble. Here each new sample finishes the
     * curve segments that no later sample can change (a segment depends on one sample either side), and only the last
     * few segments are worked out again for the preview, so a frame costs the same however long the stroke. The
     * preview is the dense curve, not thinned; the stroke saved on pen up is still the full [smooth] pass.
     *
     * Not thread-safe: fed and read on the main thread, one stroke at a time; [reset] between strokes.
     */
    class Live(private val pageWidthPt: Float, private val pageHeightPt: Float, private val curveGapPt: Float = MAX_CURVE_GAP_PT) {
        // The kept samples, in points; grown by doubling, never copied per frame (m-e).
        private var keptX = FloatArray(64)
        private var keptY = FloatArray(64)
        private var kept = 0
        // The preview as x, y shares of the page: [finishedLength] floats of finished curve, then the tail last worked out.
        private var out = FloatArray(256)
        private var finishedLength = 0
        private var length = 0
        private var finished = 0
        private var rawX = 0f
        private var rawY = 0f
        private var firstX = 0f
        private var firstY = 0f
        private val toFinished = Emit { x, y -> finishedLength = put(finishedLength, x, y) }
        private val toTail = Emit { x, y -> length = put(length, x, y) }

        /** How many samples have been added; the editor feeds the ones it has not yet given. */
        var samples = 0
            private set

        /** Curve segments worked out so far, finished or recomputed; for tests that the cost does not grow per frame. */
        internal var segmentsComputed = 0
            private set

        /** Floats the last [previewPoints] wrote; for tests that a frame does not copy the whole stroke (m-e). */
        internal var lastWritten = 0
            private set

        /**
         * The buffer [previewPoints] fills: x, y shares of the page, valid up to the length it returns. Read it after the
         * call (it may be replaced when the stroke grows) and do not keep it.
         */
        val points: FloatArray get() = out

        fun reset() {
            kept = 0; finishedLength = 0; length = 0; finished = 0; samples = 0; lastWritten = 0
        }

        /** Puts the point ([x], [y]) in points as a share of the page at [at]; returns the length after it. */
        private fun put(at: Int, x: Float, y: Float): Int {
            if (at + 2 > out.size) out = out.copyOf(maxOf(out.size * 2, at + 2))
            out[at] = x / pageWidthPt
            out[at + 1] = y / pageHeightPt
            return at + 2
        }

        /** Adds the sample ([nx], [ny]) as shares of the page. */
        fun add(nx: Float, ny: Float) {
            val x = nx * pageWidthPt
            val y = ny * pageHeightPt
            if (samples == 0) { firstX = nx; firstY = ny }
            samples++
            rawX = x; rawY = y
            if (kept == 0 || hypot(x - keptX[kept - 1], y - keptY[kept - 1]) >= MIN_STEP_PT) {
                if (kept == keptX.size) { keptX = keptX.copyOf(kept * 2); keptY = keptY.copyOf(kept * 2) }
                keptX[kept] = x; keptY[kept] = y; kept++
            }
            // Segment i needs kept samples i - 1 to i + 2; the last kept sample may still be replaced by the newest one,
            // so a segment is final when it needs only the ones before that.
            while (finished <= kept - 4) {
                if (finishedLength == 0) toFinished.put(keptX[0], keptY[0])
                val i = finished
                val bx = if (i - 1 < 0) 2f * keptX[0] - keptX[1] else keptX[i - 1]
                val by = if (i - 1 < 0) 2f * keptY[0] - keptY[1] else keptY[i - 1]
                appendSegment(bx, by, keptX[i], keptY[i], keptX[i + 1], keptY[i + 1], keptX[i + 2], keptY[i + 2], toFinished, curveGapPt)
                segmentsComputed++
                finished++
            }
        }

        /**
         * Works out the stroke so far into [points] and returns how many floats of it are valid: the finished curve is
         * kept from frame to frame and only the last few segments are written again, so a frame costs the same however
         * long the stroke (m-e). The first and newest samples are exact; fewer than three samples are given as they are.
         */
        fun previewPoints(): Int {
            if (samples == 0) { lastWritten = 0; return 0 }
            val lastX = rawX / pageWidthPt
            val lastY = rawY / pageHeightPt
            if (samples < 3 || kept < 2) {
                // Nothing is finished yet (that takes four kept samples), so the start of the buffer is free.
                if (out.size < 4) out = FloatArray(256)
                out[0] = firstX; out[1] = firstY
                if (samples == 1) { lastWritten = 2; return 2 }
                out[2] = lastX; out[3] = lastY
                lastWritten = 4
                return 4
            }
            // The kept samples with the newest as the end, as the saved stroke treats its last sample.
            var n = kept
            var replaced = false
            if (rawX != keptX[kept - 1] || rawY != keptY[kept - 1]) {
                if (hypot(rawX - keptX[kept - 1], rawY - keptY[kept - 1]) < MIN_STEP_PT && kept > 1) replaced = true else n = kept + 1
            }
            fun px(k: Int) = if ((replaced && k == kept - 1) || k == kept) rawX else keptX[k]
            fun py(k: Int) = if ((replaced && k == kept - 1) || k == kept) rawY else keptY[k]
            fun x(k: Int) = if (k < 0) 2f * px(0) - px(1) else if (k >= n) 2f * px(n - 1) - px(n - 2) else px(k)
            fun y(k: Int) = if (k < 0) 2f * py(0) - py(1) else if (k >= n) 2f * py(n - 1) - py(n - 2) else py(k)
            length = finishedLength
            if (finishedLength == 0) toTail.put(px(0), py(0))
            for (i in finished until n - 1) {
                appendSegment(x(i - 1), y(i - 1), px(i), py(i), px(i + 1), py(i + 1), x(i + 2), y(i + 2), toTail, curveGapPt)
                segmentsComputed++
            }
            out[0] = firstX; out[1] = firstY
            out[length - 2] = lastX; out[length - 1] = lastY
            lastWritten = length - finishedLength
            return length
        }

        /** The stroke so far as x, y shares of the page (a copy of [points]); see [previewPoints]. */
        fun preview(): FloatArray = previewPoints().let { out.copyOf(it) }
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
