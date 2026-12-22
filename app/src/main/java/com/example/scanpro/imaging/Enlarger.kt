package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.min
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * A picture made 2 or 4 times bigger with its edges kept crisp (owner's request, 2026-12-22): Lanczos, then the text
 * sharpening, whose result is held between the tones around each pixel, so an edge gets steeper without a halo.
 *
 * Decision: no AI model. The free ones small enough to ship were trained on pictures licensed for research only, and they
 * invent letters and faces, which a document app must not do. This adds nothing to the app's size and only ever shows
 * what the picture holds.
 */
object Enlarger {
    private const val STRIP = 256
    /** Source rows read beyond each strip, so strips join without a seam (Lanczos reaches 4, the sharpening about 2). */
    private const val OVERLAP = 12

    /** Whether [width] x [height] made [scale] times bigger still fits what the phone is asked to hold. */
    fun fits(width: Int, height: Int, scale: Int): Boolean =
        width.toLong() * height * scale * scale <= ImageToolsEngine.MAX_RESIZE_PIXELS

    /** A new, bigger bitmap; [source] is left as it is. In strips, so only the result itself is large. */
    fun enlarge(source: Bitmap, scale: Int, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Bitmap {
        val w = source.width; val h = source.height
        // See-through edges have no colour of their own to sharpen: those are only smoothed.
        if (source.hasAlpha()) return Bitmap.createScaledBitmap(source, w * scale, h * scale, true)
        val out = Bitmap.createBitmap(w * scale, h * scale, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        try {
            var from = 0
            while (from < h) {
                val to = min(h, from + STRIP)
                val a = (from - OVERLAP).coerceAtLeast(0); val b = min(h, to + OVERLAP)
                val rows = Bitmap.createBitmap(source, 0, a, w, b - a)
                val rgba = Mat(); val rgb = Mat()
                try {
                    Utils.bitmapToMat(rows, rgba)
                    Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                    val big = MatFilters.enlarge(rgb, scale)
                    val keep = big.rowRange((from - a) * scale, (to - a) * scale)
                    val piece = Bitmap.createBitmap(keep.cols(), keep.rows(), Bitmap.Config.ARGB_8888)
                    Utils.matToBitmap(keep, piece)
                    canvas.drawBitmap(piece, 0f, (from * scale).toFloat(), null)
                    piece.recycle(); keep.release(); big.release()
                } finally {
                    rgba.release(); rgb.release()
                    if (rows !== source) rows.recycle()
                }
                from = to
                onProgress(from, h)
            }
        } catch (error: Throwable) {
            out.recycle()
            throw error
        }
        out.setHasAlpha(false)
        return out
    }
}
