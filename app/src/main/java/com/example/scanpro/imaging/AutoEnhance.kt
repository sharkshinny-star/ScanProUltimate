package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Auto-enhance after capture (T50): one step run on every page after crop and perspective, before any named filter
 * (Auto, Colour, Grey, Black and white, Whiteboard). The Original filter never gets it: it stays the photo as taken.
 * The page's own switch is [com.example.scanpro.model.PageAdjustments.enhance]; Settings › Scanning chooses the default
 * for new pages. The design and its measurements are in ARCHITECTURE.md §5 and `scripts/scan-bench` (mode `t50`).
 *
 * Everything is estimated on a copy at most [ESTIMATE_SIDE] pixels on its long side; the full-size page is only divided
 * by an enlarged light map and passed through a lookup table, all in 8 bits, so it costs little time and memory.
 *
 * - A page of paper (most of it paper-like, as [MatFilters.paperFraction] judges) has its light divided out: the paper's
 *   brightness and colour are estimated around the strokes, so a hard shadow, a dim room and a coloured lamp all come
 *   out as even white paper, while ink, photos and coloured areas keep their tone relative to the paper around them.
 *   Ink that stayed light (a hazy or low-contrast photo) is then stretched towards black, and a noisy low-light page
 *   gets a 3 × 3 median, which keeps stroke edges.
 * - Anything else (a photo, a whiteboard from afar, an object) gets global corrections only: white balance from its
 *   brightest tones with capped gains, a lift when it is underexposed and a gentle stretch. It is never flattened.
 *
 * Like [MatFilters], it works on 3-channel RGB OpenCV images and takes ownership of its input: it returns the input
 * (nothing to do, or edited in place) or releases it once the result replaces it.
 */
internal object AutoEnhance {
    /** Long side of the copy every estimate is made on. */
    internal const val ESTIMATE_SIDE = 600.0
    /** The paper's level after the light is divided out: just below white, so the named filters decide the rest. */
    internal const val PAPER_TARGET = 245.0
    /** The light is never boosted more than this (a page in near darkness would otherwise turn into noise). */
    private const val MAX_GAIN = 6.0
    /**
     * Size of the stroke-removing close, on the estimate copy: wider than a bold heading's strokes at 600 px. A close keeps a
     * shadow's straight edge where it is (it only fills dark areas narrower than itself), so it can be this wide.
     */
    private const val CLOSE_SIZE = 21.0
    /** Paper is also at least this share of the page's overall paper level, so a large dark area never counts as paper. */
    private const val PAPER_FLOOR = 0.35
    /** Stains (T74b): the largest saturation (0..255) a soft-edged area may have and still be taken for paper, the smallest share of the page it covers, the gradient (estimate copy) that makes an edge hard, and how much of an area's rim may be hard. */
    private const val STAIN_MAX_SATURATION = 150.0
    private const val STAIN_MIN_AREA = 0.004
    private const val STAIN_HARD_EDGE = 60.0
    private const val STAIN_HARD_RIM_SHARE = 0.25
    /** Stains are warm (T74c): OpenCV hue 5 to 32 of 180, that is 10 to 64 degrees, from reddish brown to yellow. */
    private const val STAIN_HUE_FROM = 5.0
    private const val STAIN_HUE_TO = 32.0
    /** Gaussian σ (estimate pixels) of the light map, filled in from paper only. */
    private const val LIGHT_SIGMA = 5.0
    /** σ (estimate pixels) of the wide light map used deep inside large coloured areas, and its blend weight (T98). */
    private const val LIGHT_WIDE_SIGMA = 30.0
    private const val LIGHT_BLEND = 0.02
    /** A pixel counts as paper when it is at least this share of the local paper brightness. */
    private const val PAPER_SHARE = 0.86
    /** Rows per strip in [smoothFlatAreas]: about 10 MB of 16-bit copies at 4600 px wide. */
    internal const val STRIP_ROWS = 128
    /** Rows a 5 × 5 blur reads beyond the row it writes. */
    private const val BLUR_REACH = 2
    /** Full-size noise (σ of the high-pass, in grey levels) above which flat areas are smoothed. */
    internal const val NOISE_LIMIT = 2.2
    /** The ink is stretched only when its darkest tones stay above this grey level after the light is divided out. */
    private const val INK_STRETCH_FROM = 70.0
    /** Where stretched ink ends up. */
    private const val INK_TARGET = 28.0
    /** Share of the page's darkest pixels whose level is read as the ink's (T98). */
    private const val INK_QUANTILE = 0.003

    /** The most saturation a kept paper tint may have, below [MatFilters]' cast limit so the filters still see a page. */
    private const val MAX_KEPT_SATURATION = 0.28

    /**
     * Coloured paper (T74). Light and paper are indistinguishable in one photo, so the tint of the paper is kept only
     * where it does not look like light: a warm cast (hue below 46 degrees: tungsten, candle, a lamp), a green or
     * cyan one up to 20 % saturation (an office tube) and anything under 8 % are taken for the light and neutralised, as
     * before; a tint in a dim photo (the paper's brightness below 45 %, a room in the evening) too. A yellow-green
     * paper, a pink one and a blue one are kept, never past [MAX_KEPT_SATURATION].
     *
     * [ratio] is the paper's colour divided by its brightest channel (R, G, B); [brightness] that channel over 255.
     * Returns the per-channel factors that put the kept tint back on white paper, or null for none.
     */
    internal fun paperTint(ratio: DoubleArray, brightness: Double): DoubleArray? {
        val low = ratio.min()
        val high = ratio.max()
        val saturation = if (high <= 0.0) 0.0 else 1.0 - low / high
        if (saturation < 0.08) return null
        val r = ratio[0] / high; val g = ratio[1] / high; val b = ratio[2] / high
        val chroma = 1.0 - min(r, min(g, b))
        val hue = when {
            r >= g && r >= b -> 60.0 * (((g - b) / chroma) % 6.0)
            g >= r && g >= b -> 60.0 * (((b - r) / chroma) + 2.0)
            else -> 60.0 * (((r - g) / chroma) + 4.0)
        }.let { if (it < 0.0) it + 360.0 else it }
        fun ramp(x: Double, from: Double, to: Double) = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
        val keep = when {
            hue < 46.0 -> 0.0
            hue in 80.0..195.0 && saturation < 0.20 -> 0.0
            hue in 195.0..250.0 -> ramp(saturation, 0.15, 0.22)
            else -> ramp(saturation, 0.08, 0.14)
        } * ramp(brightness, 0.45, 0.65)
        val k = min(keep, MAX_KEPT_SATURATION / saturation)
        if (k <= 0.01) return null
        return DoubleArray(3) { c -> 1.0 + k * (ratio[c] / high - 1.0) }
    }

    /** Enhances [rgb] and returns the result; see the class note for ownership. */
    fun apply(rgb: Mat): Mat {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U) return rgb
        val small = downscaled(rgb)
        val balanced = balanced(small)
        try {
            val page = MatFilters.paperFraction(balanced) >= MatFilters.DOCUMENT_PAPER_FRACTION
            return if (page || shadedPage(balanced)) enhancePage(rgb, small, balanced) else enhancePicture(rgb, small)
        } finally {
            small.release()
            balanced.release()
        }
    }

    /**
     * Whether [small] is a page of paper. Judged on a copy whose channels are scaled so their bright end reaches the same
     * level: paper in a dim room or under a coloured lamp is grey or tinted until then, and was taken for a picture.
     */
    internal fun isPage(small: Mat): Boolean {
        val probe = balanced(small)
        try {
            return MatFilters.paperFraction(probe) >= MatFilters.DOCUMENT_PAPER_FRACTION || shadedPage(probe)
        } finally {
            probe.release()
        }
    }

    /**
     * A page a large soft shadow (a hand, a phone, a lamp's edge) keeps from passing the global paper test (T123, F425): some
     * paper exists (at least [SHADED_RAW_MIN]) and after the local light is divided out nearly everything is paper
     * ([SHADED_NORMALISED_MIN]). Dividing out the local light also flattens colour, so a colourful photo with some white
     * in it (a wall, sky, a sheet of paper) passed both tests and was whitened like a page (R216): a page in shadow has
     * little strong colour, so more than [SHADED_COLOURFUL_MAX] of strongly coloured pixels rules it out.
     */
    internal fun shadedPage(balanced: Mat): Boolean =
        MatFilters.paperFraction(balanced) >= SHADED_RAW_MIN &&
            colourfulFraction(balanced) <= SHADED_COLOURFUL_MAX &&
            shadeTolerantFraction(balanced) >= SHADED_NORMALISED_MIN

    private const val SHADED_RAW_MIN = 0.15
    private const val SHADED_NORMALISED_MIN = 0.90
    /** Strong colour: saturation at least this (0..255), on a pixel at least this bright (so dark noise does not count). */
    private const val COLOURFUL_SATURATION = 100.0
    private const val COLOURFUL_MIN_VALUE = 64.0
    private const val SHADED_COLOURFUL_MAX = 0.20

    /** Share of [rgb] that is strongly coloured: highlighter and a small logo stay far below [SHADED_COLOURFUL_MAX]. */
    internal fun colourfulFraction(rgb: Mat): Double {
        val hsv = Mat()
        val mask = Mat()
        try {
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            Core.inRange(hsv, Scalar(0.0, COLOURFUL_SATURATION, COLOURFUL_MIN_VALUE), Scalar(180.0, 255.0, 255.0), mask)
            val total = mask.total()
            return if (total == 0L) 0.0 else Core.countNonZero(mask).toDouble() / total
        } finally {
            hsv.release()
            mask.release()
        }
    }

    /**
     * Share of paper after each pixel is divided by the closed (stroke-free) brightness around it: a page partly in a
     * hand's shadow still counts as a page, which the global test of [MatFilters.paperFraction] does not allow.
     */
    internal fun shadeTolerantFraction(balanced: Mat): Double {
        val closed = Mat()
        Imgproc.GaussianBlur(balanced, closed, Size(5.0, 5.0), 0.0)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(CLOSE_SIZE, CLOSE_SIZE))
        Imgproc.morphologyEx(closed, closed, Imgproc.MORPH_CLOSE, kernel)
        kernel.release()
        val flat = Mat()
        Core.divide(balanced, closed, flat, 235.0)
        closed.release()
        try { return MatFilters.paperFraction(flat) } finally { flat.release() }
    }

    /** A copy of [small] with each channel scaled so its 95th percentile is 235: the light's level and colour taken out. */
    private fun balanced(small: Mat): Mat {
        val probe = small.clone()
        val channels = ArrayList<Mat>()
        Core.split(probe, channels)
        val gains = channels.map { c -> 235.0 / percentile(c, 0.95).coerceAtLeast(16.0) }
        channels.forEach { it.release() }
        Core.multiply(probe, Scalar(gains[0], gains[1], gains[2]), probe)
        return probe
    }

    private fun downscaled(rgb: Mat): Mat {
        val scale = min(1.0, ESTIMATE_SIDE / max(rgb.cols(), rgb.rows()))
        val small = Mat()
        if (scale >= 1.0) rgb.copyTo(small)
        else Imgproc.resize(rgb, small, Size(rgb.cols() * scale, rgb.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
        return small
    }

    // ------------------------------------------------------------------ pages

    private fun enhancePage(rgb: Mat, small: Mat, balanced: Mat): Mat {
        val light = paperLight(small, balanced) ?: return enhancePicture(rgb, small)
        // The paper's colour and brightness before the light is divided out: a tint that is not the light's is put back at the end.
        val paperColour = Core.mean(light).`val`
        val tint = paperTint(doubleArrayOf(paperColour[0], paperColour[1], paperColour[2]), paperColour.take(3).max() / 255.0)
        // The estimate copy divided the same way, to read the ink level and the flat areas without a second downscale.
        val check = Mat()
        Core.divide(small, light, check, PAPER_TARGET)
        val gray = Mat()
        Imgproc.cvtColor(check, gray, Imgproc.COLOR_RGB2GRAY)
        check.release()
        val ink = percentile(gray, 0.01)
        // Divide the full-size page by the enlarged light map: paper → PAPER_TARGET in every channel.
        val big = Mat()
        Imgproc.resize(light, big, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        light.release()
        Core.divide(rgb, big, rgb, PAPER_TARGET)
        big.release()
        // Noise is read at full size: a downscaled copy averages it away.
        val noise = fullSizeNoise(rgb)
        if (noise > NOISE_LIMIT) smoothFlatAreas(rgb, gray)
        gray.release()
        if (ink > INK_STRETCH_FROM) stretchInk(rgb, ink)
        if (tint != null) Core.multiply(rgb, Scalar(tint[0], tint[1], tint[2]), rgb)
        return rgb
    }

    /**
     * Stains (T74b, R147): a coffee ring or a damp patch is paper that is darker and brown, so it was left out of the
     * paper estimate by the colour limit and stayed on the page. A wide area that passes every paper test except a
     * saturation up to [STAIN_MAX_SATURATION], whose edge is soft (a stain fades out; a logo, a stamp or a photo stops
     * short) joins [paper], so the light map follows it and it is divided out like a shadow. Works on the estimate copy.
     */
    private fun addStains(paper: Mat, bright: Mat, sat: Mat, hue: Mat, notDark: Mat, closed: Mat) {
        val tooColoured = Mat(); val candidate = Mat(); val gray = Mat(); val gx = Mat(); val gy = Mat(); val magnitude = Mat()
        val hard = Mat(); val labels = Mat(); val stats = Mat(); val centroids = Mat(); val inner = Mat(); val rim = Mat(); val part = Mat()
        try {
            Imgproc.threshold(sat, tooColoured, STAIN_MAX_SATURATION, 255.0, Imgproc.THRESH_BINARY_INV)
            Core.bitwise_and(bright, tooColoured, candidate)
            Core.bitwise_and(candidate, notDark, candidate)
            // T74c: only warm hues (brown, yellow: coffee, tea, damp, age), judged with the light's colour taken out. A
            // pale blue or green wash, a gradient banner, fades out just as softly but is printed on the page and stays.
            val warm = Mat()
            try {
                Core.inRange(hue, Scalar(STAIN_HUE_FROM), Scalar(STAIN_HUE_TO), warm)
                Core.bitwise_and(candidate, warm, candidate)
            } finally {
                warm.release()
            }
            val notPaper = Mat(); Core.bitwise_not(paper, notPaper); Core.bitwise_and(candidate, notPaper, candidate); notPaper.release()
            if (Core.countNonZero(candidate) < candidate.total() * STAIN_MIN_AREA) return
            Imgproc.cvtColor(closed, gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.Sobel(gray, gx, CvType.CV_32F, 1, 0); Imgproc.Sobel(gray, gy, CvType.CV_32F, 0, 1)
            Core.magnitude(gx, gy, magnitude)
            Imgproc.threshold(magnitude, hard, STAIN_HARD_EDGE, 255.0, Imgproc.THRESH_BINARY)
            hard.convertTo(hard, CvType.CV_8U)
            val widen = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
            try { Imgproc.dilate(hard, hard, widen) } finally { widen.release() }
            val count = Imgproc.connectedComponentsWithStats(candidate, labels, stats, centroids)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            for (label in 1 until count) {
                val area = stats.get(label, Imgproc.CC_STAT_AREA)[0]
                if (area < candidate.total() * STAIN_MIN_AREA) continue
                Core.compare(labels, Scalar(label.toDouble()), part, Core.CMP_EQ)
                Imgproc.erode(part, inner, kernel)
                Core.subtract(part, inner, rim)
                val rimPixels = Core.countNonZero(rim)
                if (rimPixels == 0) continue
                val onHardEdge = Mat(); Core.bitwise_and(rim, hard, onHardEdge)
                val share = Core.countNonZero(onHardEdge).toDouble() / rimPixels
                onHardEdge.release()
                if (share < STAIN_HARD_RIM_SHARE) Core.bitwise_or(paper, part, paper)
            }
            kernel.release()
        } finally {
            listOf(tooColoured, candidate, gray, gx, gy, magnitude, hard, labels, stats, centroids, inner, rim, part).forEach { it.release() }
        }
    }

    /**
     * The paper's light, per channel, on the estimate copy (8-bit, at least 1), or null when there is too little paper to
     * tell. Strokes are closed away first; then only pixels near the local paper brightness count, spread over the rest
     * by normalised blurring, so a coloured area or a photo on the page is lit like the paper around it.
     */
    private fun paperLight(small: Mat, balanced: Mat): Mat? {
        // Smoothed first: a close picks up the brightest specks of sensor noise, which made the light look brighter than
        // the paper on a dim, grainy page (and the paper came out grey).
        val closed = Mat()
        Imgproc.GaussianBlur(small, closed, Size(5.0, 5.0), 0.0)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(CLOSE_SIZE, CLOSE_SIZE))
        Imgproc.morphologyEx(closed, closed, Imgproc.MORPH_CLOSE, kernel)
        kernel.release()

        // Paper: as bright as the closed page around it, and not strongly coloured.
        val gray = Mat(); Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
        val closedGray = Mat(); Imgproc.cvtColor(closed, closedGray, Imgproc.COLOR_RGB2GRAY)
        val grayF = Mat(); gray.convertTo(grayF, CvType.CV_32F)
        val closedF = Mat(); closedGray.convertTo(closedF, CvType.CV_32F, PAPER_SHARE)
        val bright = Mat(); Core.compare(grayF, closedF, bright, Core.CMP_GE)
        // Colour is judged with the light's colour taken out: paper under a warm bulb is not "coloured".
        val hsv = Mat(); Imgproc.cvtColor(balanced, hsv, Imgproc.COLOR_RGB2HSV)
        val sat = Mat(); Core.extractChannel(hsv, sat, 1)
        val hue = Mat(); Core.extractChannel(hsv, hue, 0)
        val grey = Mat(); Imgproc.threshold(sat, grey, 70.0, 255.0, Imgproc.THRESH_BINARY_INV)
        val paper = Mat(); Core.bitwise_and(bright, grey, paper)
        val notDark = Mat(); Imgproc.threshold(gray, notDark, PAPER_FLOOR * percentile(gray, 0.9), 255.0, Imgproc.THRESH_BINARY)
        Core.bitwise_and(paper, notDark, paper)
        addStains(paper, bright, sat, hue, notDark, closed)
        listOf(gray, closedGray, grayF, closedF, bright, hsv, sat, hue, grey, notDark).forEach { it.release() }

        val paperPixels = Core.countNonZero(paper)
        if (paperPixels < small.total() * 0.2) { paper.release(); closed.release(); return null }

        // Normalised blur: Σ(closed · paper) / Σ(paper), per channel.
        val weight = Mat(); paper.convertTo(weight, CvType.CV_32F, 1.0 / 255.0)
        val wBlur = Mat(); Imgproc.GaussianBlur(weight, wBlur, Size(0.0, 0.0), LIGHT_SIGMA)
        val closedF3 = Mat(); closed.convertTo(closedF3, CvType.CV_32FC3)
        val weight3 = Mat(); Imgproc.cvtColor(weight, weight3, Imgproc.COLOR_GRAY2RGB)
        Core.multiply(closedF3, weight3, closedF3)
        // T98: inside a large coloured area (a chart, a photo, a logo wider than a few σ) the near estimate fades out. It is
        // blended, by its own weight, into a wide one (σ [LIGHT_WIDE_SIGMA]) instead of being switched to the page's overall
        // paper colour: under a hard shadow the overall colour left a block in the shade too dark and one in the light too
        // bright (13-20 CIE76 units off, `scan-bench enhance`), and the switch drew a rectangle inside the block.
        // The wide blurs run on a quarter-size copy (σ / 4) and are enlarged again: a σ of 30 at full estimate size is slow.
        val wideNum = wideBlur(closedF3)
        Imgproc.GaussianBlur(closedF3, closedF3, Size(0.0, 0.0), LIGHT_SIGMA)
        val wideW = wideBlur(weight)
        val wideW3 = Mat(); Imgproc.cvtColor(wideW, wideW3, Imgproc.COLOR_GRAY2RGB)
        Core.max(wideW3, Scalar(1e-3, 1e-3, 1e-3), wideW3)
        val wide = Mat(); Core.divide(wideNum, wideW3, wide)
        // light = (Σnear + c · wide) / (Σweight near + c): the near estimate wherever paper is close, the wide one deep inside.
        val wBlur3 = Mat(); Imgproc.cvtColor(wBlur, wBlur3, Imgproc.COLOR_GRAY2RGB)
        Core.scaleAdd(wide, LIGHT_BLEND, closedF3, closedF3)
        Core.add(wBlur3, Scalar(LIGHT_BLEND, LIGHT_BLEND, LIGHT_BLEND), wBlur3)
        val light = Mat(); Core.divide(closedF3, wBlur3, light)

        // Far from any paper even the wide estimate is weak: there it falls back to the page's overall paper colour.
        val overall = Core.mean(closed, paper)
        val weak = Mat(); Core.compare(wideW, Scalar(0.02), weak, Core.CMP_LT)
        light.setTo(overall, weak)
        listOf(wideNum, wideW, wideW3, wide).forEach { it.release() }
        // Never boost more than MAX_GAIN, never darken the paper.
        val floor = PAPER_TARGET / MAX_GAIN
        Core.max(light, Scalar(floor, floor, floor), light)
        Core.min(light, Scalar(255.0, 255.0, 255.0), light)
        val light8 = Mat(); light.convertTo(light8, CvType.CV_8UC3)

        listOf(paper, closed, weight, wBlur, closedF3, weight3, wBlur3, light, weak).forEach { it.release() }
        return light8
    }

    /**
     * Sensor noise at full size, in grey levels: the median absolute deviation of the luminance minus its 5 × 5 blur
     * (× 1.4826, the σ of Gaussian noise), over the bright pixels of a centre crop up to 512 px square. The median ignores
     * the few strokes, so a clean page reads about 0 and a dim, boosted one reads its real grain.
     */
    internal fun fullSizeNoise(rgb: Mat): Double {
        val side = min(512, min(rgb.cols(), rgb.rows()))
        if (side < 32) return 0.0
        val crop = rgb.submat((rgb.rows() - side) / 2, (rgb.rows() + side) / 2, (rgb.cols() - side) / 2, (rgb.cols() + side) / 2)
        val gray = Mat(); Imgproc.cvtColor(crop, gray, Imgproc.COLOR_RGB2GRAY)
        crop.release()
        val f = Mat(); gray.convertTo(f, CvType.CV_32F)
        val blur = Mat(); Imgproc.GaussianBlur(f, blur, Size(5.0, 5.0), 0.0)
        val hp = Mat(); Core.subtract(f, blur, hp)
        val g = ByteArray(side * side); gray.get(0, 0, g)
        val h = FloatArray(side * side); hp.get(0, 0, h)
        listOf(gray, f, blur, hp).forEach { it.release() }
        // The median of |high-pass| from a histogram in tenths of a grey level (no sorting).
        val bins = IntArray(1001)
        var count = 0
        for (i in h.indices) if ((g[i].toInt() and 0xFF) >= 120) { bins[(kotlin.math.abs(h[i]) * 10f).toInt().coerceAtMost(1000)]++; count++ }
        if (count < 500) return 0.0
        var seen = 0
        for (b in bins.indices) { seen += bins[b]; if (seen * 2 >= count) return 1.4826 * b / 10.0 }
        return 1.4826 * 100.0
    }

    /**
     * A 5 × 5 blur blended in where the page is flat (paper, not strokes): the flat map is made on the estimate copy
     * [smallGray] and enlarged, so letters keep their edges while the grain of a dim, boosted page is smoothed.
     *
     * The blend runs in horizontal strips of [stripRows] (T55-01): done on the whole page it kept a blurred copy and three
     * 16-bit copies alive together, about 400 MB above a 4600 × 3450 page. Each strip is blurred with the two original
     * rows above and below it, so the result is the same, pixel for pixel, as blurring the whole page at once.
     */
    internal fun smoothFlatAreas(rgb: Mat, smallGray: Mat, stripRows: Int = STRIP_ROWS) {
        val f = Mat(); smallGray.convertTo(f, CvType.CV_32F)
        val wide = Mat(); Imgproc.GaussianBlur(f, wide, Size(0.0, 0.0), 2.0)
        val edge = Mat(); Core.absdiff(f, wide, edge)
        // 1 on flat areas, falling to 0 within a few grey levels of difference, softened so no seam shows.
        val weight = Mat(); edge.convertTo(weight, CvType.CV_32F, -1.0 / 8.0, 1.0)
        Core.max(weight, Scalar(0.0), weight)
        Imgproc.GaussianBlur(weight, weight, Size(0.0, 0.0), 1.0)
        val weight8 = Mat(); weight.convertTo(weight8, CvType.CV_8U, 255.0)
        listOf(f, wide, edge, weight).forEach { it.release() }
        // One 8-bit channel at full size (16 MB at 4600 × 3450); enlarged once so the strips meet without a seam.
        val big = Mat(); Imgproc.resize(weight8, big, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        weight8.release()

        val rows = rgb.rows()
        val step = stripRows.coerceAtLeast(BLUR_REACH)
        // The original last rows of the strip above, kept before that strip is overwritten.
        var above: Mat? = null
        var y0 = 0
        while (y0 < rows) {
            val y1 = min(rows, y0 + step)
            val below = rgb.rowRange(y0, min(rows, y1 + BLUR_REACH))
            val input = Mat()
            if (above == null) below.copyTo(input) else Core.vconcat(listOf(above, below), input)
            below.release()
            val top = above?.rows() ?: 0
            val blurred = Mat(); Imgproc.GaussianBlur(input, blurred, Size(5.0, 5.0), 0.0)
            input.release()
            above?.release()
            above = rgb.rowRange(max(y0, y1 - BLUR_REACH), y1).clone()

            val strip = rgb.rowRange(y0, y1)
            val smooth = blurred.rowRange(top, top + (y1 - y0))
            val stripWeight = big.rowRange(y0, y1)
            // rgb = rgb + (smooth − rgb) · w, in 16 bits to keep the sign.
            val a = Mat(); strip.convertTo(a, CvType.CV_16SC3)
            val b = Mat(); smooth.convertTo(b, CvType.CV_16SC3)
            Core.subtract(b, a, b)
            val w3 = Mat(); Imgproc.cvtColor(stripWeight, w3, Imgproc.COLOR_GRAY2RGB)
            val w = Mat(); w3.convertTo(w, CvType.CV_16SC3)
            Core.multiply(b, w, b, 1.0 / 255.0)
            Core.add(a, b, a)
            a.convertTo(strip, CvType.CV_8UC3)
            listOf(strip, smooth, stripWeight, blurred, a, b, w3, w).forEach { it.release() }
            y0 = y1
        }
        above?.release()
        big.release()
    }

    /** σ of the luminance minus its 5 × 5 blur, on the flattest third of the picture (the paper between strokes). */
    internal fun flatNoise(gray: Mat): Double {
        val f = Mat(); gray.convertTo(f, CvType.CV_32F)
        val blur = Mat(); Imgproc.GaussianBlur(f, blur, Size(5.0, 5.0), 0.0)
        val hp = Mat(); Core.subtract(f, blur, hp)
        // Flat: far from strokes, where a wider blur hardly differs from the pixel.
        val wide = Mat(); Imgproc.GaussianBlur(f, wide, Size(0.0, 0.0), 3.0)
        val edge = Mat(); Core.absdiff(f, wide, edge)
        val flat = Mat(); Imgproc.threshold(edge, flat, 6.0, 255.0, Imgproc.THRESH_BINARY_INV)
        val flat8 = Mat(); flat.convertTo(flat8, CvType.CV_8U)
        val bright = Mat(); Imgproc.threshold(gray, bright, 150.0, 255.0, Imgproc.THRESH_BINARY)
        Core.bitwise_and(flat8, bright, flat8)
        val mean = MatOfDouble(); val std = MatOfDouble()
        val result = if (Core.countNonZero(flat8) < 200) 0.0 else { Core.meanStdDev(hp, mean, std, flat8); std.toArray()[0] }
        listOf(f, blur, hp, wide, edge, flat, flat8, bright, mean, std).forEach { it.release() }
        return result
    }

    // ------------------------------------------------------------------ pictures

    private fun enhancePicture(rgb: Mat, small: Mat): Mat {
        val gray = Mat(); Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
        val low = percentile(gray, 0.005)
        val high = percentile(gray, 0.995)
        val median = percentile(gray, 0.5)
        // White balance from the brightest tenth, gains capped so a sunset or a red wall is not turned grey.
        val brightMask = Mat(); Imgproc.threshold(gray, brightMask, percentile(gray, 0.9), 255.0, Imgproc.THRESH_BINARY)
        val bright = Core.mean(small, brightMask).`val`
        gray.release(); brightMask.release()
        val target = (bright[0] + bright[1] + bright[2]) / 3.0
        val gains = DoubleArray(3) { c -> if (bright[c] < 1.0) 1.0 else (target / bright[c]).coerceIn(0.85, 1.18) }
        // A gentle stretch (never more than doubling the range) and a lift for an underexposed picture.
        val black = min(low, 40.0)
        val white = max(high, black + 128.0).coerceAtMost(255.0)
        val gamma = if (median < 90.0) ((median - black) / (white - black)).coerceIn(0.05, 0.95).let { m -> (Math.log(0.42) / Math.log(m)).coerceIn(0.6, 1.0) } else 1.0
        if (black < 2.0 && white > 253.0 && gamma == 1.0 && gains.all { kotlin.math.abs(it - 1.0) < 0.02 }) return rgb
        val lut = Mat(1, 256, CvType.CV_8UC3)
        val data = ByteArray(256 * 3)
        for (v in 0 until 256) for (c in 0 until 3) {
            val balanced = (v * gains[c]).coerceIn(0.0, 255.0)
            val t = ((balanced - black) / (white - black)).coerceIn(0.0, 1.0).pow(gamma)
            data[v * 3 + c] = (t * 255.0 + 0.5).toInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, data)
        Core.LUT(rgb, lut, rgb)
        lut.release()
        return rgb
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Ink that stayed light (a hazy page) is stretched towards black. T98: in two parts, so colours are not thrown off.
     * The ink's level read on the averaged estimate copy ([ink], as before) blurs thin strokes into grey and reads them
     * lighter than they are; stretched per channel from there, a coloured area went 10-25 CIE76 units dark and too strong
     * (`scan-bench enhance`). So the per-channel stretch, which also gives a hazy colour its strength back, uses the
     * level of the solid stroke cores ([inkLevel]), and only near-neutral pixels (ink, pencil, paper) get the rest of
     * the old stretch ([MatFilters.onNeutralPixels]): ink ends where it did before.
     */
    private fun stretchInk(rgb: Mat, ink: Double) {
        val cores = inkLevel(rgb)
        var neutralInk = ink
        if (cores > INK_STRETCH_FROM) {
            applyLut(rgb, stretchLut(cores, PAPER_TARGET, INK_TARGET))
            neutralInk = stretched(ink, cores, PAPER_TARGET, INK_TARGET)
        }
        if (neutralInk <= INK_TARGET + 1.0) return
        val neutral = stretchLut(neutralInk, PAPER_TARGET, INK_TARGET)
        try {
            MatFilters.onNeutralPixels(rgb, neutral)
        } finally {
            neutral.release()
        }
    }

    /** A Gaussian blur of σ [LIGHT_WIDE_SIGMA] of [image] (float, estimate size), made on a quarter-size copy (T98). */
    private fun wideBlur(image: Mat): Mat {
        val small = Mat(); val out = Mat()
        try {
            Imgproc.resize(image, small, Size(max(1.0, image.cols() / 4.0), max(1.0, image.rows() / 4.0)), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(0.0, 0.0), LIGHT_WIDE_SIGMA / 4.0)
            Imgproc.resize(small, out, image.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            return out
        } finally {
            small.release()
        }
    }

    /** Where [stretchLut] sends the level [v]. */
    private fun stretched(v: Double, ink: Double, paper: Double, inkTarget: Double): Double = when {
        v >= paper -> v
        v <= ink -> v * inkTarget / ink
        else -> inkTarget + (v - ink) * (paper - inkTarget) / (paper - ink)
    }

    /** Maps [ink] to [inkTarget] and [paper] to itself, linearly between; brighter than paper unchanged. */
    private fun stretchLut(ink: Double, paper: Double, inkTarget: Double): Mat {
        val lut = Mat(1, 256, CvType.CV_8U)
        val data = ByteArray(256) { v ->
            val out = when {
                v >= paper -> v.toDouble()
                v <= ink -> v * inkTarget / ink
                else -> inkTarget + (v - ink) * (paper - inkTarget) / (paper - ink)
            }
            (out + 0.5).toInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, data)
        return lut
    }

    private fun applyLut(rgb: Mat, lut: Mat) {
        Core.LUT(rgb, lut, rgb)
        lut.release()
    }

    /**
     * The ink's grey level: the [INK_QUANTILE] level of [rgb], read on a copy at most [ESTIMATE_SIDE] long sampled with
     * nearest neighbours (T98). Solid stroke cores, not blurred edges: a soft but unhazed page no longer reads as hazy.
     */
    private fun inkLevel(rgb: Mat): Double {
        val scale = min(1.0, ESTIMATE_SIDE / max(rgb.cols(), rgb.rows()))
        val sampled = Mat(); val gray = Mat()
        try {
            Imgproc.resize(rgb, sampled, Size(rgb.cols() * scale, rgb.rows() * scale), 0.0, 0.0, Imgproc.INTER_NEAREST)
            Imgproc.cvtColor(sampled, gray, Imgproc.COLOR_RGB2GRAY)
            return percentile(gray, INK_QUANTILE)
        } finally {
            sampled.release(); gray.release()
        }
    }

    /** The grey level below which a share [q] (0..1) of [gray]'s pixels lie. */
    internal fun percentile(gray: Mat, q: Double): Double {
        val hist = IntArray(256)
        val bytes = ByteArray(gray.total().toInt())
        gray.get(0, 0, bytes)
        for (b in bytes) hist[b.toInt() and 0xFF]++
        val wanted = (q * bytes.size).toLong()
        var seen = 0L
        for (v in 0 until 256) {
            seen += hist[v]
            if (seen > wanted) return v.toDouble()
        }
        return 255.0
    }
}
