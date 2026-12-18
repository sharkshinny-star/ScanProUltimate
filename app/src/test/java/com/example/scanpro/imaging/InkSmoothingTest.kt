package com.example.scanpro.imaging

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W1-C: pen strokes keep their ends, stay near what was drawn, and stay a bounded size. */
class InkSmoothingTest {
    private val w = 600f
    private val h = 800f

    private fun shares(pts: List<Pair<Float, Float>>) = pts.flatMap { listOf(it.first / w, it.second / h) }

    /** Distance in points from (x, y) to the polyline [line] (points, not shares). */
    private fun distanceToLine(x: Float, y: Float, line: List<Pair<Float, Float>>): Float {
        var best = Float.MAX_VALUE
        for (i in 0 until line.size - 1) {
            best = minOf(best, InkSmoothing.segmentDistance(x, y, line[i].first, line[i].second, line[i + 1].first, line[i + 1].second))
        }
        return best
    }

    private fun toPoints(out: List<Float>) = (0 until out.size / 2).map { out[it * 2] * w to out[it * 2 + 1] * h }

    @Test
    fun endpointsAreKeptExactly() {
        val raw = (0..40).map { 100f + it * 5f to 200f + sin(it / 4f) * 30f }
        val out = InkSmoothing.smooth(shares(raw), w, h)
        assertEquals(raw.first().first / w, out[0], 1e-6f)
        assertEquals(raw.first().second / h, out[1], 1e-6f)
        assertEquals(raw.last().first / w, out[out.size - 2], 1e-6f)
        assertEquals(raw.last().second / h, out[out.size - 1], 1e-6f)
    }

    @Test
    fun smoothedStrokeStaysNearTheRawPolyline() {
        // A coarse circle (a fast scribble drops samples): the curve rounds the corners, never overshoots them.
        val raw = (0..36).map { 300f + 120f * cos(it * 2 * PI / 36).toFloat() to 400f + 120f * sin(it * 2 * PI / 36).toFloat() }
        val out = toPoints(InkSmoothing.smooth(shares(raw), w, h))
        val worst = out.maxOf { distanceToLine(it.first, it.second, raw) }
        // The chord of a 36-gon of radius 120 is 21 pt long and sags 0.5 pt; the curve may sit at most that far outside it.
        assertTrue("overshoot $worst", worst <= 0.6f)
        assertTrue("still a circle: ${out.size} points", out.size >= 20)
    }

    @Test
    fun aSharpCornerDoesNotOvershoot() {
        // Samples 10 pt apart round a right angle: rounded off by well under a point, nothing beyond the corner.
        val raw = (0..10).map { 100f + it * 10f to 100f } + (1..10).map { 200f to 100f + it * 10f }
        val out = toPoints(InkSmoothing.smooth(shares(raw), w, h))
        val worst = out.maxOf { distanceToLine(it.first, it.second, raw) }
        assertTrue("overshoot $worst", worst <= 1f)
        assertTrue(out.all { it.first <= 201f && it.second >= 99f })
    }

    @Test
    fun aLongGapStaysStraight() {
        // Samples 100 pt apart (a flick): no curve is swung through them, so nothing leaves the drawn line.
        val raw = listOf(100f to 100f, 200f to 100f, 300f to 100f, 300f to 200f, 300f to 300f)
        val out = toPoints(InkSmoothing.smooth(shares(raw), w, h))
        assertTrue(out.all { it.first <= 300.01f && it.second >= 99.99f })
        assertEquals(0f, out.maxOf { distanceToLine(it.first, it.second, raw) }, 0.01f)
    }

    @Test
    fun longScribbleStaysUnderTheCapAndWithinTolerance() {
        val random = Random(7)
        val raw = (0 until 1000).map { i ->
            val t = i / 1000f
            (50f + 500f * t + random.nextFloat() * 0.4f) to (400f + 150f * sin(t * 40f) + random.nextFloat() * 0.4f)
        }
        val out = InkSmoothing.smooth(shares(raw), w, h)
        assertTrue("${out.size / 2} points", out.size / 2 < 400)
        val worst = toPoints(out).maxOf { distanceToLine(it.first, it.second, raw) }
        assertTrue("deviation $worst", worst <= 1.5f)
    }

    @Test
    fun pointCountIsBoundedEvenForAWildStroke() {
        val random = Random(3)
        val raw = (0 until 5000).map { random.nextFloat() * w to random.nextFloat() * h }
        val out = InkSmoothing.smooth(shares(raw), w, h)
        assertTrue("${out.size / 2} points", out.size / 2 <= InkSmoothing.MAX_POINTS)
    }

    @Test
    fun aStraightStrokeBecomesTwoPoints() {
        val raw = (0..50).map { 100f + it * 4f to 300f + it * 2f }
        assertEquals(4, InkSmoothing.smooth(shares(raw), w, h).size)
    }

    @Test
    fun jitterOfAStillFingerIsDropped() {
        val raw = listOf(100f to 100f, 100.1f to 100.1f, 100.2f to 99.9f, 300f to 100f, 300.1f to 100.1f)
        val out = InkSmoothing.smooth(shares(raw), w, h)
        assertTrue(out.size / 2 <= 4)
        assertEquals(300f / w, out[out.size - 2], 0.001f)
    }

    @Test
    fun shortAndDegenerateInputIsReturnedAsItIs() {
        assertEquals(emptyList<Float>(), InkSmoothing.smooth(emptyList(), w, h))
        assertEquals(listOf(0.1f, 0.2f), InkSmoothing.smooth(listOf(0.1f, 0.2f), w, h))
        assertEquals(listOf(0.1f, 0.2f, 0.3f, 0.4f), InkSmoothing.smooth(listOf(0.1f, 0.2f, 0.3f, 0.4f), w, h))
        assertEquals(4, InkSmoothing.smooth(listOf(0.1f, 0.2f, 0.1f, 0.2f, 0.1f, 0.2f), w, h).size)
    }

    @Test
    fun outputStaysOnThePage() {
        val raw = listOf(1f to 1f, 590f to 5f, 599f to 2f, 595f to 790f, 599f to 799f).map { it.first to it.second }
        val out = InkSmoothing.smooth(shares(raw), w, h)
        assertTrue(out.all { it in 0f..1f })
    }

    @Test
    fun denseHistoryFollowsTheDrawnCurveClosely() {
        // The in-between samples of a fast stroke (the batched touch history): the stroke stays within a fraction of a point.
        val curve = { t: Float -> 80f + 400f * t to 400f + 100f * sin(t * 6f) }
        val truth = (0..4000).map { curve(it / 4000f) }
        val dense = (0..160).map { curve(it / 160f) }
        val worst = toPoints(InkSmoothing.smooth(shares(dense), w, h)).maxOf { distanceToLine(it.first, it.second, truth) }
        assertTrue("deviation $worst", worst <= 0.6f)
        // The same curve from a fifth of the samples is still close, and has no more points than the dense one.
        val sparse = (0..32).map { curve(it / 32f) }
        val sparseOut = InkSmoothing.smooth(shares(sparse), w, h)
        assertTrue(toPoints(sparseOut).maxOf { distanceToLine(it.first, it.second, truth) } <= 2f)
    }

    // ---- m8: the live preview smooths only the tail

    private fun wobble(n: Int) = (0 until n).map { 40f + it * 0.9f + sin(it / 9f) * 3f to 300f + sin(it / 5f) * 60f + cos(it / 3f) * 4f }

    @Test
    fun theLivePreviewIsTheSameCurveAsSmoothingTheWholeStrokeAtOnce() {
        for (n in listOf(2, 3, 4, 5, 9, 40, 300)) {
            val raw = shares(wobble(n))
            val live = InkSmoothing.Live(w, h)
            for (i in 0 until n) live.add(raw[i * 2], raw[i * 2 + 1])
            val preview = live.preview().toList()
            val whole = InkSmoothing.dense(raw, w, h)
            assertEquals("points for $n samples", whole.size, preview.size)
            for (i in whole.indices) assertEquals("point $i of $n samples", whole[i], preview[i], 1e-5f)
        }
    }

    @Test
    fun theLivePreviewIsRightAtEveryStepNotOnlyAtTheEnd() {
        val raw = shares(wobble(120))
        val live = InkSmoothing.Live(w, h)
        for (i in 0 until 120) {
            live.add(raw[i * 2], raw[i * 2 + 1])
            val whole = InkSmoothing.dense(raw.take((i + 1) * 2), w, h)
            val preview = live.preview().toList()
            assertEquals("after ${i + 1} samples", whole.size, preview.size)
            for (k in whole.indices) assertEquals("after ${i + 1} samples, number $k", whole[k], preview[k], 1e-5f)
        }
    }

    @Test
    fun aFrameCostsTheSameHoweverLongTheStrokeIsSoALongStrokeDoesNotStutter() {
        val raw = shares(wobble(4000))
        val live = InkSmoothing.Live(w, h)
        var worstFrame = 0
        for (i in 0 until 4000) {
            val before = live.segmentsComputed
            live.add(raw[i * 2], raw[i * 2 + 1])
            live.preview()
            worstFrame = maxOf(worstFrame, live.segmentsComputed - before)
        }
        // Each sample finishes at most a segment or two and the preview redoes the last few: bounded, not growing with the stroke.
        assertTrue("worst frame worked out $worstFrame segments", worstFrame <= 8)
        assertTrue("whole stroke worked out ${live.segmentsComputed} segments", live.segmentsComputed <= 4000 * 8)
        // A pass over the whole stroke on every frame would have been about n squared / 2 segments.
        assertTrue(live.segmentsComputed < 4000 * 4000 / 2 / 100)
    }

    @Test
    fun aFrameWritesOnlyTheTailNotTheWholeStroke() {
        // m-e: the preview copied every kept sample (boxed) and the whole curve on each frame.
        val raw = shares(wobble(4000))
        val live = InkSmoothing.Live(w, h)
        var worst = 0
        var length = 0
        for (i in 0 until 4000) {
            live.add(raw[i * 2], raw[i * 2 + 1])
            length = live.previewPoints()
            worst = maxOf(worst, live.lastWritten)
        }
        assertTrue("the stroke is long: $length floats", length > 4000)
        assertTrue("worst frame wrote $worst floats", worst <= 200)
        // The buffer and the copy agree.
        assertEquals(live.points.copyOf(length).toList(), live.preview().toList())
    }

    @Test
    fun aLivePreviewKeepsTheFirstAndNewestSamplesExactAndResets() {
        val raw = shares(wobble(30))
        val live = InkSmoothing.Live(w, h)
        assertEquals(0, live.preview().size)
        for (i in 0 until 30) live.add(raw[i * 2], raw[i * 2 + 1])
        val p = live.preview()
        assertEquals(raw[0], p[0], 1e-6f); assertEquals(raw[1], p[1], 1e-6f)
        assertEquals(raw[58], p[p.size - 2], 1e-6f); assertEquals(raw[59], p[p.size - 1], 1e-6f)
        live.reset()
        assertEquals(0, live.samples)
        assertEquals(0, live.preview().size)
        live.add(0.5f, 0.5f)
        assertEquals(listOf(0.5f, 0.5f), live.preview().toList())
    }
}
