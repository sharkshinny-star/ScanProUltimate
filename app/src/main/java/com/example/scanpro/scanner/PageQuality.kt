package com.example.scanpro.scanner

import androidx.annotation.StringRes
import com.example.scanpro.R
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import com.example.scanpro.model.CropQuad

/** Something about a captured page that leading scanners point out before saving (Genius Scan, Scanbot, Dropbox). */
enum class PageIssue(@StringRes val messageRes: Int, @StringRes val spokenRes: Int) {
    BLURRY(R.string.scan_quality_blurry, R.string.scan_a11y_issue_blurred),
    GLARE(R.string.scan_quality_glare, R.string.scan_a11y_issue_glare),
    DARK(R.string.scan_quality_dark, R.string.scan_a11y_issue_dark),
    /** Almost nothing on the page ([BlankPage]): a hint only, nothing is removed for the user. */
    BLANK(R.string.scan_quality_blank, R.string.scan_a11y_issue_blank),
    /**
     * The check itself failed (the photo could not be decoded, or the inspection threw): quality is unknown, not clean
     * (R177). It sends the page to review like any other note, which says so.
     */
    NOT_CHECKED(R.string.scan_quality_not_checked, R.string.scan_a11y_issue_not_checked),
    /** T107: the page finder was not confident, so the photo keeps its full frame until its edges are checked. */
    CHECK_EDGES(R.string.scan_quality_check_edges, R.string.scan_a11y_issue_edges)
}

/**
 * Page quality, judged the way the live camera judges it ([DocumentEdgeDetector] at its ~900 px analysis size), so a
 * page the camera called sharp and lit is not flagged afterwards, and the other way round.
 */
object PageQuality {
    /**
     * Variance of the Laplacian on the page below which it reads as blurred (the camera's "Hold steady"). Was 80 while
     * the detector shrank frames by area averaging; the bilinear shrink it uses now keeps a little more fine detail,
     * which raised the score of every benchmark scene by 6 to 14% (9% typical), so the limit moved with it and the
     * same pages are called blurred as before.
     */
    const val BLUR_LIMIT = 87.0
    /** Mean grey level below which the frame is too dark (the camera's "Too dark"). */
    const val DARK_LIMIT = 45.0
    /** Grey level from which a pixel always counts as clipped white: a reflection, not paper. */
    private const val CLIPPED = 250.0
    /**
     * T71: a reflection is also glare when it is this much brighter than the page's own paper (its median), down to
     * [GLARE_FLOOR]. With the camera metering on a white page, a reflection often stops short of full white (240 to 249
     * on a page of 180 to 210) and was missed; on bright paper the limit stays at [CLIPPED].
     */
    const val GLARE_ABOVE_PAPER = 40.0
    /** The lowest grey level that can count as glare, however dim the paper. */
    const val GLARE_FLOOR = 240.0
    /** A clipped patch covering at least this share of the page is glare worth a mention... */
    const val GLARE_MIN_SHARE = 0.015
    /** ...unless it covers most of the page: that is an over-exposed white sheet, not a reflection. */
    const val GLARE_MAX_SHARE = 0.6

    /** The live detector's working size, on the long side ([DocumentEdgeDetector]). */
    private const val ANALYSIS_SIDE = 900.0

    private val glareKernel by lazy { Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0)) }

    /**
     * Share of [region] of the 8-bit grayscale [gray] covered by its largest patch of glare: white from [glareLimit] of
     * the page's paper level up.
     * When provided, [pagePolygon] uses original image coordinates and excludes the background *outside*
     * a tilted page's outline. The two-argument overload remains valid for existing tests/callers.
     */
    @JvmOverloads
    fun glareShare(gray: Mat, region: Rect, pagePolygon: List<Point>? = null): Double {
        require(gray.type() == CvType.CV_8UC1) { "glareShare expects an 8-bit grayscale Mat" }
        if (region.width <= 0 || region.height <= 0) return 0.0
        val sub = gray.submat(region)
        val mask = Mat()
        val pageMask = Mat()
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            val area = if (pagePolygon != null && pagePolygon.size >= 3) {
                pageMask.create(region.height, region.width, CvType.CV_8UC1)
                pageMask.setTo(Scalar(0.0))
                val points = MatOfPoint(*pagePolygon.map { Point(it.x - region.x, it.y - region.y) }.toTypedArray())
                try {
                    Imgproc.fillConvexPoly(pageMask, points, Scalar(255.0))
                } finally {
                    points.release()
                }
                Core.countNonZero(pageMask).toDouble()
            } else {
                region.width.toDouble() * region.height
            }
            if (area <= 0.0) return 0.0
            val limit = glareLimit(median(sub, pageMask.takeIf { !it.empty() }))
            Imgproc.threshold(sub, mask, limit - 1, 255.0, Imgproc.THRESH_BINARY)
            if (!pageMask.empty()) Core.bitwise_and(mask, pageMask, mask)
            val clipped = Core.countNonZero(mask)
            if (clipped < area * GLARE_MIN_SHARE) return clipped / area
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, glareKernel)
            val count = Imgproc.connectedComponentsWithStats(mask, labels, stats, centroids, 8, CvType.CV_32S)
            var largest = 0.0
            for (label in 1 until count) largest = maxOf(largest, stats.get(label, Imgproc.CC_STAT_AREA)[0])
            return largest / area
        } finally {
            sub.release(); mask.release(); pageMask.release(); labels.release(); stats.release(); centroids.release()
        }
    }

    /**
     * Sharpness of [region] of the 8-bit grayscale [gray]: the variance of its Laplacian, the measure behind
     * [BLUR_LIMIT]. Used to choose the sharpest photo of a burst (T71), so only its order matters: compare photos scored
     * at the same size.
     */
    fun sharpness(gray: Mat, region: Rect): Double {
        require(gray.type() == CvType.CV_8UC1) { "sharpness expects an 8-bit grayscale Mat" }
        val box = Rect(region.x.coerceIn(0, gray.cols()), region.y.coerceIn(0, gray.rows()), 0, 0).apply {
            width = region.width.coerceAtMost(gray.cols() - x)
            height = region.height.coerceAtMost(gray.rows() - y)
        }
        if (box.width < 3 || box.height < 3) return 0.0
        val sub = gray.submat(box)
        val laplacian = Mat()
        val mean = MatOfDouble()
        val deviation = MatOfDouble()
        try {
            Imgproc.Laplacian(sub, laplacian, CvType.CV_64F)
            Core.meanStdDev(laplacian, mean, deviation)
            val sd = deviation.toArray().firstOrNull() ?: 0.0
            return sd * sd
        } finally {
            sub.release(); laplacian.release(); mean.release(); deviation.release()
        }
    }

    /**
     * Sharpness of a photo's page the way the live camera judges it, so it compares with [BLUR_LIMIT]: [gray] (8-bit,
     * any size) is shrunk to the detector's 900 px and blurred 5 × 5 as [DocumentEdgeDetector] does, then [sharpness]
     * is read on [page]'s bounding box (0..1 coordinates), or on the middle 60 % of the photo without a page.
     */
    fun photoSharpness(gray: Mat, page: CropQuad?): Double {
        require(gray.type() == CvType.CV_8UC1) { "photoSharpness expects an 8-bit grayscale Mat" }
        if (gray.empty()) return 0.0
        val long = maxOf(gray.cols(), gray.rows()).toDouble()
        val scale = minOf(1.0, ANALYSIS_SIDE / long)
        val small = Mat()
        val blurred = Mat()
        try {
            val method = if (scale >= 0.5) Imgproc.INTER_LINEAR else Imgproc.INTER_AREA
            if (scale < 1.0) Imgproc.resize(gray, small, Size(gray.cols() * scale, gray.rows() * scale), 0.0, 0.0, method)
            else gray.copyTo(small)
            Imgproc.GaussianBlur(small, blurred, Size(5.0, 5.0), 0.0)
            val xs = page?.let { listOf(it.topLeft.x, it.topRight.x, it.bottomRight.x, it.bottomLeft.x) } ?: listOf(0.2f, 0.8f)
            val ys = page?.let { listOf(it.topLeft.y, it.topRight.y, it.bottomRight.y, it.bottomLeft.y) } ?: listOf(0.2f, 0.8f)
            val left = (xs.min().coerceIn(0f, 1f) * blurred.cols()).toInt()
            val top = (ys.min().coerceIn(0f, 1f) * blurred.rows()).toInt()
            val right = (xs.max().coerceIn(0f, 1f) * blurred.cols()).toInt()
            val bottom = (ys.max().coerceIn(0f, 1f) * blurred.rows()).toInt()
            return sharpness(blurred, Rect(left, top, right - left, bottom - top))
        } finally {
            small.release(); blurred.release()
        }
    }

    /** The grey level from which a pixel counts as glare on a page whose paper is at [paperMedian]. */
    fun glareLimit(paperMedian: Double): Double = (paperMedian + GLARE_ABOVE_PAPER).coerceIn(GLARE_FLOOR, CLIPPED)

    /** Median grey level of the 8-bit [gray], within [mask] when given. */
    private fun median(gray: Mat, mask: Mat?): Double {
        val hist = Mat()
        val all = if (mask == null) Mat() else null
        val channels = MatOfInt(0)
        val bins = MatOfInt(256)
        val range = MatOfFloat(0f, 256f)
        try {
            Imgproc.calcHist(listOf(gray), channels, mask ?: all, hist, bins, range)
            val counts = FloatArray(256).also { hist.get(0, 0, it) }
            val half = counts.sum() / 2f
            var seen = 0f
            for (level in counts.indices) { seen += counts[level]; if (seen >= half && seen > 0f) return level.toDouble() }
            return 0.0
        } finally {
            hist.release(); all?.release(); channels.release(); bins.release(); range.release()
        }
    }

    /** Whether a clipped patch of this share is glare (not too small to matter, not a whole over-exposed sheet). */
    fun isGlare(share: Double): Boolean = share >= GLARE_MIN_SHARE && share <= GLARE_MAX_SHARE

    /**
     * What to point out about a captured page. Without a page outline only darkness is judged: sharpness and glare
     * measured over the whole frame would be about the table, not the page.
     */
    fun issues(detection: DocumentDetection): Set<PageIssue> = buildSet {
        if (detection.quad != null && detection.blurScore < BLUR_LIMIT) add(PageIssue.BLURRY)
        if (detection.quad != null && isGlare(detection.glareShare)) add(PageIssue.GLARE)
        if (detection.brightness < DARK_LIMIT) add(PageIssue.DARK)
        // A tilted page is not an issue of the photo: the perspective crop straightens it. The live camera hints at
        // it (Guidance.ALIGN_PAGE) instead, so a tilted capture is neither flagged in review nor kept out of fast save.
    }
}
