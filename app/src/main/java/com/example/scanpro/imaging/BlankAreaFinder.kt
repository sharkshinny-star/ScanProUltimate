package com.example.scanpro.imaging

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Finds where new text can go on a page without covering anything (S3): the largest blank area, worked out on a
 * grid over the page. A grid cell counts as used when any known box touches it (OCR words, mark-up already on the
 * page) or when the page image has ink in it; used cells are widened by a cell for breathing room. The text box is
 * then fitted (shrunk if it must, never stretched) into the free rectangle where it can be largest, and centred there.
 *
 * Every rectangle tried is made of free cells only, so the box returned never overlaps a box or an inked cell.
 * Pure arithmetic, so it is tested on made-up pages without a screen.
 */
internal object BlankAreaFinder {
    const val GRID = 64

    /** A rectangle as shares of the page (0..1), left/top inclusive. */
    data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        fun overlaps(other: Area): Boolean = left < other.right && other.left < right && top < other.bottom && other.top < bottom
    }

    /** Luminance 0..255 of ARGB [pixels]. */
    fun luma(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
        val c = pixels[i]
        (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
    }

    /**
     * Which grid cells ([cols] x [rows], row by row) hold ink on a [width] x [height] page image given as [luma].
     * Ink is anything clearly darker than the paper (the page's bright 90th percentile); a lone dark pixel is
     * scanner dust and ignored.
     */
    fun inkCells(luma: IntArray, width: Int, height: Int, cols: Int = GRID, rows: Int = GRID): BooleanArray {
        val cells = BooleanArray(cols * rows)
        if (width <= 0 || height <= 0 || luma.size < width * height) return cells
        val histogram = IntArray(256)
        for (i in 0 until width * height) histogram[luma[i].coerceIn(0, 255)]++
        var seen = 0
        var paper = 255
        val target = (width * height) * 0.10
        for (v in 255 downTo 0) {
            seen += histogram[v]
            if (seen >= target) { paper = v; break }
        }
        val threshold = paper * 0.72f
        val ink = BooleanArray(width * height) { luma[it] < threshold }
        for (y in 0 until height) for (x in 0 until width) {
            if (!ink[y * width + x]) continue
            var neighbour = false
            loop@ for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until width && ny in 0 until height && ink[ny * width + nx]) { neighbour = true; break@loop }
            }
            if (neighbour) cells[(y * rows / height) * cols + (x * cols / width)] = true
        }
        return cells
    }

    /**
     * Where a [targetW] x [targetH] box (shares of the page) goes: inside the largest free area, away from [occupied]
     * boxes and [ink] cells (from [inkCells], same grid). Null when the page has no free cell at all.
     */
    fun find(
        occupied: List<Area>,
        ink: BooleanArray? = null,
        targetW: Float,
        targetH: Float,
        cols: Int = GRID,
        rows: Int = GRID,
        padCells: Int = 1
    ): Area? {
        val used = BooleanArray(cols * rows)
        ink?.let { cells -> for (i in 0 until min(cells.size, used.size)) if (cells[i]) used[i] = true }
        for (box in occupied) {
            val c0 = floor(box.left * cols).toInt().coerceIn(0, cols - 1)
            val c1 = (ceil(box.right * cols).toInt() - 1).coerceIn(0, cols - 1)
            val r0 = floor(box.top * rows).toInt().coerceIn(0, rows - 1)
            val r1 = (ceil(box.bottom * rows).toInt() - 1).coerceIn(0, rows - 1)
            if (box.right <= 0f || box.bottom <= 0f || box.left >= 1f || box.top >= 1f) continue
            for (r in r0..r1) for (c in c0..maxOf(c0, c1)) used[r * cols + c] = true
        }
        val padded = if (padCells <= 0) used else BooleanArray(cols * rows) { i ->
            val r = i / cols
            val c = i % cols
            var hit = false
            for (dr in -padCells..padCells) {
                for (dc in -padCells..padCells) {
                    val rr = r + dr
                    val cc = c + dc
                    if (rr in 0 until rows && cc in 0 until cols && used[rr * cols + cc]) { hit = true; break }
                }
                if (hit) break
            }
            hit
        }
        // Height of free cells ending at each row, per column; every (bottom row, column span) is a candidate.
        val heights = IntArray(cols)
        var best: Area? = null
        var bestFitted = -1f
        var bestRaw = -1f
        val tw = targetW.coerceAtLeast(1e-4f)
        val th = targetH.coerceAtLeast(1e-4f)
        for (r in 0 until rows) {
            for (c in 0 until cols) heights[c] = if (padded[r * cols + c]) 0 else heights[c] + 1
            for (c0 in 0 until cols) {
                var minH = Int.MAX_VALUE
                for (c1 in c0 until cols) {
                    minH = min(minH, heights[c1])
                    if (minH == 0) break
                    val w = (c1 - c0 + 1).toFloat() / cols
                    val h = minH.toFloat() / rows
                    val scale = min(1f, min(w / tw, h / th))
                    val fitted = tw * th * scale * scale
                    val raw = w * h
                    if (fitted > bestFitted + 1e-7f || (fitted > bestFitted - 1e-7f && raw > bestRaw)) {
                        bestFitted = fitted
                        bestRaw = raw
                        best = Area(c0.toFloat() / cols, (r - minH + 1).toFloat() / rows, (c1 + 1).toFloat() / cols, (r + 1).toFloat() / rows)
                    }
                }
            }
        }
        val free = best ?: return null
        val scale = min(1f, min(free.width / tw, free.height / th))
        val w = tw * scale
        val h = th * scale
        val left = free.left + (free.width - w) / 2f
        val top = free.top + (free.height - h) / 2f
        return Area(left, top, left + w, top + h)
    }
}
