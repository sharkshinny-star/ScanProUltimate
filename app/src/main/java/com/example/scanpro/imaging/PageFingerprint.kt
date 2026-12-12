package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.sqrt

/**
 * R153 (review screen): a small grey fingerprint of a page and a similarity between two of them, used to warn that a page
 * just scanned looks like an earlier one. The 64-bit hash of [DuplicatePages] is too coarse here: pages of text or two
 * copies of one printed form hash within a few bits of each other, and a copy re-framed by a few pixels already differs
 * by as many bits. This keeps a 16 x 20 grid of average grey levels (320 values) and compares two grids by correlation
 * (Pearson), trying a shift of one cell each way so a re-framed copy still lines up. Brightness and contrast changes
 * do not matter to a correlation. Pure and offline; nothing is stored beyond the grid.
 */
class PageFingerprint private constructor(private val cells: FloatArray) {

    /** Correlation (about -1..1) with [other] at the best shift; 0 for a plain page, which has nothing to compare. */
    fun similarity(other: PageFingerprint): Float {
        var best = -1f
        for (dy in -1..1) for (dx in -1..1) best = maxOf(best, correlation(cells, other.cells, dx, dy))
        return best
    }

    companion object {
        const val GRID_W = 16
        const val GRID_H = 20

        /**
         * Similarity at or above which two pages count as the same page. Chosen from `PageFingerprintTest` (synthetic
         * pages): copies re-framed by up to about 0.5% and dimmed score 0.97 to 1.0; different text pages score at most
         * 0.85 and one printed form filled in differently at most 0.95. Conservative on purpose: a bigger re-frame is
         * missed rather than two different pages of one form being called the same.
         */
        const val SAME_PAGE = 0.97f

        fun of(bitmap: Bitmap): PageFingerprint {
            var work = bitmap
            while (work.width >= 4 * GRID_W && work.height >= 4 * GRID_H) {
                val next = Bitmap.createScaledBitmap(work, work.width / 2, work.height / 2, true)
                if (work !== bitmap) work.recycle()
                work = next
            }
            val w = work.width; val h = work.height
            val pixels = IntArray(w * h)
            work.getPixels(pixels, 0, w, 0, 0, w, h)
            if (work !== bitmap) work.recycle()
            val grid = FloatArray(GRID_W * GRID_H)
            for (cy in 0 until GRID_H) for (cx in 0 until GRID_W) {
                val x0 = cx * w / GRID_W; val x1 = maxOf(x0 + 1, (cx + 1) * w / GRID_W)
                val y0 = cy * h / GRID_H; val y1 = maxOf(y0 + 1, (cy + 1) * h / GRID_H)
                var sum = 0L; var n = 0
                for (y in y0 until minOf(y1, h)) for (x in x0 until minOf(x1, w)) {
                    val p = pixels[y * w + x]
                    sum += ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000; n++
                }
                grid[cy * GRID_W + cx] = if (n == 0) 0f else sum.toFloat() / n
            }
            return PageFingerprint(grid)
        }

        /** The fingerprint of an image file, decoded at a small size; null when unreadable. */
        fun ofFile(path: String): PageFingerprint? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 4 * GRID_W && bounds.outHeight / (sample * 2) >= 4 * GRID_H) sample *= 2
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            try { of(bmp) } finally { bmp.recycle() }
        }.getOrNull()

        /**
         * The 0-based position of the earlier page that page [index] looks like (the most similar one at or above
         * [threshold]), or null.
         */
        fun earlierMatch(prints: List<PageFingerprint?>, index: Int, threshold: Float = SAME_PAGE): Int? {
            val a = prints.getOrNull(index) ?: return null
            var best: Int? = null
            var bestScore = threshold
            for (j in 0 until index) {
                val s = prints[j]?.let { a.similarity(it) } ?: continue
                if (s >= bestScore) { best = j; bestScore = s }
            }
            return best
        }

        private fun correlation(a: FloatArray, b: FloatArray, dx: Int, dy: Int): Float {
            val xs = maxOf(0, -dx) until minOf(GRID_W, GRID_W - dx)
            val ys = maxOf(0, -dy) until minOf(GRID_H, GRID_H - dy)
            var n = 0; var sa = 0.0; var sb = 0.0
            for (y in ys) for (x in xs) { sa += a[y * GRID_W + x]; sb += b[(y + dy) * GRID_W + x + dx]; n++ }
            val ma = sa / n; val mb = sb / n
            var cov = 0.0; var va = 0.0; var vb = 0.0
            for (y in ys) for (x in xs) {
                val da = a[y * GRID_W + x] - ma; val db = b[(y + dy) * GRID_W + x + dx] - mb
                cov += da * db; va += da * da; vb += db * db
            }
            if (va < 1.0 || vb < 1.0) return 0f // a plain page: nothing to compare
            return (cov / sqrt(va * vb)).toFloat()
        }
    }
}
