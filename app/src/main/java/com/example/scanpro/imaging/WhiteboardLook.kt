package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import java.util.Locale

/**
 * F530: does a cropped page look like a whiteboard? Used to start a Document-mode page on the Whiteboard filter, now that
 * Whiteboard is no longer a camera mode (F513). Kept cautious: a paper page wrongly given the Whiteboard look is worse
 * than a whiteboard left on Auto (one tap in the review strip), so every sign must agree:
 * - **wide**: wider than tall by [MIN_ASPECT] (boards are landscape; pages are mostly portrait);
 * - **a pale, neutral surface**: most of it light and grey-white once the light's slope is taken out;
 * - **few marks**: marks cover [MIN_INK]..[MAX_INK] of it (a printed page is denser, a blank wall has none);
 * - **marker strokes**: thick for the board's size ([MIN_STROKE] of its width), or mostly coloured (blue, red, green),
 *   where print is thin and black.
 * Measured on a copy about [WORK_WIDTH] px wide. Pure OpenCV on an RGB [Mat], so it runs in JVM unit tests and the bench.
 */
object WhiteboardLook {
    class Measure(val aspect: Double, val surface: Double, val ink: Double, val stroke: Double, val colourShare: Double, val letter: Double) {
        val isWhiteboard: Boolean
            get() = aspect >= MIN_ASPECT && surface >= MIN_SURFACE && ink in MIN_INK..MAX_INK &&
                letter >= MIN_LETTER && (stroke >= MIN_STROKE || colourShare >= MIN_COLOUR_SHARE)

        override fun toString() =
            "aspect %.2f surface %.2f ink %.4f stroke %.5f colour %.2f letter %.4f".format(Locale.ROOT, aspect, surface, ink, stroke, colourShare, letter)
    }

    const val MIN_ASPECT = 1.25
    const val MIN_SURFACE = 0.70
    const val MIN_INK = 0.004
    const val MAX_INK = 0.10
    const val MIN_STROKE = 0.0030
    const val MIN_COLOUR_SHARE = 0.35
    const val MIN_LETTER = 0.035
    private const val WORK_WIDTH = 1200.0

    fun isWhiteboard(rgb: Mat): Boolean = measure(rgb)?.isWhiteboard ?: false

    /** The signs for an RGB page [rgb] (8-bit, 3 channels), or null for an empty or unusable picture. */
    fun measure(rgb: Mat): Measure? {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U || rgb.rows() < 16 || rgb.cols() < 16) return null
        val aspect = rgb.cols().toDouble() / rgb.rows()
        val scale = WORK_WIDTH / max(rgb.cols(), rgb.rows())
        val small = Mat()
        val gray = Mat(); val back = Mat(); val diff = Mat(); val marks = Mat(); val hsv = Mat(); val sat = Mat()
        val coloured = Mat(); val pale = Mat(); val eroded = Mat(); val edges = Mat(); val tmp = Mat()
        try {
            if (scale < 1.0) Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA) else rgb.copyTo(small)
            val total = small.total().toDouble()
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
            // The surface without its marks: a wide closing (strokes are thin against it), then smoothed.
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(31.0, 31.0))
            Imgproc.morphologyEx(gray, back, Imgproc.MORPH_CLOSE, k)
            Imgproc.blur(back, back, Size(31.0, 31.0))
            Core.subtract(back, gray, diff)
            Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)
            Core.extractChannel(hsv, sat, 1)
            // Marks: clearly darker than the surface round them, or a clear colour that is a little darker.
            Imgproc.threshold(diff, marks, 28.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.threshold(sat, coloured, 90.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.threshold(diff, tmp, 10.0, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_and(coloured, tmp, coloured)
            Core.bitwise_or(marks, coloured, marks)
            val markCount = Core.countNonZero(marks).toDouble()
            val ink = markCount / total
            // The surface: light (the surface level at least 150) and nearly grey.
            Imgproc.threshold(back, pale, 150.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.threshold(sat, tmp, 45.0, 255.0, Imgproc.THRESH_BINARY_INV)
            Core.bitwise_and(pale, tmp, pale)
            val surface = Core.countNonZero(pale) / total
            // Stroke thickness: twice the marks' area over their outline length, as a share of the width.
            Imgproc.erode(marks, eroded, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
            Core.subtract(marks, eroded, edges)
            val edgeCount = Core.countNonZero(edges).toDouble()
            val stroke = if (edgeCount < 1.0) 0.0 else 2.0 * markCount / edgeCount / small.cols()
            val colourShare = if (markCount < 1.0) 0.0 else Core.countNonZero(coloured) / markCount
            val letter = medianMarkHeight(marks) / small.rows()
            return Measure(aspect, surface, ink, stroke, colourShare, letter)
        } finally {
            listOf(small, gray, back, diff, marks, hsv, sat, coloured, pale, eroded, edges, tmp).forEach(Mat::release)
        }
    }

    /**
     * The middle height, in pixels, of the separate marks in [marks] (ignoring specks under [MIN_MARK_PIXELS]). Print
     * is many small letters, about a hundredth of the page's height; writing on a board is a few large ones.
     */
    private fun medianMarkHeight(marks: Mat): Double {
        val labels = Mat(); val stats = Mat(); val centroids = Mat()
        try {
            val n = Imgproc.connectedComponentsWithStats(marks, labels, stats, centroids, 8, CvType.CV_32S)
            val heights = ArrayList<Int>(n)
            for (i in 1 until n) {
                if (stats.get(i, Imgproc.CC_STAT_AREA)[0] >= MIN_MARK_PIXELS) heights += stats.get(i, Imgproc.CC_STAT_HEIGHT)[0].toInt()
            }
            if (heights.isEmpty()) return 0.0
            heights.sort()
            return heights[heights.size / 2].toDouble()
        } finally {
            labels.release(); stats.release(); centroids.release()
        }
    }

    private const val MIN_MARK_PIXELS = 6.0
}
