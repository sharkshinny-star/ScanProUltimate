package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * The page as the large even area of a photo (F1006). On patterned cloth every thread is an edge, so no outline traces the page; but
 * once the print is wiped away (dark strokes filled from the paper round them) the paper is even and the cloth is not. An open
 * book's fold is a step too, so the facing page stays apart. The step is measured against the light at that place, so a soft
 * shadow over the page does not cut it.
 */
internal object SmoothPaper {
    /** Share of its sides' length with an edge beside it that such a page must have. */
    const val MIN_SUPPORT = 0.6
    private const val LONG_SIDE = 640.0
    private const val STEP = 0.08
    private const val MIN_REGION = 0.06
    private const val MIN_PAGE = 0.10
    private const val MAX_EVEN_ROUND = 0.79
    private const val DOUBTFUL_SCORE = 0.45f
    private const val WEAK_SIDE = 0.5

    /** Whether the outline found, its sides' [supports] and [score], is worth a second look. */
    fun doubtful(supports: DoubleArray?, score: Float, border: Double): Boolean =
        supports == null || score < DOUBTFUL_SCORE || supports.any { it == border || it < WEAK_SIDE }

    /** Four corners, in [gray]'s pixels, of each large even area with straight sides. */
    fun find(gray: Mat): List<List<Point>> {
        val scale = LONG_SIDE / maxOf(gray.cols(), gray.rows())
        val mats = ArrayList<Mat>()
        fun mat() = Mat().also { mats += it }
        fun box(n: Double) = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(n, n)).also { mats += it }
        try {
            val small = mat()
            Imgproc.resize(gray, small, Size(gray.cols() * scale, gray.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.morphologyEx(small, small, Imgproc.MORPH_CLOSE, box(7.0))
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
            val high = mat(); val low = mat()
            Imgproc.dilate(small, high, box(5.0)); Imgproc.erode(small, low, box(5.0))
            // (high - low) / (high + 8) < STEP, without dividing: (1 - STEP) x high - low < 8 x STEP.
            val step = mat()
            Core.addWeighted(high, 1 - STEP, low, -1.0, 0.0, step, CvType.CV_32F)
            val even = mat()
            Core.compare(step, Scalar(8 * STEP), even, Core.CMP_LT)
            Imgproc.erode(even, even, box(3.0))
            val labels = mat(); val stats = mat(); val centres = mat()
            val count = Imgproc.connectedComponentsWithStats(even, labels, stats, centres, 4)
            val frame = small.cols().toDouble() * small.rows()
            val out = ArrayList<List<Point>>()
            for (k in 1 until count) {
                if (stats.get(k, Imgproc.CC_STAT_AREA)[0] < MIN_REGION * frame) continue
                val region = mat()
                Core.compare(labels, Scalar(k.toDouble()), region, Core.CMP_EQ)
                Imgproc.dilate(region, region, box(7.0))
                corners(region, frame)?.takeIf { busyRound(it, even) }?.let { page -> out += page.map { Point(it.x / scale, it.y / scale) } }
            }
            return out
        } finally { mats.forEach(Mat::release) }
    }

    /**
     * Whether what lies round [page] is mostly uneven, as cloth and carpet are. A page with a shadow lying over one corner has more
     * even paper (the shaded part) or an even desk beside its lit part, which is then not the whole page.
     */
    private fun busyRound(page: List<Point>, even: Mat): Boolean {
        val inner = Mat.zeros(even.size(), CvType.CV_8U); val outer = Mat()
        val shape = MatOfPoint(*page.toTypedArray())
        val near = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(13.0, 13.0))
        val far = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(81.0, 81.0))
        val grown = Mat()
        try {
            Imgproc.fillConvexPoly(inner, shape, Scalar(255.0))
            Imgproc.dilate(inner, outer, far); Imgproc.dilate(inner, grown, near)
            Core.subtract(outer, grown, outer)
            val ring = Core.countNonZero(outer)
            Core.bitwise_and(outer, even, outer)
            return ring > 0 && Core.countNonZero(outer) < MAX_EVEN_ROUND * ring
        } finally { listOf(inner, outer, shape, near, far, grown).forEach(Mat::release) }
    }

    private fun corners(region: Mat, frame: Double): List<Point>? {
        val contours = ArrayList<MatOfPoint>()
        val order = Mat()
        try {
            Imgproc.findContours(region, contours, order, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val outline = contours.maxByOrNull { Imgproc.contourArea(it) } ?: return null
            val hull = org.opencv.core.MatOfInt()
            val points = outline.toArray()
            Imgproc.convexHull(outline, hull)
            val around = MatOfPoint2f(*hull.toArray().map { points[it] }.toTypedArray())
            hull.release()
            try {
                if (Imgproc.contourArea(around) < MIN_PAGE * frame) return null
                val length = Imgproc.arcLength(around, true)
                var share = 0.01
                while (share < 0.12) {
                    val rough = MatOfPoint2f()
                    Imgproc.approxPolyDP(around, rough, share * length, true)
                    val found = rough.toList(); rough.release()
                    if (found.size == 4) return found
                    share += 0.005
                }
                return null
            } finally { around.release() }
        } finally { contours.forEach(Mat::release); order.release() }
    }
}
