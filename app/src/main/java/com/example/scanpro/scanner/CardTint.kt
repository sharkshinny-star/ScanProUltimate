package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/**
 * Finds a card by its colour (F1008): a cream card on white paper has hardly an edge, but its tint differs from the paper's, and a
 * shadow does not change a tint. What lies along the picture's border is taken as the desk. Says nothing rather than guessing.
 */
internal object CardTint {
    private const val LONG_SIDE = 512.0
    /** How much a tint difference is stretched, and the least stretched difference from the desk that counts. */
    private const val STRETCH = 8.0
    private const val LEAST = 12.0
    private const val MIN_SHARE = 0.3
    private const val MIN_SOLID = 0.85

    /** Four corners in [rgba]'s pixels, or null. */
    fun find(rgba: Mat): List<Point>? {
        val scale = LONG_SIDE / max(rgba.cols(), rgba.rows())
        val mats = ArrayList<Mat>()
        fun mat() = Mat().also { mats += it }
        fun box(n: Double) = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(n, n)).also { mats += it }
        try {
            val small = mat()
            Imgproc.resize(rgba, small, Size(rgba.cols() * scale, rgba.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
            val rgb = mat(); val ycc = mat()
            Imgproc.cvtColor(small, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, ycc, Imgproc.COLOR_RGB2YCrCb)
            val w = ycc.cols(); val h = ycc.rows()
            val bytes = ByteArray(w * h * 3).also { ycc.get(0, 0, it) }
            val cr = FloatArray(w * h); val cb = FloatArray(w * h)
            for (i in cr.indices) {
                val light = (bytes[3 * i].toInt() and 255) + 1f
                cr[i] = ((bytes[3 * i + 1].toInt() and 255) - 128) / light * 128f
                cb[i] = ((bytes[3 * i + 2].toInt() and 255) - 128) / light * 128f
            }
            val rim = (0.05 * min(w, h)).toInt().coerceAtLeast(2)
            val desk = (0 until w * h).filter { i -> val x = i % w; val y = i / w; x < rim || y < rim || x >= w - rim || y >= h - rim }.toIntArray()
            val deskCr = share(desk, 0.5) { cr[it] }; val deskCb = share(desk, 0.5) { cb[it] }
            val away = ByteArray(w * h) { i -> (kotlin.math.hypot(cr[i] - deskCr, cb[i] - deskCb) * STRETCH).coerceIn(0.0, 255.0).toInt().toByte() }
            val map = Mat(h, w, CvType.CV_8U).also { mats += it; it.put(0, 0, away) }
            Imgproc.medianBlur(map, map, 5)
            map.get(0, 0, away)
            val mask = mat()
            val split = Imgproc.threshold(map, mask, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            val limit = maxOf(LEAST, share(desk, 0.9) { (away[it].toInt() and 255).toFloat() } + 6.0, min(split * 0.5, 60.0))
            Core.compare(map, Scalar(limit), mask, Core.CMP_GT)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, box(15.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, box(9.0))
            return corners(mask, w.toDouble() * h)?.map { Point(it.x / scale, it.y / scale) }
        } finally { mats.forEach(Mat::release) }
    }

    private inline fun share(at: IntArray, part: Double, value: (Int) -> Float): Float =
        FloatArray(at.size) { value(at[it]) }.also { it.sort() }.let { it[((it.size - 1) * part).toInt()] }

    private fun corners(mask: Mat, frame: Double): List<Point>? {
        val contours = ArrayList<MatOfPoint>()
        val order = Mat(); val hull = MatOfInt()
        try {
            Imgproc.findContours(mask, contours, order, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val outline = contours.maxByOrNull { Imgproc.contourArea(it) } ?: return null
            val points = outline.toArray()
            Imgproc.convexHull(outline, hull)
            val around = MatOfPoint2f(*hull.toArray().map { points[it] }.toTypedArray())
            try {
                val area = Imgproc.contourArea(around)
                if (area < MIN_SHARE * frame || Imgproc.contourArea(outline) < MIN_SOLID * area) return null
                val length = Imgproc.arcLength(around, true)
                var share = 0.01
                while (share < 0.12) {
                    val rough = MatOfPoint2f()
                    Imgproc.approxPolyDP(around, rough, share * length, true)
                    val cut = Imgproc.contourArea(rough); val found = rough.toList(); rough.release()
                    if (found.size == 4 && cut > 0.9 * area) return found
                    if (found.size <= 4) break
                    share += 0.005
                }
                // Well-rounded corners: the rectangle round it.
                val sides = arrayOfNulls<Point>(4)
                Imgproc.minAreaRect(around).points(sides)
                return sides.filterNotNull()
            } finally { around.release() }
        } finally { contours.forEach(Mat::release); order.release(); hull.release() }
    }
}
