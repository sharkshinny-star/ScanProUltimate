package com.example.scanpro.scanner

import org.opencv.core.Mat
import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What the inside of a live outline says about it ([PageEvidence]). */
enum class PageVerdict {
    /** Not looked at: ID card mode, no outline, or a detection made by hand. Nothing is held back. */
    NOT_MEASURED,
    /** Print or writing, or a light, even, almost colourless sheet lighter than what is round it: Auto may take it. */
    PAGE,
    /** Could be a page (a plain cover, a coloured or blurred sheet) and could be a cupboard: outlined, never taken by itself. */
    UNSURE,
    /** A door, a window, tiles: not outlined, "Point at a document". */
    NOT_A_PAGE
}

/**
 * Whether what the live camera has outlined is a page. The outline finder looks for four clean straight edges, and a
 * panelled door has those as well as any sheet: the owner's camera said "Page found, hold still" over a door and Auto
 * would have taken it. So Auto now needs something that speaks for a page, not only nothing that speaks against one.
 *
 * Measured once per frame, on the unblurred grey picture at analysis size and the small colour map already made for the
 * outline, over the middle 84% of the outline. 32 scan lines run across it and 32 down it (one sample per pixel):
 * - **text cells**: of 8 by 8 cells, the share with at least three thin dark strokes per 100 px in *both* directions and
 *   more dark than light away from the cell's middle tone. Print and handwriting do that; the grooves of a door, tile
 *   joints and the folds of a curtain run one way or lie far apart, and stone or carpet is as often lighter as darker.
 * - **long edges**: steps of brightness followed over a quarter of the scan lines: panels, frames, rails, folds.
 * - **paper**: how light, how coloured and how even the inside is, and on how many sides it is lighter than outside.
 * - **cut sides**: sides that lie on the edge of the picture.
 *
 * Thresholds were set on one half of the bench's pages and drawn rooms and checked on the other (`livegate` in
 * `scripts/scan-bench`). Only the live camera uses the verdict; the crop of a photo already taken does not.
 */
object PageEvidence {
    class Measure(
        /** Share of cells with thin dark strokes in both directions. */
        val strokeCells: Double,
        /** The part of [strokeCells] whose tones lean to the dark side, as ink on paper does. */
        val textCells: Double,
        /** Long edges met by the lines that run across, and by the ones that run down. */
        val edgesAcross: Int, val edgesDown: Int,
        /** Paper level, 0 to 255: the 70th percentile of the inside. */
        val level: Int,
        /** Sides whose inside is clearly lighter than the strip just outside. */
        val lighterSides: Int,
        /** Median of [DocumentEdgeDetector.chromaMap] inside (white paper about 3, warm light about 25, wood about 80); null without colour. */
        val chroma: Int?,
        /** Sides on the edge of the picture. */
        val cutSides: Int,
        /** Share of cells whose own paper level is close to [level]. */
        val even: Double,
    )

    /** The verdict on the outline [points] (TL, TR, BR, BL at [gray]'s scale); [chroma] is the same view at any size. */
    fun judge(points: List<Point>, gray: Mat, chroma: Mat?): PageVerdict =
        measure(points, gray, chroma)?.let(::verdict) ?: PageVerdict.UNSURE

    fun verdict(m: Measure): PageVerdict {
        val chroma = m.chroma ?: 0
        val fewer = min(m.edgesAcross, m.edgesDown)
        val more = max(m.edgesAcross, m.edgesDown)
        val paper = chroma <= PAPER_CHROMA && m.level >= PAPER_LEVEL
        // Written on: a little print is enough on paper that is lighter than its surroundings, much of it on tinted or shaded paper.
        if (paper && (m.textCells >= SOME_TEXT && m.lighterSides >= 2 || m.textCells >= CLEAR_TEXT)) return PageVerdict.PAGE
        if (m.textCells >= MUCH_TEXT && chroma <= TINTED_CHROMA && m.lighterSides >= 2) return PageVerdict.PAGE
        // White paper in poor light is grey to the camera (F1023): an even, colourless sheet, lighter than round it, whose marks
        // are ink. Stone and brick have marks as often lighter as darker, or are uneven. Little print is enough on a very even sheet.
        val dimSheet = chroma <= PAPER_CHROMA && m.level >= DIM_PAPER_LEVEL && m.lighterSides >= 3 && m.cutSides == 0 &&
            m.even >= DIM_EVEN && m.textCells >= INK_SHARE * m.strokeCells
        if (dimSheet && (m.textCells >= CLEAR_TEXT || m.textCells >= SOME_TEXT && m.lighterSides == 4 && m.even >= VERY_EVEN)) return PageVerdict.PAGE
        // A sheet with nothing readable on it: light, even, lighter than its surroundings and without panels or folds.
        val sheet = chroma <= PAPER_CHROMA && m.level >= SHEET_LEVEL && m.lighterSides >= 3 && m.even >= SHEET_EVEN && m.cutSides == 0
        if (sheet && fewer <= 3 && (more <= 20 || m.lighterSides == 4 && m.level >= BRIGHT_SHEET_LEVEL)) return PageVerdict.PAGE
        if (m.textCells < NO_TEXT && m.strokeCells < NO_STROKES) {
            val panelled = fewer >= 4 && (chroma >= TINTED_CHROMA || more >= 10 && !(paper && m.lighterSides >= 3))
            if (panelled || m.cutSides >= 1 && !paper) return PageVerdict.NOT_A_PAGE
        }
        return PageVerdict.UNSURE
    }

    private const val PAPER_CHROMA = 30
    private const val TINTED_CHROMA = 45
    private const val PAPER_LEVEL = 140
    private const val DIM_PAPER_LEVEL = 75
    private const val DIM_EVEN = 0.8
    private const val VERY_EVEN = 0.95
    private const val INK_SHARE = 0.7
    private const val SHEET_LEVEL = 150
    private const val BRIGHT_SHEET_LEVEL = 170
    private const val SHEET_EVEN = 0.9
    private const val SOME_TEXT = 0.05
    private const val CLEAR_TEXT = 0.12
    private const val MUCH_TEXT = 0.30
    private const val NO_TEXT = 0.02
    private const val NO_STROKES = 0.03

    private const val LINES = 32
    private const val CELLS = 8
    private const val INSET = 0.08
    private const val SPAN = 1 - 2 * INSET
    private const val MAX_STEPS = 1200
    /** Wider than this (px) a dark dip is a shadow or a gap, not a stroke of a letter. */
    private const val MAX_STROKE = 14
    private const val STROKES_PER_100 = 3.0
    private const val INK_LEAN = 2.0

    /** Kept per thread (the camera's analysis thread), so a frame allocates next to nothing. */
    private class Scratch {
        var gray = ByteArray(0)
        var chroma = ByteArray(0)
        val line = IntArray(MAX_STEPS)
        val strokes = Array(2) { IntArray(CELLS * CELLS) }
        val tones = Array(CELLS * CELLS) { IntArray(64) }
        /** Edges open on the last scan line and on this one: place, sign and length in lines. */
        var open = Array(3) { IntArray(MAX_STEPS) }
        var next = Array(3) { IntArray(MAX_STEPS) }
    }

    private val scratch = ThreadLocal<Scratch>()

    fun measure(points: List<Point>, gray: Mat, chroma: Mat?): Measure? {
        if (gray.cols() <= 0 || gray.rows() <= 0) return null
        val s = scratch.get() ?: Scratch().also(scratch::set)
        val pixels = gray.cols() * gray.rows()
        if (s.gray.size < pixels) s.gray = ByteArray(pixels)
        gray.get(0, 0, s.gray)
        val colour = chroma?.takeIf { it.cols() > 0 && it.rows() > 0 }
        if (colour != null) {
            val size = colour.cols() * colour.rows()
            if (s.chroma.size < size) s.chroma = ByteArray(size)
            colour.get(0, 0, s.chroma)
        }
        return measure(points, s.gray, gray.cols(), gray.rows(), if (colour == null) null else s.chroma, colour?.cols() ?: 0, colour?.rows() ?: 0)
    }

    /** [measure] on plain bytes, row by row. */
    fun measure(points: List<Point>, gray: ByteArray, width: Int, height: Int, chroma: ByteArray?, chromaWidth: Int, chromaHeight: Int): Measure? {
        if (points.size != 4) return null
        val (tl, tr, br, bl) = points
        val s = scratch.get() ?: Scratch().also(scratch::set)
        s.strokes.forEach { it.fill(0) }
        s.tones.forEach { it.fill(0) }
        // The place at the shares u across and v down the outline.
        fun x(u: Double, v: Double) = (tl.x + (tr.x - tl.x) * u) * (1 - v) + (bl.x + (br.x - bl.x) * u) * v
        fun y(u: Double, v: Double) = (tl.y + (tr.y - tl.y) * u) * (1 - v) + (bl.y + (br.y - bl.y) * u) * v
        val wide = (hypot(tr.x - tl.x, tr.y - tl.y) + hypot(br.x - bl.x, br.y - bl.y)) / 2
        val tall = (hypot(bl.x - tl.x, bl.y - tl.y) + hypot(br.x - tr.x, br.y - tr.y)) / 2

        val need = DoubleArray(2)
        val longEdges = IntArray(2)
        for (direction in 0..1) { // 0: the lines run across, 1: down
            val n = ((if (direction == 0) wide else tall) * SPAN).toInt().coerceIn(32, MAX_STEPS)
            need[direction] = STROKES_PER_100 * n * LINES / (CELLS * CELLS) / 100
            val line = s.line
            var openCount = 0
            for (l in 0 until LINES) {
                val c = INSET + SPAN * (l + 0.5) / LINES
                for (i in 0 until n) {
                    val a = INSET + SPAN * (i + 0.5) / n
                    val px = (if (direction == 0) x(a, c) else x(c, a)).toInt().coerceIn(0, width - 1)
                    val py = (if (direction == 0) y(a, c) else y(c, a)).toInt().coerceIn(0, height - 1)
                    line[i] = gray[py * width + px].toInt() and 255
                }
                var before = line[0]
                for (i in 1 until n - 1) { val now = line[i]; line[i] = (before + 2 * now + line[i + 1]) / 4; before = now }
                val across = l * CELLS / LINES
                fun cell(i: Int): Int { val along = i * CELLS / n; return if (direction == 0) across * CELLS + along else along * CELLS + across }
                for (i in 0 until n) s.tones[cell(i)][line[i] shr 2]++
                countStrokes(line, n) { s.strokes[direction][cell(it)]++ }
                openCount = followEdges(s, n, openCount) { longEdges[direction]++ }
            }
        }

        var strokeCells = 0; var textCells = 0
        for (i in 0 until CELLS * CELLS) if (s.strokes[0][i] >= need[0] && s.strokes[1][i] >= need[1]) {
            strokeCells++
            val h = s.tones[i]; val count = h.sum(); val middle = percentile(h, count, 0.5)
            if (middle - percentile(h, count, 0.06) > INK_LEAN * (percentile(h, count, 0.94) - middle)) textCells++
        }
        val all = IntArray(64)
        for (h in s.tones) for (i in h.indices) all[i] += h[i]
        val level = percentile(all, all.sum(), 0.7) * 4 + 2
        val even = s.tones.count { abs(percentile(it, it.sum(), 0.7) * 4 + 2 - level) <= max(16, level * 15 / 100) }

        val colour = if (chroma == null) null else {
            val h = IntArray(256)
            for (i in 0 until 24) for (j in 0 until 24) {
                val u = INSET + SPAN * (i + 0.5) / 24; val v = INSET + SPAN * (j + 0.5) / 24
                val cx = (x(u, v) * chromaWidth / width).toInt().coerceIn(0, chromaWidth - 1)
                val cy = (y(u, v) * chromaHeight / height).toInt().coerceIn(0, chromaHeight - 1)
                h[chroma[cy * chromaWidth + cx].toInt() and 255]++
            }
            percentile(h, 24 * 24, 0.5)
        }
        val cells = (CELLS * CELLS).toDouble()
        return Measure(
            strokeCells / cells, textCells / cells, longEdges[0], longEdges[1], level,
            lighterSides(points, gray, width, height), colour, cutSides(points, width, height), even / cells
        )
    }

    /** Calls [found] with the start of every thin dark dip in the first [n] samples of [line]. */
    private inline fun countStrokes(line: IntArray, n: Int, found: (Int) -> Unit) {
        var peak = line[0]; var low = 0; var start = -1; var step = 0
        for (i in 1 until n) {
            val g = line[i]
            if (start < 0) {
                step = max(9, peak / 10)
                if (g > peak) peak = g else if (g < peak - step) { start = i; low = g }
            } else if (g < low) low = g
            else if (g > low + step || i - start > MAX_STROKE) {
                if (i - start <= MAX_STROKE) found(start)
                start = -1; peak = g
            }
        }
    }

    /**
     * Finds the steps of brightness on this scan line, joins each to the nearest open one of the same sign from the line
     * before, and calls [long] once for each that has lasted a quarter of the lines. Returns how many are open now.
     */
    private inline fun followEdges(s: Scratch, n: Int, openCount: Int, long: () -> Unit): Int {
        val line = s.line; val (place, sign, length) = s.open; val (newPlace, newSign, newLength) = s.next
        val drift = max(3, n / 60)
        var count = 0
        var i = 4
        while (i < n - 4) {
            val d = line[i + 3] - line[i - 3]
            val strongest = abs(d) >= abs(line[i + 2] - line[i - 4]) && abs(d) >= abs(line[i + 4] - line[i - 2])
            if (strongest && abs(d) >= max(8, (line[i + 3] + line[i - 3]) / 20)) {
                val up = if (d > 0) 1 else -1
                var from = -1
                for (o in 0 until openCount) {
                    if (sign[o] == up && abs(place[o] - i) <= drift && (from < 0 || abs(place[o] - i) < abs(place[from] - i))) from = o
                }
                newPlace[count] = i; newSign[count] = up; newLength[count] = (if (from < 0) 0 else length[from]) + 1
                if (newLength[count] == LINES / 4) long()
                count++
                i += 3
            } else i++
        }
        val last = s.open; s.open = s.next; s.next = last
        return count
    }

    /** Sides whose inside (4 to 14 px in) is lighter than the outside (as far out) by a tenth, or 12 levels. */
    private fun lighterSides(points: List<Point>, gray: ByteArray, width: Int, height: Int): Int {
        val cx = points.sumOf { it.x } / 4; val cy = points.sumOf { it.y } / 4
        val inside = IntArray(256); val outside = IntArray(256)
        return (0 until 4).count { k ->
            val a = points[k]; val b = points[(k + 1) % 4]
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 8) return@count false
            var nx = -(b.y - a.y) / length; var ny = (b.x - a.x) / length
            if (nx * (cx - (a.x + b.x) / 2) + ny * (cy - (a.y + b.y) / 2) > 0) { nx = -nx; ny = -ny }
            inside.fill(0); outside.fill(0)
            for (i in 0..24) {
                val t = 0.12 + 0.76 * i / 24
                val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
                for (d in 4..14 step 2) {
                    val xi = (x - nx * d).toInt(); val yi = (y - ny * d).toInt()
                    if (xi in 0 until width && yi in 0 until height) inside[gray[yi * width + xi].toInt() and 255]++
                    val xo = (x + nx * d).toInt(); val yo = (y + ny * d).toInt()
                    if (xo in 0 until width && yo in 0 until height) outside[gray[yo * width + xo].toInt() and 255]++
                }
            }
            val ins = inside.sum(); val outs = outside.sum()
            if (ins < 40 || outs < 40) return@count false
            val beyond = percentile(outside, outs, 0.5)
            percentile(inside, ins, 0.5) >= beyond + max(12, beyond / 10)
        }
    }

    private fun cutSides(points: List<Point>, width: Int, height: Int): Int {
        val margin = 0.012 * max(width, height)
        return (0 until 4).count { k ->
            val a = points[k]; val b = points[(k + 1) % 4]
            max(a.x, b.x) < margin || max(a.y, b.y) < margin || min(a.x, b.x) > width - margin || min(a.y, b.y) > height - margin
        }
    }

    private fun percentile(histogram: IntArray, count: Int, share: Double): Int {
        var left = (count * share).toInt()
        for (i in histogram.indices) { left -= histogram[i]; if (left < 0) return i }
        return histogram.size - 1
    }
}
