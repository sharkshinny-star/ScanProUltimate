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
    private val strokeKernel by lazy { Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)) }

    /** Contrast (darkest to lightest grey within 9 × 9) from which an edge counts as a stroke for [strokeSharpness]. */
    const val STROKE_CONTRAST = 60
    /**
     * [strokeSharpness] from which a page's strokes are crisp, whatever its Laplacian says ([issues]). Measured
     * 2026-12-18: synthetic pages (dense text, sparse text, text on a fine guilloche) score 0.73 to 0.82 sharp, 0.56 to
     * 0.67 with a blur of about 0.5 to 1 px at 900 px, and 0.41 or less from about 1.5 px; the bench's real photos
     * (DocScanner dev, owner, SmartDoc frames) score 0.46 to 0.58 for the middle half, and a SmartDoc frame with
     * visible shake 0.46. Set above that frame, so real blur stays flagged; a page under it is judged as before.
     */
    const val STROKE_LIMIT = 0.5
    private const val STROKE_PERCENTILE = 0.95
    /** The share of the page whose contrast stands for its ink's ([strokeSharpness]): the strongest 1 %. */
    private const val STROKE_INK_SHARE = 0.01
    private const val STROKE_MIN_PIXELS = 400
    /** Share of the page box left out on each side by [photoStrokesCrisp]: the page's border is not a stroke. */
    private const val STROKE_INSET = 0.06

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
            // Whole numbers from -1020 to 1020: 16 bits hold them exactly, in a quarter of the memory of doubles (F887).
            Imgproc.Laplacian(sub, laplacian, CvType.CV_16S)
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
        val small = atAnalysisSize(gray)
        val blurred = Mat()
        try {
            Imgproc.GaussianBlur(small, blurred, Size(5.0, 5.0), 0.0)
            return sharpness(blurred, pageBox(page, blurred.cols(), blurred.rows()))
        } finally {
            small.release(); blurred.release()
        }
    }

    /**
     * [photoSharpness], except that a photo under [BLUR_LIMIT] whose strokes are crisp ([photoStrokesCrisp]) counts as
     * just sharp enough (scored [BLUR_LIMIT]): what the camera uses to decide whether to take a sharper photo, so a
     * sharp page with little text or a fine background pattern does not set off the burst. Only the order of the
     * scores matters there, and a crisp photo still ranks above a blurred one.
     */
    fun capturedSharpness(gray: Mat, page: CropQuad?): Double {
        val score = photoSharpness(gray, page)
        return if (score < BLUR_LIMIT && photoStrokesCrisp(gray, page)) BLUR_LIMIT else score
    }

    /**
     * Whether the strongest strokes on [page] of the photo [gray] (8-bit, any size, judged at the detector's 900 px) are
     * crisp: [strokeSharpness] of the page, pulled in by [STROKE_INSET] so the page's own border and the desk do not
     * count, reaches [STROKE_LIMIT]. Without [page] the middle 60 % of the photo is judged.
     */
    fun photoStrokesCrisp(gray: Mat, page: CropQuad?): Boolean {
        require(gray.type() == CvType.CV_8UC1) { "photoStrokesCrisp expects an 8-bit grayscale Mat" }
        if (gray.empty()) return false
        val small = atAnalysisSize(gray)
        try {
            return strokesCrispIn(small, pageBox(page, small.cols(), small.rows()))
        } finally {
            small.release()
        }
    }

    /**
     * How crisp the strongest dark-on-light strokes in [region] of the 8-bit [gray] are, from 0 (none found, or very
     * soft) to 1 (a step from paper to ink within a pixel). Each pixel's gradient across x and across y is divided by
     * the contrast round it (darkest to lightest within 9 × 9), so neither the amount of text nor its contrast counts,
     * only how sharp its edges are; pixels with less contrast than [STROKE_CONTRAST] (paper grain, sensor noise, the
     * faint fine background printed on certificates and banknote-style forms) are left out. The score is the lower of
     * the two directions' 95th percentiles, so shake along one direction, which leaves the edges along it sharp, still
     * reads as soft. 0 when fewer than [STROKE_MIN_PIXELS] pixels have that contrast (a nearly blank page).
     *
     * Why (phone test, 2026-12-17): a sharp scan of an income certificate, a page of little text on a fine guilloche
     * background, was called blurred. [sharpness] is the variance of the Laplacian over the whole page after the
     * detector's 5 × 5 blur, so it falls with the amount of ink, not only with blur: a sparse page scores like a blurred
     * dense one, and a fine pattern washed out by the blur adds nothing.
     */
    fun strokeSharpness(gray: Mat, region: Rect): Double {
        require(gray.type() == CvType.CV_8UC1) { "strokeSharpness expects an 8-bit grayscale Mat" }
        val box = Rect(region.x.coerceIn(0, gray.cols()), region.y.coerceIn(0, gray.rows()), 0, 0).apply {
            width = region.width.coerceAtMost(gray.cols() - x)
            height = region.height.coerceAtMost(gray.rows() - y)
        }
        if (box.width < 9 || box.height < 9) return 0.0
        val sub = gray.submat(box)
        val gx = Mat(); val gy = Mat(); val high = Mat(); val low = Mat(); val range = Mat()
        try {
            Imgproc.Sobel(sub, gx, CvType.CV_16S, 1, 0, 3)
            Imgproc.Sobel(sub, gy, CvType.CV_16S, 0, 1, 3)
            Imgproc.dilate(sub, high, strokeKernel)
            Imgproc.erode(sub, low, strokeKernel)
            Core.subtract(high, low, range)
            val n = box.width * box.height
            // Reused per thread: the live camera runs this on frames whose Laplacian reads as blurred.
            val buffers = strokeBuffers.get()!!.ensure(n)
            val xs = buffers.xs.also { gx.get(0, 0, it) }
            val ys = buffers.ys.also { gy.get(0, 0, it) }
            val contrast = buffers.contrast.also { range.get(0, 0, it) }
            // Only the page's strongest contrasts are strokes: from [STROKE_CONTRAST], or from half the contrast of its
            // darkest ink when that is higher, so a bolder background pattern does not stand in for the text.
            val histogram = IntArray(256)
            for (i in 0 until n) histogram[contrast[i].toInt() and 0xff]++
            var inkContrast = 255
            var above = 0
            while (inkContrast > 0) { above += histogram[inkContrast]; if (above >= n * STROKE_INK_SHARE) break; inkContrast-- }
            val floor = maxOf(STROKE_CONTRAST, inkContrast / 2)
            // The two directions' ratios in hundredths (0..100), counted rather than sorted.
            val alongX = IntArray(RATIO_STEPS + 1)
            val alongY = IntArray(RATIO_STEPS + 1)
            var count = 0
            for (i in 0 until n) {
                val r = contrast[i].toInt() and 0xff
                if (r < floor) continue
                // A 3 × 3 Sobel answers four times the step it crosses.
                alongX[(kotlin.math.abs(xs[i].toInt()) * RATIO_STEPS / (4 * r)).coerceAtMost(RATIO_STEPS)]++
                alongY[(kotlin.math.abs(ys[i].toInt()) * RATIO_STEPS / (4 * r)).coerceAtMost(RATIO_STEPS)]++
                count++
            }
            if (count < STROKE_MIN_PIXELS) return 0.0
            return minOf(percentile(alongX, count, STROKE_PERCENTILE), percentile(alongY, count, STROKE_PERCENTILE))
        } finally {
            sub.release(); gx.release(); gy.release(); high.release(); low.release(); range.release()
        }
    }

    /** The [share] percentile of [count] ratios counted in [histogram] (hundredths), as a ratio 0..1. */
    private fun percentile(histogram: IntArray, count: Int, share: Double): Double {
        val rank = ((count - 1) * share).toLong()
        var seen = 0L
        for (step in histogram.indices) { seen += histogram[step]; if (seen > rank) return step.toDouble() / RATIO_STEPS }
        return 1.0
    }

    private const val RATIO_STEPS = 100

    private class StrokeBuffers {
        var xs = ShortArray(0); var ys = ShortArray(0); var contrast = ByteArray(0)
        fun ensure(n: Int): StrokeBuffers {
            if (xs.size < n) { xs = ShortArray(n); ys = ShortArray(n); contrast = ByteArray(n) }
            return this
        }
    }
    private val strokeBuffers = ThreadLocal.withInitial { StrokeBuffers() }

    /**
     * [strokeSharpness] of [page] (the bounding box of an outline in [gray]'s own pixels) pulled in by [STROKE_INSET], so
     * the page's border and the desk do not count, against [STROKE_LIMIT]. [gray] is at the detector's working size.
     */
    fun strokesCrispIn(gray: Mat, page: Rect): Boolean {
        val dx = (page.width * STROKE_INSET).toInt()
        val dy = (page.height * STROKE_INSET).toInt()
        return strokeSharpness(gray, Rect(page.x + dx, page.y + dy, page.width - 2 * dx, page.height - 2 * dy)) >= STROKE_LIMIT
    }

    /** [gray] shrunk to the detector's working size ([ANALYSIS_SIDE] on the long side) as it shrinks frames; a new Mat. */
    private fun atAnalysisSize(gray: Mat): Mat {
        val long = maxOf(gray.cols(), gray.rows()).toDouble()
        val scale = minOf(1.0, ANALYSIS_SIDE / long)
        val small = Mat()
        val method = if (scale >= 0.5) Imgproc.INTER_LINEAR else Imgproc.INTER_AREA
        if (scale < 1.0) Imgproc.resize(gray, small, Size(gray.cols() * scale, gray.rows() * scale), 0.0, 0.0, method)
        else gray.copyTo(small)
        return small
    }

    /** The bounding box of [page] (0..1 coordinates) in a [cols] × [rows] image, or its middle 60 % without a page. */
    private fun pageBox(page: CropQuad?, cols: Int, rows: Int): Rect {
        val xs = page?.let { listOf(it.topLeft.x, it.topRight.x, it.bottomRight.x, it.bottomLeft.x) } ?: listOf(0.2f, 0.8f)
        val ys = page?.let { listOf(it.topLeft.y, it.topRight.y, it.bottomRight.y, it.bottomLeft.y) } ?: listOf(0.2f, 0.8f)
        val left = (xs.min().coerceIn(0f, 1f) * cols).toInt()
        val top = (ys.min().coerceIn(0f, 1f) * rows).toInt()
        val right = (xs.max().coerceIn(0f, 1f) * cols).toInt()
        val bottom = (ys.max().coerceIn(0f, 1f) * rows).toInt()
        return Rect(left, top, right - left, bottom - top)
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
     * What is pointed out on a page from the Google AI Scanner, of the [issues] found in it. Google keeps only frames
     * it focused on and cuts the page out itself, so neither blur nor the edges are judged again (a false "blurred"
     * sent its pages to the review, which they skip unless a page needs a look: phone test, 2026-12-17); glare, a dark
     * or blank page and an unreadable one are still pointed out.
     */
    fun forGooglePage(issues: Set<PageIssue>): Set<PageIssue> = issues - PageIssue.BLURRY - PageIssue.CHECK_EDGES

    /**
     * What to point out about a captured page. Without a page outline only darkness is judged: sharpness and glare
     * measured over the whole frame would be about the table, not the page.
     */
    fun issues(detection: DocumentDetection, strokesCrisp: Boolean = false): Set<PageIssue> = buildSet {
        // A page under the Laplacian limit whose strokes are crisp (the detector's [DocumentDetection.strokesCrisp], or
        // [strokesCrisp] measured by the caller) has little ink, not blur.
        if (detection.quad != null && detection.isBlurry && !strokesCrisp) add(PageIssue.BLURRY)
        if (detection.quad != null && isGlare(detection.glareShare)) add(PageIssue.GLARE)
        if (detection.brightness < DARK_LIMIT) add(PageIssue.DARK)
        // A tilted page is not an issue of the photo: the perspective crop straightens it. The live camera hints at
        // it (Guidance.ALIGN_PAGE) instead, so a tilted capture is neither flagged in review nor kept out of fast save.
    }
}
