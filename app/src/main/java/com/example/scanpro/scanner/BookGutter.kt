package com.example.scanpro.scanner

import android.graphics.Bitmap
import com.example.scanpro.imaging.BookSpread
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.CropQuad
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Book mode's two-page split at the spine (audit S6). The camera used to cut a straightened spread at exactly half its
 * width, so a book held off centre lost a strip of one page to the other. This looks for the gutter: the darkest
 * vertical band within [SEARCH_HALF_WIDTH] of the centre, from the column means of a small grey copy of the spread.
 *
 * "Clear" valley: the band must be at least [MIN_DEPTH] (10 %) darker than the paper on both sides of it (the brightest
 * smoothed column within [SHOULDER_REACH] of the spread's width, on each side), and darker than its own sides in at
 * least three of four horizontal strips, because a spine shadow runs the full height while a picture or a heading does
 * not. A column of printed text is only a few per cent darker than a margin, and a text block wider than the reach has
 * no bright paper on one side, so it does not count. Anything less clear keeps the old cut at 0.5. The thresholds are
 * not tuned on real spreads yet (needs a phone and real books).
 */
internal object BookGutter {
    /** How far from the centre the gutter is looked for, as a share of the spread's width (0.40 to 0.60). */
    const val SEARCH_HALF_WIDTH = 0.10f

    /** How far each side the paper brightness is taken from, as a share of the spread's width. */
    const val SHOULDER_REACH = 0.15f

    /** How much darker than the paper on both sides the gutter must be, as a share of the paper's brightness. */
    const val MIN_DEPTH = 0.10f

    /** The width of the grey copy the columns are measured on. */
    const val SAMPLE_WIDTH = 240

    private const val STRIPS = 4
    private const val STRIPS_NEEDED = 3

    /**
     * The split position, as a share of [width], for a [width] x [height] grey image in [grey] (row by row, any scale:
     * only ratios are used). 0.5 when there is no clear gutter near the centre.
     */
    fun fraction(grey: FloatArray, width: Int, height: Int): Float {
        if (width < 20 || height < STRIPS || grey.size < width * height) return 0.5f
        val top = height / 10
        val bottom = max(top + 1, height - height / 10)
        val radius = max(1, width / 60)
        val profile = smooth(columnMeans(grey, width, top, bottom), radius)

        val lo = (width * (0.5f - SEARCH_HALF_WIDTH)).toInt().coerceIn(1, width - 2)
        val hi = (width * (0.5f + SEARCH_HALF_WIDTH)).roundToInt().coerceIn(lo + 1, width - 2)
        var xm = lo
        for (x in lo..hi) if (profile[x] < profile[xm]) xm = x
        // The darkest point on the window's edge is a slope (a page edge, a picture), not a valley inside the window.
        if (xm == lo || xm == hi) return 0.5f

        val reach = max(2, (width * SHOULDER_REACH).roundToInt())
        val leftAt = argMax(profile, max(0, xm - reach), xm - 1)
        val rightAt = argMax(profile, xm + 1, min(width - 1, xm + reach))
        val paper = max(profile[leftAt], profile[rightAt])
        if (paper <= 1e-6f) return 0.5f
        val depth = min(profile[leftAt], profile[rightAt]) - profile[xm]
        if (depth / paper < MIN_DEPTH) return 0.5f

        // The centre of the valley floor: a wide, even shadow is cut in its middle, not at its first darkest column.
        val floor = profile[xm] + depth * 0.25f
        var a = xm
        while (a - 1 >= lo && profile[a - 1] <= floor) a--
        var b = xm
        while (b + 1 <= hi && profile[b + 1] <= floor) b++
        val centre = (a + b) / 2

        // A spine runs the full height: most horizontal strips must show the valley too.
        val stripHeight = (bottom - top) / STRIPS
        if (stripHeight >= 1) {
            var showing = 0
            for (s in 0 until STRIPS) {
                val from = top + s * stripHeight
                val strip = smooth(columnMeans(grey, width, from, from + stripHeight), radius)
                val stripPaper = max(strip[leftAt], strip[rightAt])
                val stripDepth = min(strip[leftAt], strip[rightAt]) - strip[centre]
                if (stripPaper > 1e-6f && stripDepth / stripPaper >= MIN_DEPTH / 2) showing++
            }
            if (showing < STRIPS_NEEDED) return 0.5f
        }
        return (centre + 0.5f) / width
    }

    /** The range the camera's preview line is kept in: the same window the gutter is looked for in. */
    const val PREVIEW_MIN = 0.5f - SEARCH_HALF_WIDTH
    const val PREVIEW_MAX = 0.5f + SEARCH_HALF_WIDTH

    /** How far the preview line moves towards each new cut (an exponential moving average over captured spreads). */
    const val PREVIEW_WEIGHT = 0.5f

    /**
     * Where the camera's live split line goes after a spread was cut at [measured] (follow-up of S6). The analyser does
     * not look for the gutter on its frames (that would cost a search per frame), so the line predicts the next cut from
     * the cuts made so far: the first cut is taken as it is, later ones move the line [PREVIEW_WEIGHT] of the way
     * towards them, which keeps one odd spread from making it jump. Kept within [PREVIEW_MIN]..[PREVIEW_MAX]; a missing
     * or broken value counts as the middle.
     */
    fun previewFraction(previous: Float?, measured: Float): Float {
        val now = if (measured.isFinite()) measured.coerceIn(PREVIEW_MIN, PREVIEW_MAX) else 0.5f
        val before = previous?.takeIf { it.isFinite() }?.coerceIn(PREVIEW_MIN, PREVIEW_MAX) ?: return now
        return (before + (now - before) * PREVIEW_WEIGHT).coerceIn(PREVIEW_MIN, PREVIEW_MAX)
    }

    /** [fraction] on [bitmap], measured on a copy [SAMPLE_WIDTH] px wide. */
    fun fraction(bitmap: Bitmap): Float {
        if (bitmap.width < 20 || bitmap.height < STRIPS) return 0.5f
        val w = min(SAMPLE_WIDTH, bitmap.width)
        val h = max(STRIPS, (bitmap.height.toLong() * w / bitmap.width).toInt())
        val small = if (w == bitmap.width && h == bitmap.height) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
        try {
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            val grey = FloatArray(pixels.size) {
                val p = pixels[it]
                (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000f
            }
            return fraction(grey, w, h)
        } finally {
            if (small !== bitmap) small.recycle()
        }
    }

    /**
     * [BookSpread.split] with the cut at the gutter found by [fraction] rather than at the middle: [source] is cut out
     * along [quad] once, the gutter is found on that straightened spread, and the halves are written to [leftFile] and
     * [rightFile] as upright JPEGs (same size limit and quality as [BookSpread.split]). Throws when the photo cannot be
     * read. Kept here rather than in `imaging` so the gutter logic stays with the scanner; it can move into
     * [BookSpread] later.
     */
    fun splitAtSpine(source: File, quad: CropQuad, leftFile: File, rightFile: File): Float {
        val spread = ImageProcessor.cropSourceToBitmap(source, quad, 3800, trueShape = true)
        try {
            val at = runCatching { fraction(spread) }.getOrDefault(0.5f)
            val h = BookSpread.halves(spread.width, at)
            val left = Bitmap.createBitmap(spread, h.leftStart, 0, h.leftWidth, spread.height)
            try { ImageProcessor.saveBitmapJpeg(left, leftFile, 96) } finally { if (left !== spread) left.recycle() }
            val right = Bitmap.createBitmap(spread, h.rightStart, 0, h.rightWidth, spread.height)
            try { ImageProcessor.saveBitmapJpeg(right, rightFile, 96) } finally { if (right !== spread) right.recycle() }
            return at
        } finally {
            spread.recycle()
        }
    }

    private fun columnMeans(grey: FloatArray, width: Int, fromRow: Int, toRow: Int): FloatArray {
        val out = FloatArray(width)
        val rows = max(1, toRow - fromRow)
        for (y in fromRow until toRow) {
            val base = y * width
            for (x in 0 until width) out[x] += grey[base + x]
        }
        for (x in 0 until width) out[x] /= rows
        return out
    }

    /** A box filter of half-width [radius], the edges clamped. */
    private fun smooth(values: FloatArray, radius: Int): FloatArray {
        val n = values.size
        return FloatArray(n) { x ->
            val a = max(0, x - radius)
            val b = min(n - 1, x + radius)
            var sum = 0f
            for (i in a..b) sum += values[i]
            sum / (b - a + 1)
        }
    }

    private fun argMax(values: FloatArray, from: Int, to: Int): Int {
        var best = from
        for (i in from..to) if (values[i] > values[best]) best = i
        return best
    }
}
