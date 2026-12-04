package com.example.scanpro.scanner

import org.opencv.core.Mat
import org.opencv.core.Point
import kotlin.math.hypot
import kotlin.math.max

/**
 * T72 (F374): does the inside of an outline look like paper with writing on it? Used by the post-capture crop gate when
 * no ML page score is available, so a laptop, a keyboard or a notebook cover found in a photo with no page is not taken
 * for the page (6 of the 12 no-page bench scenes were cropped before). Kept apart from [DocumentEdgeDetector] so it runs
 * in JVM unit tests, like [PageFraming].
 *
 * Measured on the unblurred grey picture at analysis size, over the outline shrunk to its middle 76% (so a printed dark
 * border or the page's own shadow is not counted), sampled on a 160 by 160 grid split into 8 by 8 cells:
 * - **ink**: a sample darker than its cell's paper level (85th percentile) by at least 20 grey levels and 35% of it.
 *   Text gives a few per cent spread over most cells; a screen, a cover or a blank desk gives none; a keyboard's dark
 *   gaps between keys give far more than text does.
 * - **paper level**: the 85th percentile of all samples, against the median of a strip 4 to 14 px outside the outline.
 */
object PageLikeness {
    class Measure(val inkShare: Double, val inkSpread: Double, val paperLevel: Int, val outsideLevel: Int?) {
        /** Text-like marks over much of the inside: what a page has and a screen, keyboard or cover does not. */
        val texty: Boolean get() = inkShare in MIN_TEXT_INK..MAX_TEXT_INK && inkSpread >= MIN_INK_SPREAD
        /** Nothing written on it, and no brighter than what is round it: a cover or an object, not a sheet of paper. */
        val blankAndDull: Boolean get() = inkShare < BLANK_INK && outsideLevel != null && paperLevel < outsideLevel + PAPER_STEP
    }

    const val MIN_TEXT_INK = 0.008
    const val MAX_TEXT_INK = 0.25
    const val MIN_INK_SPREAD = 0.3
    const val BLANK_INK = 0.004
    const val PAPER_STEP = 10

    private const val GRID = 160
    private const val CELLS = 8
    private const val INSET = 0.12

    /**
     * Whether the outline [points] (ordered TL, TR, BR, BL at [gray]'s scale) is an object rather than a page: a
     * dark-rimmed object ([framedSides] of at least [DocumentDetection.FRAMED_OBJECT_SIDES]) with no text-like ink
     * inside, or a blank inside no brighter than its surroundings. A dark-bordered printed page keeps its crop: its
     * inside is written on.
     */
    fun looksLikeObject(points: List<Point>, gray: Mat, framedSides: Int): Boolean {
        val m = measure(points, gray) ?: return false
        return (framedSides >= DocumentDetection.FRAMED_OBJECT_SIDES && !m.texty) || m.blankAndDull
    }

    fun measure(points: List<Point>, gray: Mat): Measure? {
        val width = gray.cols(); val height = gray.rows()
        if (width <= 0 || height <= 0) return null
        val buffer = ByteArray(width * height)
        gray.get(0, 0, buffer)
        fun at(x: Double, y: Double): Int? {
            val xi = x.toInt(); val yi = y.toInt()
            return if (xi < 0 || yi < 0 || xi >= width || yi >= height) null else buffer[yi * width + xi].toInt() and 255
        }
        fun bilinear(u: Double, v: Double): Pair<Double, Double> {
            val topX = points[0].x + (points[1].x - points[0].x) * u; val topY = points[0].y + (points[1].y - points[0].y) * u
            val botX = points[3].x + (points[2].x - points[3].x) * u; val botY = points[3].y + (points[2].y - points[3].y) * u
            return (topX + (botX - topX) * v) to (topY + (botY - topY) * v)
        }
        val per = GRID / CELLS
        val all = ArrayList<Int>(GRID * GRID)
        var ink = 0; var counted = 0; var inkyCells = 0
        for (ci in 0 until CELLS) for (cj in 0 until CELLS) {
            val cell = ArrayList<Int>(per * per)
            for (i in 0 until per) for (j in 0 until per) {
                val u = INSET + (1 - 2 * INSET) * ((ci * per + i) + 0.5) / GRID
                val v = INSET + (1 - 2 * INSET) * ((cj * per + j) + 0.5) / GRID
                val (x, y) = bilinear(u, v)
                at(x, y)?.let(cell::add)
            }
            if (cell.isEmpty()) continue
            val sorted = cell.sorted()
            val paper = sorted[(sorted.size * 0.85).toInt().coerceAtMost(sorted.size - 1)]
            val limit = paper - max(20.0, paper * 0.35)
            val dark = cell.count { it < limit }
            ink += dark; counted += cell.size
            if (dark.toDouble() / cell.size in 0.005..0.5) inkyCells++
            all += cell
        }
        if (counted == 0) return null
        val sortedAll = all.sorted()
        val paperLevel = sortedAll[(sortedAll.size * 0.85).toInt().coerceAtMost(sortedAll.size - 1)]
        // Outside: a strip 4 to 14 px out along the middle 76% of each side, where it is in the frame.
        val cx = points.sumOf { it.x } / 4; val cy = points.sumOf { it.y } / 4
        val outside = ArrayList<Int>(400)
        for (s in 0 until 4) {
            val a = points[s]; val b = points[(s + 1) % 4]
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 8.0) continue
            var nx = -(b.y - a.y) / length; var ny = (b.x - a.x) / length
            if (nx * (cx - (a.x + b.x) / 2) + ny * (cy - (a.y + b.y) / 2) > 0) { nx = -nx; ny = -ny } // outwards
            for (k in 0..24) {
                val t = 0.12 + 0.76 * k / 24
                val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
                for (d in 4..14 step 2) at(x + nx * d, y + ny * d)?.let(outside::add)
            }
        }
        val outsideLevel = if (outside.size < 30) null else outside.sorted()[outside.size / 2]
        return Measure(ink.toDouble() / counted, inkyCells.toDouble() / (CELLS * CELLS), paperLevel, outsideLevel)
    }
}
