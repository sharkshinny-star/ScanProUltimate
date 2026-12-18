package com.example.scanpro.imaging

/**
 * Turns a photo of a signature on paper into ink on a transparent background, offline and in plain Kotlin (no OpenCV,
 * so unit tests run anywhere). The paper level is a local mean of the brightness over a wide window (an integral
 * image), so a shadow across one side of the sheet does not turn into ink. A pixel is ink in proportion to how much
 * darker it is than the paper around it.
 */
object SignatureBackground {
    /** Result: ARGB pixels cropped to the ink, with [width] x [height]; null from [remove] when the photo holds no ink. */
    class Result(val pixels: IntArray, val width: Int, val height: Int)

    /** Ink must be at least this share darker than the paper before it starts to show. */
    private const val INK_START = 0.12f

    /** Darker than this share and the pixel is fully opaque. */
    private const val INK_FULL = 0.45f

    fun remove(pixels: IntArray, width: Int, height: Int): Result? {
        if (width < 1 || height < 1 || pixels.size < width * height) return null
        val lum = IntArray(width * height) {
            val p = pixels[it]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        val paper = localMean(lum, width, height, (maxOf(width, height) / 8).coerceAtLeast(8))
        val out = IntArray(width * height)
        var minX = width; var minY = height; var maxX = -1; var maxY = -1
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val bg = paper[i].coerceAtLeast(1)
            val darker = (bg - lum[i]).toFloat() / bg
            val alpha = ((darker - INK_START) / (INK_FULL - INK_START)).coerceIn(0f, 1f)
            if (alpha > 0.02f) {
                val a = (alpha * 255f + 0.5f).toInt()
                out[i] = (a shl 24) or (pixels[i] and 0xFFFFFF)
                if (alpha > 0.3f) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val margin = 4
        val left = (minX - margin).coerceAtLeast(0); val top = (minY - margin).coerceAtLeast(0)
        val right = (maxX + margin).coerceAtMost(width - 1); val bottom = (maxY + margin).coerceAtMost(height - 1)
        val w = right - left + 1; val h = bottom - top + 1
        val cropped = IntArray(w * h) { out[(top + it / w) * width + left + it % w] }
        return Result(cropped, w, h)
    }

    /** Mean of [values] in a square window of half-size [radius] around every pixel. */
    private fun localMean(values: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val sums = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += values[y * w + x]
                sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
            }
        }
        return IntArray(w * h) {
            val x = it % w; val y = it / w
            val x0 = (x - radius).coerceAtLeast(0); val x1 = (x + radius + 1).coerceAtMost(w)
            val y0 = (y - radius).coerceAtLeast(0); val y1 = (y + radius + 1).coerceAtMost(h)
            val total = sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] - sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0]
            (total / ((x1 - x0) * (y1 - y0))).toInt()
        }
    }
}
