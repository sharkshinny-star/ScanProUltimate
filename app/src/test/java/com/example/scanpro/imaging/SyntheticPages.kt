package com.example.scanpro.imaging

import android.graphics.Bitmap
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pages drawn in plain luminance values (0 black .. 255 white) for the Straighten pages (N9) and Fill scanned forms
 * (N8) tests: lines of text-like marks, tilted by a known angle, and forms with lines and boxes. Deterministic (fixed
 * seeds), and needing no renderer, since PdfRenderer does not run under Robolectric.
 */
internal object SyntheticPages {
    const val WHITE = 255

    class Page(val width: Int, val height: Int, val luma: IntArray = IntArray(width * height) { WHITE }) {
        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, value: Int = 0) {
            for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(height)) for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(width)) luma[y * width + x] = value
        }

        /** A box outline [t] pixels thick. */
        fun frame(x0: Int, y0: Int, x1: Int, y1: Int, t: Int = 2) {
            fill(x0, y0, x1, y0 + t); fill(x0, y1 - t, x1, y1); fill(x0, y0, x0 + t, y1); fill(x1 - t, y0, x1, y1)
        }

        /** A run of word-like marks along the baseline [base] from [x0] to [x1]: letters of x-height, some ascenders and descenders. */
        fun words(x0: Int, x1: Int, base: Int, xHeight: Int, rnd: Random) {
            var x = x0
            while (x < x1) {
                val word = rnd.nextInt(3, 9)
                repeat(word) {
                    if (x >= x1) return@repeat
                    val w = rnd.nextInt(xHeight / 3, xHeight * 2 / 3 + 1)
                    val stroke = (xHeight / 6).coerceAtLeast(1)
                    val tall = rnd.nextInt(5) == 0
                    val low = rnd.nextInt(8) == 0
                    val top = base - if (tall) xHeight * 3 / 2 else xHeight
                    // A letter: two stems and a top and bottom bar, like an o or an n.
                    fill(x, top, x + stroke, base + if (low) xHeight / 2 else 0)
                    fill(x + w - stroke, base - xHeight, x + w, base)
                    fill(x, base - xHeight, x + w, base - xHeight + stroke)
                    fill(x, base - stroke, x + w, base)
                    x += w + stroke + 1
                }
                x += xHeight
            }
        }

        fun bitmap(): Bitmap {
            val colours = IntArray(luma.size) { val l = luma[it]; (0xFF shl 24) or (l shl 16) or (l shl 8) or l }
            return Bitmap.createBitmap(colours, width, height, Bitmap.Config.ARGB_8888)
        }

        /** This page turned by [degrees] about its centre (positive turns clockwise as seen), paper filling the corners. */
        fun rotated(degrees: Double): Page {
            val out = Page(width, height)
            val r = Math.toRadians(-degrees)
            val c = cos(r)
            val s = sin(r)
            val cx = width / 2.0
            val cy = height / 2.0
            for (y in 0 until height) for (x in 0 until width) {
                val dx = x - cx
                val dy = y - cy
                val sx = (cx + dx * c - dy * s).roundToInt()
                val sy = (cy + dx * s + dy * c).roundToInt()
                out.luma[y * width + x] = if (sx in 0 until width && sy in 0 until height) luma[sy * width + sx] else WHITE
            }
            return out
        }
    }

    /** A page of body text: 26 lines of word-like marks, with a few short lines like paragraph ends. */
    fun textPage(width: Int = 1000, height: Int = 1414, seed: Int = 7): Page {
        val page = Page(width, height)
        val rnd = Random(seed)
        val left = width / 9
        val right = width - width / 9
        var base = height / 9
        var line = 0
        while (base < height - height / 9) {
            val end = if (line % 7 == 6) left + (right - left) * 2 / 5 else right
            page.words(left, end, base, 12, rnd)
            base += 40
            line++
        }
        return page
    }
}
