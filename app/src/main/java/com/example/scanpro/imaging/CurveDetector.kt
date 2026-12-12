package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * T78: how a page is bent, read from its text lines, so a curved book page or a bent receipt can be flattened without
 * the user dragging the curve handles.
 *
 * The page inside its four corners is first straightened with a plain perspective warp. On a flat page the text lines
 * are then straight; on a bent page each line sags or bulges by an amount that changes smoothly from the top of the
 * page to the bottom. That is exactly the model [CurvedPage] flattens with (each of the top and bottom edges a
 * quadratic curve through its corners, the rows between them blended linearly), so a parabola is fitted to every text
 * line, the bends are fitted as a straight function of height, and the values at the top and the bottom edge become the
 * bent midpoints ([Estimate.topBow], [Estimate.bottomBow]) in the photo.
 *
 * It says [Verdict.FLAT] when both bends are tiny, and [Verdict.UNKNOWN] when there are too few text lines or they
 * disagree (a photo, a form with boxes, clutter): the caller then leaves the page as it is. Pure OpenCV, so the desktop
 * bench (`scripts/scan-bench`, mode `t78`) runs it unchanged.
 */
object CurveDetector {
    enum class Verdict { CURVED, FLAT, UNKNOWN }

    /**
     * What was found. [topBow] and [bottomBow] are the offsets of the bent top and bottom edges' midpoints from their
     * straight chords, in photo pixels (zero unless [Verdict.CURVED]); [topBend] and [bottomBend] are the same bends as a
     * share of the page's height, and [lines] the number of text lines they rest on.
     */
    data class Estimate(
        val verdict: Verdict,
        val topBow: CurvedPage.Pt = CurvedPage.Pt(0f, 0f),
        val bottomBow: CurvedPage.Pt = CurvedPage.Pt(0f, 0f),
        val topBend: Float = 0f,
        val bottomBend: Float = 0f,
        val lines: Int = 0,
    )

    /** Width of the straightened page the lines are read on. */
    const val RECT_WIDTH = 1000

    /** Below this bend at both edges (share of the page height) the page counts as flat and is left alone. */
    const val FLAT_BEND = 0.006f

    /** Fewer text lines than this and nothing is said about the page. */
    const val MIN_LINES = 4

    /** A text line must span at least this share of the page's width to be measured. */
    private const val MIN_LINE_WIDTH = 0.22

    /**
     * The bend of the page in the 8-bit grayscale [gray], whose corners are [corners] (top left, top right, bottom
     * right, bottom left, in [gray]'s pixels).
     */
    fun detect(gray: Mat, corners: Array<CurvedPage.Pt>): Estimate {
        require(gray.type() == CvType.CV_8UC1) { "detect expects an 8-bit grayscale Mat" }
        require(corners.size == 4)
        val (width, height) = rectSize(corners) ?: return Estimate(Verdict.UNKNOWN)
        val homography = homography(corners, width, height)
        val rect = Mat()
        try {
            Imgproc.warpPerspective(gray, rect, homography, Size(width.toDouble(), height.toDouble()), Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
            val lines = textLines(rect)
            if (lines.size < MIN_LINES) return Estimate(Verdict.UNKNOWN, lines = lines.size)
            // Bend against height, weighted by how much of the width each line covers.
            val fit = weightedLine(lines.map { it.centreY / height }, lines.map { it.bend }, lines.map { it.weight }) ?: return Estimate(Verdict.UNKNOWN, lines = lines.size)
            val top = fit.first
            val bottom = fit.first + fit.second
            val spread = weightedSpread(lines, fit, height)
            val largest = max(abs(top), abs(bottom))
            // Lines that disagree with any smooth bend: not one bent sheet (two pages, a form, a photo); say nothing.
            if (spread > max(0.004 * height, 0.4 * largest)) return Estimate(Verdict.UNKNOWN, lines = lines.size)
            val topShare = (top / height).toFloat()
            val bottomShare = (bottom / height).toFloat()
            if (abs(topShare) < FLAT_BEND && abs(bottomShare) < FLAT_BEND) {
                return Estimate(Verdict.FLAT, topBend = topShare, bottomBend = bottomShare, lines = lines.size)
            }
            val inverse = homography.inv()
            try {
                val topBow = mapped(inverse, width / 2.0, top) - mapped(inverse, width / 2.0, 0.0)
                val bottomBow = mapped(inverse, width / 2.0, height + bottom) - mapped(inverse, width / 2.0, height.toDouble())
                return Estimate(Verdict.CURVED, topBow, bottomBow, topShare, bottomShare, lines.size)
            } finally {
                inverse.release()
            }
        } finally {
            rect.release(); homography.release()
        }
    }

    /** One text line on the straightened page: where it sits, how much it bends (pixels), and how much it counts. */
    internal data class TextLine(val centreY: Double, val bend: Double, val weight: Double, val residual: Double)

    /**
     * The text lines of the straightened page [rect]: ink found by an adaptive threshold, letters and words smeared
     * into one band per line, and a parabola fitted through each wide band's middle. [TextLine.bend] is the parabola's
     * sag at the middle of the page's width relative to its ends (positive: the middle is lower), extended to the full
     * width the way a quadratic edge bends.
     */
    internal fun textLines(rect: Mat, straight: Boolean = false): List<TextLine> {
        val width = rect.cols()
        val height = rect.rows()
        val ink = Mat()
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            val block = (width / 40).let { if (it % 2 == 0) it + 1 else it }.coerceAtLeast(15)
            Imgproc.adaptiveThreshold(rect, ink, 255.0, Imgproc.ADAPTIVE_THRESH_MEAN_C, Imgproc.THRESH_BINARY_INV, block, 12.0)
            // The page's own edge, the spine's shadow and the desk: not text.
            val marginX = (width * 0.03).roundToInt()
            val marginY = (height * 0.03).roundToInt()
            ink.submat(0, height, 0, marginX).setTo(Scalar(0.0)); ink.submat(0, height, width - marginX, width).setTo(Scalar(0.0))
            ink.submat(0, marginY, 0, width).setTo(Scalar(0.0)); ink.submat(height - marginY, height, 0, width).setTo(Scalar(0.0))
            val smear = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size((width / 40.0).coerceAtLeast(9.0), 1.0))
            Imgproc.dilate(ink, ink, smear)
            smear.release()
            val count = Imgproc.connectedComponentsWithStats(ink, labels, stats, centroids, 8, CvType.CV_32S)
            if (count <= 1) return emptyList()
            val ids = IntArray(width * height).also { labels.get(0, 0, it) }
            val result = mutableListOf<TextLine>()
            for (label in 1 until count) {
                val left = stats.get(label, Imgproc.CC_STAT_LEFT)[0].toInt()
                val top = stats.get(label, Imgproc.CC_STAT_TOP)[0].toInt()
                val w = stats.get(label, Imgproc.CC_STAT_WIDTH)[0].toInt()
                val h = stats.get(label, Imgproc.CC_STAT_HEIGHT)[0].toInt()
                val area = stats.get(label, Imgproc.CC_STAT_AREA)[0]
                if (w < width * MIN_LINE_WIDTH || h > height * 0.15 || h < 2 || area < w * h * 0.15) continue
                // The band's middle in each column.
                val us = ArrayList<Double>(w / 2)
                val ys = ArrayList<Double>(w / 2)
                var x = left
                while (x < left + w) {
                    var sum = 0.0; var n = 0
                    for (y in top until top + h) if (ids[y * width + x] == label) { sum += y; n++ }
                    if (n > 0) { us += x.toDouble() / width; ys += sum / n }
                    x += 2
                }
                if (us.size < 20) continue
                if (straight) {
                    val line = fitLine(us, ys) ?: continue
                    result += TextLine(ys.average(), 0.0, w.toDouble() / width, line)
                } else {
                    val (c, residual) = fitParabola(us, ys) ?: continue
                    // A band whose middle wanders more than a fifth of its height is not one clean line (two lines merged).
                    if (residual > max(2.0, h * 0.2)) continue
                    val span = w.toDouble() / width
                    result += TextLine(ys.average(), -c / 4.0, span * span * us.size, residual)
                }
            }
            return result
        } finally {
            ink.release(); labels.release(); stats.release(); centroids.release()
        }
    }

    /**
     * How straight the text lines of the flattened page [page] are: the mean, over its lines, of the RMS distance from a
     * straight line, as a share of the page's height (T78's measure; 0 is perfectly straight).
     */
    fun straightness(page: Mat): Double? {
        val gray = if (page.channels() == 1) page else Mat().also { Imgproc.cvtColor(page, it, if (page.channels() == 4) Imgproc.COLOR_RGBA2GRAY else Imgproc.COLOR_RGB2GRAY) }
        val scaled = Mat()
        try {
            val scale = RECT_WIDTH.toDouble() / gray.cols()
            Imgproc.resize(gray, scaled, Size(RECT_WIDTH.toDouble(), (gray.rows() * scale).coerceAtLeast(1.0)), 0.0, 0.0, Imgproc.INTER_AREA)
            val lines = textLines(scaled, straight = true)
            if (lines.isEmpty()) return null
            return lines.sumOf { it.residual } / lines.size / scaled.rows()
        } finally {
            if (gray !== page) gray.release()
            scaled.release()
        }
    }

    /**
     * The page inside [corners] of [source] flattened as the app does it ([CurvedPage]'s Coons patch, straight sides,
     * the top and bottom edges bent by [topBow] and [bottomBow] at their middles), for the bench and the tests.
     */
    fun flatten(source: Mat, corners: Array<CurvedPage.Pt>, topBow: CurvedPage.Pt, bottomBow: CurvedPage.Pt): Mat {
        val (tl, tr, br, bl) = corners
        fun bowed(a: CurvedPage.Pt, b: CurvedPage.Pt, bow: CurvedPage.Pt) =
            CurvedPage.control(a, CurvedPage.Pt((a.x + b.x) / 2f + bow.x, (a.y + b.y) / 2f + bow.y), b)
        val topControl = bowed(tl, tr, topBow)
        val bottomControl = bowed(bl, br, bottomBow)
        val leftControl = bowed(tl, bl, CurvedPage.Pt(0f, 0f))
        val rightControl = bowed(tr, br, CurvedPage.Pt(0f, 0f))
        val columns = max(CurvedPage.length(tl, topControl, tr), CurvedPage.length(bl, bottomControl, br)).toInt().coerceIn(64, max(64, source.cols()))
        val top = CurvedPage.evenlySpaced(tl, topControl, tr, columns)
        val bottom = CurvedPage.evenlySpaced(bl, bottomControl, br, columns)
        val rows = CurvedPage.outputHeight(top, bottom, CurvedPage.length(tl, leftControl, bl), CurvedPage.length(tr, rightControl, br))
            .coerceIn(64, max(64, source.rows()))
        val left = CurvedPage.evenlySpaced(tl, leftControl, bl, rows)
        val right = CurvedPage.evenlySpaced(tr, rightControl, br, rows)
        val xs = FloatArray(rows * columns)
        val ys = FloatArray(rows * columns)
        CurvedPage.fillRows(top, bottom, left, right, 0, rows, xs, ys)
        val mapX = Mat(rows, columns, CvType.CV_32FC1).also { it.put(0, 0, xs) }
        val mapY = Mat(rows, columns, CvType.CV_32FC1).also { it.put(0, 0, ys) }
        val output = Mat()
        try {
            Imgproc.remap(source, output, mapX, mapY, Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
            return output
        } finally {
            mapX.release(); mapY.release()
        }
    }

    // ------------------------------------------------------------------ geometry

    /** The straightened page's size: [RECT_WIDTH] wide, as tall as the page's sides are long against its width. */
    internal fun rectSize(corners: Array<CurvedPage.Pt>): Pair<Int, Int>? {
        val (tl, tr, br, bl) = corners
        val across = ((tr - tl).length() + (br - bl).length()) / 2f
        val down = ((bl - tl).length() + (br - tr).length()) / 2f
        if (across < 40f || down < 40f) return null
        val height = (RECT_WIDTH * down / across).roundToInt().coerceIn(RECT_WIDTH / 4, RECT_WIDTH * 4)
        return RECT_WIDTH to height
    }

    private fun homography(corners: Array<CurvedPage.Pt>, width: Int, height: Int): Mat {
        val src = MatOfPoint2f(*corners.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point(width.toDouble(), 0.0), Point(width.toDouble(), height.toDouble()), Point(0.0, height.toDouble()))
        try {
            return Imgproc.getPerspectiveTransform(src, dst)
        } finally {
            src.release(); dst.release()
        }
    }

    private fun mapped(h: Mat, x: Double, y: Double): CurvedPage.Pt {
        val m = DoubleArray(9).also { h.get(0, 0, it) }
        val w = m[6] * x + m[7] * y + m[8]
        return CurvedPage.Pt(((m[0] * x + m[1] * y + m[2]) / w).toFloat(), ((m[3] * x + m[4] * y + m[5]) / w).toFloat())
    }

    // ------------------------------------------------------------------ fitting

    /** y = a + b·u + c·u² by least squares: c and the RMS residual, or null for a singular system. */
    internal fun fitParabola(us: List<Double>, ys: List<Double>): Pair<Double, Double>? {
        var s0 = 0.0; var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0
        var t0 = 0.0; var t1 = 0.0; var t2 = 0.0
        for (i in us.indices) {
            val u = us[i]; val y = ys[i]; val u2 = u * u
            s0 += 1.0; s1 += u; s2 += u2; s3 += u2 * u; s4 += u2 * u2
            t0 += y; t1 += u * y; t2 += u2 * y
        }
        val m = arrayOf(doubleArrayOf(s0, s1, s2), doubleArrayOf(s1, s2, s3), doubleArrayOf(s2, s3, s4))
        val coefficients = solve3(m, doubleArrayOf(t0, t1, t2)) ?: return null
        val (a, b, c) = Triple(coefficients[0], coefficients[1], coefficients[2])
        var squared = 0.0
        for (i in us.indices) { val u = us[i]; val e = ys[i] - (a + b * u + c * u * u); squared += e * e }
        return c to sqrt(squared / us.size)
    }

    /** The RMS distance (pixels) of the points from their best straight line, or null for a vertical spread of points. */
    internal fun fitLine(us: List<Double>, ys: List<Double>): Double? {
        val n = us.size.toDouble()
        val mu = us.sum() / n; val my = ys.sum() / n
        var suu = 0.0; var suy = 0.0
        for (i in us.indices) { suu += (us[i] - mu) * (us[i] - mu); suy += (us[i] - mu) * (ys[i] - my) }
        if (suu <= 0.0) return null
        val slope = suy / suu
        var squared = 0.0
        for (i in us.indices) { val e = ys[i] - (my + slope * (us[i] - mu)); squared += e * e }
        return sqrt(squared / n)
    }

    /** Weighted straight-line fit value = a + b·x: (a, b), or null when the xs do not spread. */
    internal fun weightedLine(xs: List<Double>, values: List<Double>, weights: List<Double>): Pair<Double, Double>? {
        var sw = 0.0; var sx = 0.0; var sy = 0.0
        for (i in xs.indices) { sw += weights[i]; sx += weights[i] * xs[i]; sy += weights[i] * values[i] }
        if (sw <= 0.0) return null
        val mx = sx / sw; val my = sy / sw
        var sxx = 0.0; var sxy = 0.0
        for (i in xs.indices) { sxx += weights[i] * (xs[i] - mx) * (xs[i] - mx); sxy += weights[i] * (xs[i] - mx) * (values[i] - my) }
        // Lines all at one height: a single bend, the same at the top and the bottom.
        if (sxx <= sw * 1e-4) return my to 0.0
        val slope = sxy / sxx
        return (my - slope * mx) to slope
    }

    private fun weightedSpread(lines: List<TextLine>, fit: Pair<Double, Double>, height: Int): Double {
        var sw = 0.0; var se = 0.0
        for (line in lines) {
            val e = line.bend - (fit.first + fit.second * line.centreY / height)
            sw += line.weight; se += line.weight * e * e
        }
        return if (sw <= 0.0) 0.0 else sqrt(se / sw)
    }

    private fun solve3(m: Array<DoubleArray>, v: DoubleArray): DoubleArray? {
        fun det(a: Array<DoubleArray>) = a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) -
            a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0]) + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0])
        val d = det(m)
        if (abs(d) < 1e-12) return null
        return DoubleArray(3) { column ->
            val replaced = Array(3) { r -> DoubleArray(3) { c -> if (c == column) v[r] else m[r][c] } }
            det(replaced) / d
        }
    }

}
