package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * R153: finds pages of one document that look the same (a page scanned twice) so the screen can warn. It only reports;
 * nothing is ever removed. A 64-bit difference hash of a small grey copy: robust to brightness, small shifts and
 * JPEG noise, cheap enough to run on every page in the background.
 */
object DuplicatePages {
    /** Bits that may differ (of 64) for two pages to count as the same. */
    const val MAX_DISTANCE = 4

    fun hash(bitmap: Bitmap): Long {
        // Halve while far larger than the 9 x 8 grid, so each cell averages many pixels (a plain one-step shrink samples
        // only a few and sees a text page as white).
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
        val cells = IntArray(GRID_W * GRID_H)
        for (cy in 0 until GRID_H) for (cx in 0 until GRID_W) {
            val x0 = cx * w / GRID_W; val x1 = maxOf(x0 + 1, (cx + 1) * w / GRID_W)
            val y0 = cy * h / GRID_H; val y1 = maxOf(y0 + 1, (cy + 1) * h / GRID_H)
            var sum = 0L; var n = 0
            for (y in y0 until minOf(y1, h)) for (x in x0 until minOf(x1, w)) { sum += luma(pixels[y * w + x]); n++ }
            cells[cy * GRID_W + cx] = if (n == 0) 0 else (sum / n).toInt()
        }
        var bits = 0L
        for (y in 0 until GRID_H) for (x in 0 until GRID_W - 1) {
            bits = (bits shl 1) or (if (cells[y * GRID_W + x] < cells[y * GRID_W + x + 1]) 1L else 0L)
        }
        return bits
    }

    private const val GRID_W = 9
    private const val GRID_H = 8

    private fun luma(p: Int): Int = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** A hash for the image file, decoded at a small size; null when unreadable. */
    fun hashFile(path: String): Long? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 64 && bounds.outHeight / (sample * 2) >= 64) sample *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        try { hash(bmp) } finally { bmp.recycle() }
    }.getOrNull()

    /** Hashes of files already read, by path, length and modification time, so an edited page is read afresh. */
    private val remembered = LruCache<String, Long>(1_000)

    /**
     * The hash of each of [paths], in order. Runs on the low-priority tools pool, since nobody waits on the duplicate
     * notice; stops between pages when cancelled; reads each unchanged file only once. An unreadable file gives null and
     * is tried again next time. [hashOne] is replaced only by tests.
     */
    suspend fun hashAll(paths: List<String>, hashOne: (String) -> Long? = ::hashFile): List<Long?> =
        withContext(BackgroundWork.tools) {
            paths.map { path ->
                ensureActive()
                val file = File(path)
                val key = "$path|${file.length()}|${file.lastModified()}"
                remembered.get(key) ?: hashOne(path)?.also { remembered.put(key, it) }
            }
        }

    /**
     * Groups of 1-based page numbers that match each other, in page order; a page is in at most one group.
     * Blank hashes (all pages of a plain colour hash alike) are the caller's to keep: two blank pages are reported.
     */
    fun groups(hashes: List<Long?>, maxDistance: Int = MAX_DISTANCE): List<List<Int>> {
        val taken = BooleanArray(hashes.size)
        val result = mutableListOf<List<Int>>()
        for (i in hashes.indices) {
            val a = hashes[i] ?: continue
            if (taken[i]) continue
            val group = mutableListOf(i + 1)
            for (j in i + 1 until hashes.size) {
                val b = hashes[j] ?: continue
                if (!taken[j] && distance(a, b) <= maxDistance) { group += j + 1; taken[j] = true }
            }
            if (group.size > 1) { taken[i] = true; result += group }
        }
        return result
    }
}
