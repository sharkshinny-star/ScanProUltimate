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
    private const val FAR_BLEND = 0.02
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
    /**
     * R331 (2026-12-17, the owner's choice after an A/B on their own photos): the toe of the ink stretch, as a share of
     * the way from paper down to the ink. Tones in it keep their level (slope 1), so the grain of the paper is no longer
     * multiplied by the stretch (about 1.9 times for ink at 130); the ink still ends at [INK_TARGET]. 0 is the old
     * linear stretch. On the desktop bench (`scan-bench fidelity`, 70 photos) paper grain 1.37 -> 0.66, handwriting
     * grain 2.06 -> 0.63, halo p99 5.7 -> 3.6 (owner photos 7.9 -> 2.4), ink as dark; 0.25 and 0.3 gave the same grain
     * with harder edges and lighter strokes (`natural`). Cost: a hazy coloured page gets a little less colour back
     * (the synthetic low_contrast scene's colour error 1.9 -> 8.3), and a pale paper edge can fade into the white.
     */
    internal const val INK_STRETCH_TOE = 0.2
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

    /** What [apply] found on a page (stage 2c, F445): read by `scripts/scan-bench` (mode `stage2`), never by the app. */
    internal class Probe {
        var page = false
        var glareCells = 0
        var glareLift = 0.0
        var ghostShare = 0.0
        var ghostDepth = 0.0
        var ghostLifted = false
        var usualPaper = 0.0
        var ghostStep = 0.0
        var paperShare = 0.0
        var printDepth = 0.0
        var ghostSharp = false
        var ghostSharpShare = 0.0
    }

    /**
     * Enhances [rgb] and returns the result; see the class note for ownership. [glare] and [showThrough] switch the
     * stage 2c steps (glare is off by default since R221: it could fire on grey content; show-through is on by default again after F461's narrowing and the bench check recorded with this change; the bench and tests switch either), [probe] records what they found.
     */
    fun apply(rgb: Mat, glare: Boolean = false, showThrough: Boolean = SHOW_THROUGH_DEFAULT, probe: Probe? = null): Mat {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U) return rgb
        val small = downscaled(rgb)
        val balanced = balanced(small)
        try {
            val page = MatFilters.paperFraction(balanced) >= MatFilters.DOCUMENT_PAPER_FRACTION
            probe?.page = page || shadedPage(balanced)
            if (!page && !shadedPage(balanced)) return enhancePicture(rgb, small)
            // Show-through is looked for only on a page that is nearly all paper once its light is divided out.
            val paper = if (showThrough) shadeTolerantFraction(balanced) else 0.0
            probe?.paperShare = paper
            return enhancePage(rgb, small, balanced, glare, showThrough && paper >= GHOST_PAGE_PAPER, probe)
        } finally {
            small.release()
            balanced.release()
        }
    }

    /**
     * F514: whether the photo as taken ([rgb], full size) is a picture rather than a page, the same test [apply] makes.
     * Auto Clean after Enhance asks this of the photo before it was enhanced: a dark photo of a patterned bedsheet,
     * brightened by Enhance, had light patches that passed for paper and got the page treatment (ink stretch, sharpen),
     * which made it harsh, grainy and over-coloured.
     */
    internal fun looksLikePicture(rgb: Mat): Boolean {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U) return false
        val small = downscaled(rgb)
        try { return !isPage(small) } finally { small.release() }
    }

    /**
     * Whether [rgb] is a sheet that fills the picture: a page, with paper along most of its edges. Enhance photo asks this
     * instead of [looksLikePicture] (2026-12-22): it is given whole photos and screenshots, and a door, a pale wall or a
     * desk with a sheet on it passed for a page and was washed to white. Nothing here was cut out by the scanner.
     */
    internal fun sheetFillsFrame(rgb: Mat): Boolean {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U) return false
        val small = downscaled(rgb)
        val probe = balanced(small)
        try {
            if (!isPage(small)) return false
            val w = probe.cols(); val h = probe.rows()
            val bytes = ByteArray(w * h * 3); probe.get(0, 0, bytes)
            val rim = max(1, (min(w, h) * RIM_SHARE).toInt())
            var paper = 0; var all = 0
            for (y in 0 until h) for (x in 0 until w) {
                if (x in rim until w - rim && y in rim until h - rim) continue
                val at = (y * w + x) * 3
                val r = bytes[at].toInt() and 0xFF; val g = bytes[at + 1].toInt() and 0xFF; val b = bytes[at + 2].toInt() and 0xFF
                val hi = max(r, max(g, b)); val lo = min(r, min(g, b))
                all++
                if (hi >= RIM_MIN_VALUE && (hi - lo) * 255 < hi * RIM_MAX_SATURATION) paper++
            }
            return paper >= all * RIM_MIN_PAPER
        } finally {
            small.release(); probe.release()
        }
    }

    private const val RIM_SHARE = 0.08
    private const val RIM_MIN_VALUE = 150
    private const val RIM_MAX_SATURATION = 45
    private const val RIM_MIN_PAPER = 0.65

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

    /**
     * F639: whether Enhance flattens [rgb] (the photo before Enhance, full size) as a page and the page has little strong
     * colour, so a named filter may skip its own second light division. On colourful pages (posters, brochures) the
     * second division is kept: skipping it left dark rings round the text there (pipeline audit, 2026-12-16).
     */
    internal fun flattensCleanly(rgb: Mat): Boolean {
        if (rgb.empty() || rgb.channels() != 3 || rgb.depth() != CvType.CV_8U) return false
        val small = downscaled(rgb)
        val probe = balanced(small)
        try {
            val page = MatFilters.paperFraction(probe) >= MatFilters.DOCUMENT_PAPER_FRACTION || shadedPage(probe)
            return page && colourfulFraction(probe) <= SKIP_FLATTEN_COLOURFUL_MAX
        } finally {
            small.release()
            probe.release()
        }
    }

    /** F639: the most strongly coloured share a page may have for the named filter to skip its second light division. */
    internal const val SKIP_FLATTEN_COLOURFUL_MAX = 0.06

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
     * Dark text is not counted against the page (R226): the share is of the pixels that are not ink, so a page dense
     * with text whose paper scores about 0.81 is still a page. Ink is only set aside up to [SHADED_INK_MAX] of the
     * picture, so a grey photo with large dark areas is not lifted into a page this way.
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
        val gray = Mat()
        val ink = Mat()
        try {
            Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.threshold(gray, ink, SHADED_INK_LEVEL, 255.0, Imgproc.THRESH_BINARY_INV)
            val inkShare = if (gray.total() == 0L) 0.0 else Core.countNonZero(ink).toDouble() / gray.total()
            val paper = MatFilters.paperFraction(flat)
            return if (inkShare > SHADED_INK_MAX) paper else min(1.0, paper / (1.0 - inkShare))
        } finally {
            flat.release()
            gray.release()
            ink.release()
        }
    }

    /** Normalised level below which a pixel is dark text (0.6 of the paper's 235), for [shadeTolerantFraction]. */
    private const val SHADED_INK_LEVEL = 141.0
    private const val SHADED_INK_MAX = 0.30

    /** A copy of [small] with each channel scaled so its 95th percentile is 235: the light's level and colour taken out. */
    internal fun balanced(small: Mat): Mat {
        val probe = small.clone()
        val channels = ArrayList<Mat>()
        Core.split(probe, channels)
        val gains = channels.map { c -> 235.0 / percentile(c, 0.95).coerceAtLeast(16.0) }
        channels.forEach { it.release() }
        Core.multiply(probe, Scalar(gains[0], gains[1], gains[2]), probe)
        return probe
    }

    internal fun downscaled(rgb: Mat): Mat {
        val scale = min(1.0, ESTIMATE_SIDE / max(rgb.cols(), rgb.rows()))
        val small = Mat()
        if (scale >= 1.0) rgb.copyTo(small)
        else Imgproc.resize(rgb, small, Size(rgb.cols() * scale, rgb.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
        return small
    }

    // ------------------------------------------------------------------ pages

    private fun enhancePage(rgb: Mat, small: Mat, balanced: Mat, glare: Boolean, showThrough: Boolean, probe: Probe?): Mat {
        val light = paperLight(small, balanced) ?: return enhancePicture(rgb, small)
        // The paper's colour and brightness before the light is divided out: a tint that is not the light's is put back at the end.
        val paperColour = Core.mean(light).`val`
        val tint = paperTint(doubleArrayOf(paperColour[0], paperColour[1], paperColour[2]), paperColour.take(3).max() / 255.0)
        // The estimate copy divided the same way, to read the ink level and the flat areas without a second downscale.
        val check = Mat()
        Core.divide(small, light, check, PAPER_TARGET)
        val gray = Mat()
        Imgproc.cvtColor(check, gray, Imgproc.COLOR_RGB2GRAY)
        var spread = if (showThrough || glare) channelSpread(check) else null
        check.release()
        val ink = percentile(gray, 0.01)
        // Stage 2c: the light's own brightness, before it is divided out (glare shows as paper at the sensor's limit).
        val lightGray = if (glare) Mat().also { Imgproc.cvtColor(light, it, Imgproc.COLOR_RGB2GRAY) } else null
        // Divide the full-size page by the enlarged light map: paper → PAPER_TARGET in every channel.
        val big = Mat()
        Imgproc.resize(light, big, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        light.release()
        Core.divide(rgb, big, rgb, PAPER_TARGET)
        big.release()
        if (glare || showThrough) {
            var sample = nearestGray(rgb, small.size())
            var marksGray = gray
            try {
                val grid = if (lightGray != null) glareGrid(sample, lightGray, probe, spread) else null
                if (grid != null) {
                    try {
                        liftGlare(rgb, grid)
                        // The page changed under the glare: show-through is judged on the corrected page. The estimate
                        // copies are corrected the same way rather than read again from the full-size page.
                        sample.release(); sample = nearestGray(rgb, small.size())
                        if (showThrough && spread != null) {
                            marksGray = unGlare(gray, grid, PAPER_TARGET)
                            val corrected = unGlare(spread, grid, 0.0); spread.release(); spread = corrected
                        }
                    } finally {
                        grid.release()
                    }
                }
                val neutral = if (showThrough) spread else null
                if (neutral != null) ghosts(marksGray, neutral, sample, probe)?.let { found ->
                    try { liftGhosts(rgb, found, neutral) } finally { found.zone.release() }
                    probe?.ghostLifted = true
                }
            } finally {
                sample.release(); lightGray?.release(); spread?.release()
                if (marksGray !== gray) marksGray.release()
            }
        }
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
     * [printed] (255) marks areas already known to be a photo or a block: they are never read as paper.
     */
    internal fun paperLight(small: Mat, balanced: Mat, printed: Mat? = null): Mat? {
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
        addDeepShadows(paper, bright, grey, gray, closedGray)
        dropTexturedAreas(paper, gray, closedGray)
        if (printed != null) paper.setTo(Scalar(0.0), printed)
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
        val overall = Core.mean(closed, paper)
        if (printed != null) {
            // Deep inside a large photo the overall paper colour fades in: switched to, it drew a line across the photo.
            Core.add(wideNum, Scalar(overall.`val`[0] * FAR_BLEND, overall.`val`[1] * FAR_BLEND, overall.`val`[2] * FAR_BLEND), wideNum)
            Core.add(wideW3, Scalar(FAR_BLEND, FAR_BLEND, FAR_BLEND), wideW3)
        }
        val wide = Mat(); Core.divide(wideNum, wideW3, wide)
        // light = (Σnear + c · wide) / (Σweight near + c): the near estimate wherever paper is close, the wide one deep inside.
        val wBlur3 = Mat(); Imgproc.cvtColor(wBlur, wBlur3, Imgproc.COLOR_GRAY2RGB)
        Core.scaleAdd(wide, LIGHT_BLEND, closedF3, closedF3)
        Core.add(wBlur3, Scalar(LIGHT_BLEND, LIGHT_BLEND, LIGHT_BLEND), wBlur3)
        val light = Mat(); Core.divide(closedF3, wBlur3, light)

        // Far from any paper even the wide estimate is weak: there it falls back to the page's overall paper colour.
        val weak = Mat()
        if (printed == null) { Core.compare(wideW, Scalar(0.02), weak, Core.CMP_LT); light.setTo(overall, weak) }
        listOf(wideNum, wideW, wideW3, wide).forEach { it.release() }
        keepHardEdges(light, closed, paper)
        // Never boost more than MAX_GAIN, never darken the paper.
        val floor = PAPER_TARGET / MAX_GAIN
        Core.max(light, Scalar(floor, floor, floor), light)
        Core.min(light, Scalar(255.0, 255.0, 255.0), light)
        val light8 = Mat(); light.convertTo(light8, CvType.CV_8UC3)

        listOf(paper, closed, weight, wBlur, closedF3, weight3, wBlur3, light, weak).forEach { it.release() }
        return light8
    }

    /**
     * Grey photos and textures on a page (R225): their lighter pixels pass every paper test (grey, as bright as the closed
     * page around them, above the floor), so the light map followed the photo and dividing by it washed the photo out
     * (a grey block at 40 to 90 came out near 200). Text is two-toned (paper near the closed level, ink well below it,
     * few tones between); a photo or a texture is full of in-between or dark tones and has much less paper. Where, around a
     * pixel, less than [TEXTURE_PAPER_MAX] of the tones are paper-toned and either more than [TEXTURE_MID_MIN] are in
     * between or more than [TEXTURE_INK_MIN] are ink-dark, the pixel
     * is not used for the light; the light there comes from the paper around, so the photo keeps its tones.
     */
    private fun dropTexturedAreas(paper: Mat, gray: Mat, closedGray: Mat) {
        val g = Mat(); gray.convertTo(g, CvType.CV_32F)
        val c = Mat(); closedGray.convertTo(c, CvType.CV_32F)
        Core.max(c, Scalar(1.0), c)
        val ratio = Mat(); Core.divide(g, c, ratio)
        val paperTone = Mat(); Imgproc.threshold(ratio, paperTone, DEEP_PAPER_RATIO, 1.0, Imgproc.THRESH_BINARY)
        val notInk = Mat(); Imgproc.threshold(ratio, notInk, DEEP_INK_RATIO, 1.0, Imgproc.THRESH_BINARY)
        val mid = Mat(); Core.subtract(notInk, paperTone, mid)
        val window = Size(TEXTURE_WINDOW, TEXTURE_WINDOW)
        Imgproc.blur(mid, mid, window)
        Imgproc.blur(paperTone, paperTone, window)
        Imgproc.blur(notInk, notInk, window)
        val manyMid = Mat(); Imgproc.threshold(mid, manyMid, TEXTURE_MID_MIN, 255.0, Imgproc.THRESH_BINARY)
        // Many dark tones with little paper is a dark picture too: text, even bold, keeps paper between its strokes, and if a
        // heading is caught its light comes from the paper around it, which is the same paper.
        val mostlyDark = Mat(); Imgproc.threshold(notInk, mostlyDark, 1.0 - TEXTURE_INK_MIN, 255.0, Imgproc.THRESH_BINARY_INV)
        Core.bitwise_or(manyMid, mostlyDark, manyMid)
        val littlePaper = Mat(); Imgproc.threshold(paperTone, littlePaper, TEXTURE_PAPER_MAX, 255.0, Imgproc.THRESH_BINARY_INV)
        val textured = Mat(); Core.bitwise_and(manyMid, littlePaper, textured)
        val textured8 = Mat(); textured.convertTo(textured8, CvType.CV_8U)
        Core.bitwise_not(textured8, textured8)
        Core.bitwise_and(paper, textured8, paper)
        listOf(g, c, ratio, paperTone, notInk, mid, manyMid, mostlyDark, littlePaper, textured, textured8).forEach { it.release() }
    }

    /** Textured areas: window (estimate pixels) and the shares of in-between and paper tones that mark a photo or texture. */
    private const val TEXTURE_WINDOW = 31.0
    private const val TEXTURE_MID_MIN = 0.15
    private const val TEXTURE_INK_MIN = 0.30
    private const val TEXTURE_PAPER_MAX = 0.60

    /**
     * Deep shadows (P2-8 step 4): paper under a shadow darker than [PAPER_FLOOR] of the page's level was never counted as
     * paper (the floor keeps a black area from being taken for paper), so the shadow stayed. A large area whose closed
     * (stroke-free) level is under the floor but not near black joins [paper] only when it carries text: between
     * [DEEP_INK_MIN] and [DEEP_INK_MAX] of it is ink, clearly darker than the paper around it. A solid dark block or a blank
     * dark area has no such marks, and a photo or texture has too many in-between tones, so they are left alone; only the
     * area's grey, locally bright pixels are added, as for lit paper.
     */
    private fun addDeepShadows(paper: Mat, bright: Mat, grey: Mat, gray: Mat, closedGray: Mat) {
        val level = percentile(closedGray, 0.9)
        val candidate = Mat(); Core.inRange(closedGray, Scalar(max(DEEP_MIN_LEVEL * level, 255.0 / MAX_GAIN)), Scalar(PAPER_FLOOR * level), candidate)
        val labels = Mat(); val stats = Mat(); val centroids = Mat()
        val count = Imgproc.connectedComponentsWithStats(candidate, labels, stats, centroids, 8, CvType.CV_32S)
        try {
            if (count <= 1) return
            val minArea = DEEP_MIN_AREA * gray.total()
            val big = (1 until count).filter { stats.get(it, Imgproc.CC_STAT_AREA)[0] >= minArea }
            if (big.isEmpty()) return
            val n = gray.total().toInt()
            val lab = IntArray(n).also { labels.get(0, 0, it) }
            val g = ByteArray(n).also { gray.get(0, 0, it) }
            val c = ByteArray(n).also { closedGray.get(0, 0, it) }
            val area = IntArray(count); val ink = IntArray(count); val pap = IntArray(count); val mid = IntArray(count)
            for (i in 0 until n) {
                val l = lab[i]
                if (l == 0) continue
                area[l]++
                val gv = g[i].toInt() and 0xFF; val cv = c[i].toInt() and 0xFF
                if (gv < DEEP_INK_RATIO * cv) ink[l]++ else if (gv >= DEEP_PAPER_RATIO * cv) pap[l]++ else mid[l]++
            }
            // Text is two-toned: mostly paper near the closed level, some ink well below it, few tones between. A photo,
            // a texture or a dark print has many in-between tones and much less paper (measured on the 112 DocScanner
            // dev pages: text areas are at least 0.84 paper and at most 0.12 between; textured dark blocks 0.38 to 0.55
            // paper and 0.25 to 0.37 between).
            val keep = big.filter {
                val a = area[it].toDouble()
                ink[it] / a in DEEP_INK_MIN..DEEP_INK_MAX && pap[it] / a >= DEEP_PAPER_MIN && mid[it] / a <= DEEP_MID_MAX
            }.toSet()
            if (keep.isEmpty()) return
            val mask = ByteArray(n) { if (lab[it] in keep) -1 else 0 }
            val region = Mat(gray.size(), CvType.CV_8U).also { it.put(0, 0, mask) }
            Core.bitwise_and(region, bright, region)
            Core.bitwise_and(region, grey, region)
            Core.bitwise_or(paper, region, paper)
            region.release()
        } finally {
            listOf(candidate, labels, stats, centroids).forEach { it.release() }
        }
    }

    /** Deep-shadow paper: closed level above this share of the page's (not near black), area, and the ink share range. */
    private const val DEEP_MIN_LEVEL = 0.10
    private const val DEEP_MIN_AREA = 0.03
    private const val DEEP_INK_RATIO = 0.6
    private const val DEEP_INK_MIN = 0.01
    private const val DEEP_INK_MAX = 0.45
    /** A pixel at least this share of the closed level is paper; the area must be this much paper, and this little between. */
    private const val DEEP_PAPER_RATIO = 0.85
    private const val DEEP_PAPER_MIN = 0.75
    private const val DEEP_MID_MAX = 0.20

    /**
     * Hard shadow edges (P2-8 step 4): the blurred estimate spreads a shadow's sharp edge over a few σ, so the paper just
     * inside the shadow was divided by light from the lit side and kept a dark band. On paper pixels where the closed page
     * (stroke-free, and a close keeps a straight edge where it is) is far from the estimate, the closed value itself is the
     * light. Uniform paper, where the two agree within [EDGE_FROM], is left exactly as before; coloured areas and photos are
     * not paper, so they are never touched.
     */
    private fun keepHardEdges(light: Mat, closed: Mat, paper: Mat) {
        val closedF = Mat(); closed.convertTo(closedF, CvType.CV_32FC3)
        val lightGray = Mat(); Imgproc.cvtColor(light, lightGray, Imgproc.COLOR_RGB2GRAY)
        val closedGray = Mat(); Imgproc.cvtColor(closedF, closedGray, Imgproc.COLOR_RGB2GRAY)
        // |closed − light| / light, then a ramp from EDGE_FROM to EDGE_FULL, only on paper.
        val dev = Mat(); Core.absdiff(closedGray, lightGray, dev)
        Core.max(lightGray, Scalar(1.0), lightGray)
        Core.divide(dev, lightGray, dev)
        val w = Mat(); Core.subtract(dev, Scalar(EDGE_FROM), w)
        Core.multiply(w, Scalar(1.0 / (EDGE_FULL - EDGE_FROM)), w)
        Core.min(w, Scalar(1.0), w); Core.max(w, Scalar(0.0), w)
        val paperF = Mat(); paper.convertTo(paperF, CvType.CV_32F, 1.0 / 255.0)
        Core.multiply(w, paperF, w)
        val w3 = Mat(); Imgproc.cvtColor(w, w3, Imgproc.COLOR_GRAY2RGB)
        // light += w · (closed − light)
        val diff = Mat(); Core.subtract(closedF, light, diff)
        Core.multiply(diff, w3, diff)
        Core.add(light, diff, light)
        listOf(closedF, lightGray, closedGray, dev, w, paperF, w3, diff).forEach { it.release() }
    }

    private const val EDGE_FROM = 0.06
    private const val EDGE_FULL = 0.12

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

    // ------------------------------------------------------------------ stage 2c: glare and show-through (R150, F445)

    /** Glare: cells along the long side of the estimate copy. */
    private const val GLARE_CELLS = 24
    /** A sample darker than this share of the paper is a mark; a cell with at least [GLARE_MIN_MARKS] of them has ink to read. */
    private const val GLARE_MARK = 0.80
    private const val GLARE_MIN_MARKS = 0.02
    /** The share of a cell's samples whose level is read as its ink. */
    private const val GLARE_INK_QUANTILE = 0.01
    /** Ink lifted by at least this share of the ink-to-paper range is washed out; no more than [GLARE_MAX] is taken out. */
    private const val GLARE_MIN_LIFT = 0.15
    private const val GLARE_MAX = 0.6
    /**
     * Paper (grey, 0..255, before the light is divided out) at the sensor's limit, on a page whose usual paper is no brighter
     * than [GLARE_HEADROOM]: a page exposed near white everywhere gives no sign of glare.
     */
    private const val GLARE_CLIPPED = 250.0
    private const val GLARE_HEADROOM = 235.0
    /** A glare region has at least this many cells, and at least [GLARE_NORMAL_SHARE] of the ink cells are lifted less than [GLARE_NORMAL_LIFT]. */
    private const val GLARE_MIN_CELLS = 3
    private const val GLARE_NORMAL_SHARE = 0.25
    private const val GLARE_NORMAL_LIFT = 0.08
    /** R221: the page's usual ink is at most this share of the paper (real ink, not pencil), and the marks of a glare cell are neutral (channel spread, 0..255): coloured blocks under a lamp are not glare. */
    private const val GLARE_REAL_INK = 0.55
    private const val GLARE_NEUTRAL_SPREAD = 24.0
    /**
     * Show-through is only looked for on a page at least this much paper once its light is divided out
     * ([shadeTolerantFraction]): on a page with large pictures their pale areas cannot be told from the back page's print
     * (brochures, bench F445), so nothing is lifted.
     */
    private const val GHOST_PAGE_PAPER = 0.85
    /** Show-through: print is darker than [GHOST_DARK] of the paper; a pale mark lies between [GHOST_PALE] and the paper. */
    private const val GHOST_DARK = 0.70
    private const val GHOST_PALE = 0.80
    /** A pale mark is at least this many levels below the paper closed around it, on paper at least [GHOST_PAPER] of the target. */
    private const val GHOST_MIN_STEP = 4.0
    private const val GHOST_PAPER = 0.95
    /** Clear paper is flat: once closed, within [GHOST_FLAT] levels of its own blur of σ [GHOST_FLAT_SIGMA] (estimate pixels). */
    private const val GHOST_FLAT = 3.0
    private const val GHOST_FLAT_SIGMA = 4.0
    /** ... and at least this many times the grain of the paper around it, so sensor noise on a dim page is not taken for marks. */
    private const val GHOST_NOISE_STEPS = 3.0
    /** Pale marks clear of print must cover this share of the paper clear of print before anything is lifted. */
    private const val GHOST_MIN_SHARE = 0.03
    /**
     * The marks' depth (share of the paper, read at full size) taken as the ghost's. Deeper than [GHOST_MAX_DEPTH] is taken
     * for real content: show-through seen by reflected light is a few per cent to about 15 % darker than the paper, and the
     * bench's 13 % ghost reads 0.06 here (its soft edges count too).
     */
    private const val GHOST_QUANTILE = 0.8
    private const val GHOST_MAX_DEPTH = 0.12
    /** P2-8 stage 2c: the show-through lift is on by default (bench: 0 of 112 DocScanner photos lose local contrast, 6 gain). The glare step stays off: it has not been shown safe on real photos. */
    const val SHOW_THROUGH_DEFAULT = true

    private const val GHOST_MIN_DEPTH = 0.065
    /** The front's print (the darkest [GHOST_PRINT_QUANTILE] of the page) is at least [GHOST_PRINT_MIN] deep and [GHOST_PRINT_RATIO] times the marks. */
    private const val GHOST_PRINT_QUANTILE = 0.01
    private const val GHOST_PRINT_MIN = 0.45
    private const val GHOST_PRINT_RATIO = 3.0
    /** The lift fades out over this much more depth, so print's soft edges keep their shape. */
    private const val GHOST_KNEE = 0.05
    /** Channel spread (0..255) under which a pale mark is neutral (a highlighter or a coloured print is not show-through). */
    private const val GHOST_NEUTRAL_SPREAD = 16.0
    /** Channel spread under which a pixel of the clear paper is lifted (the full-strength limit of the filters' neutral weight). */
    private const val GHOST_LIFT_SPREAD = 24.0
    /** R221: a mark edge is sharp when its gradient (levels per pixel) exceeds [GHOST_SHARP] of the marks' peak depth; more than [GHOST_MAX_SHARP] of the marks sharp is pencil or print, not show-through. The lift reaches [GHOST_ZONE_GROW] pixels around the marks. */
    private const val GHOST_SHARP = 0.35
    private const val GHOST_MAX_SHARP = 0.30
    private const val GHOST_ZONE_GROW = 7.0

    /** Grey of [rgb] sampled with nearest neighbours at [size]: single full-size pixels, so stroke cores keep their level. */
    private fun nearestGray(rgb: Mat, size: Size): Mat {
        val sampled = Mat(); val gray = Mat()
        try {
            Imgproc.resize(rgb, sampled, size, 0.0, 0.0, Imgproc.INTER_NEAREST)
            Imgproc.cvtColor(sampled, gray, Imgproc.COLOR_RGB2GRAY)
            return gray
        } finally {
            sampled.release()
        }
    }

    /** Largest minus smallest channel of [rgb], 8-bit, one channel. */
    private fun channelSpread(rgb: Mat): Mat {
        val hi = Mat(); val lo = Mat(); val c = Mat()
        try {
            Core.extractChannel(rgb, hi, 0); hi.copyTo(lo)
            for (k in 1..2) { Core.extractChannel(rgb, c, k); Core.max(hi, c, hi); Core.min(lo, c, lo) }
            Core.subtract(hi, lo, hi)
            return hi
        } finally {
            lo.release(); c.release()
        }
    }

    /**
     * Glare (R150, F445). A glossy page or a lamp's reflection adds light on top of the page (seen = albedo × light + glare),
     * so once the light is divided out the ink under it is lifted towards the paper: n = 245 × (r × (1 − g) + g), r being
     * the ink's share of the paper and g the glare's share of the paper's brightness there. On a grid of cells the ink is
     * read from full-size samples ([sample], nearest neighbours, so thin strokes keep their cores) and compared with the
     * page's own ink. Only where both signs agree, ink lifted by at least [GLARE_MIN_LIFT] and paper at the sensor's
     * limit ([lightGray]) on a page whose usual paper is not, over a region of [GLARE_MIN_CELLS] cells or more, while most
     * of the page's ink is not lifted, is g returned (estimate size, float, 0 elsewhere); otherwise null. Lighter ink alone
     * is never enough: thin strokes, faded print and a camera's tone curve in bright light all look like it (bench, F445).
     */
    internal fun glareGrid(sample: Mat, lightGray: Mat, probe: Probe?, spread: Mat? = null): Mat? {
        val cols = sample.cols(); val rows = sample.rows()
        val cell = max(8, (max(cols, rows) + GLARE_CELLS - 1) / GLARE_CELLS)
        val gx = (cols + cell - 1) / cell; val gy = (rows + cell - 1) / cell
        val n = gx * gy
        val s = ByteArray(cols * rows); sample.get(0, 0, s)
        val l = ByteArray(cols * rows); lightGray.get(0, 0, l)
        val c = spread?.let { m -> ByteArray(cols * rows).also { m.get(0, 0, it) } }
        val colour = DoubleArray(gx * gy)
        val inkLevel = DoubleArray(n) { -1.0 }
        val paper = DoubleArray(n)
        val markLimit = (GLARE_MARK * PAPER_TARGET).toInt()
        val hist = IntArray(256)
        for (cy in 0 until gy) for (cx in 0 until gx) {
            hist.fill(0)
            var count = 0; var marks = 0; var lightSum = 0L; var markSpread = 0L
            for (y in cy * cell until min(rows, (cy + 1) * cell)) for (x in cx * cell until min(cols, (cx + 1) * cell)) {
                val v = s[y * cols + x].toInt() and 0xFF
                hist[v]++; count++
                if (v < markLimit) { marks++; if (c != null) markSpread += c[y * cols + x].toInt() and 0xFF }
                lightSum += l[y * cols + x].toInt() and 0xFF
            }
            val i = cy * gx + cx
            paper[i] = lightSum.toDouble() / max(1, count)
            colour[i] = markSpread.toDouble() / max(1, marks)
            if (count < 16 || marks < GLARE_MIN_MARKS * count) continue
            val wanted = (GLARE_INK_QUANTILE * count).toLong()
            var seen = 0L
            for (v in 0 until 256) { seen += hist[v]; if (seen > wanted) { inkLevel[i] = v.toDouble(); break } }
        }
        val inks = inkLevel.filter { it >= 0.0 }.sorted()
        if (inks.size < 8) return null
        val pageInk = inks[inks.size / 2]
        // The page's own ink must be real ink: a page of pencil or pale print under a lamp is not washed out by glare.
        if (pageInk > GLARE_REAL_INK * PAPER_TARGET) return null
        val range = PAPER_TARGET - pageInk
        if (range < 40.0) return null
        val usualPaper = paper.sorted()[n / 2]
        probe?.usualPaper = usualPaper
        if (usualPaper > GLARE_HEADROOM) return null
        val lift = DoubleArray(n) { if (inkLevel[it] < 0.0) 0.0 else ((inkLevel[it] - pageInk) / range).coerceIn(0.0, 1.0) }
        if (inkLevel.indices.count { inkLevel[it] >= 0.0 && lift[it] < GLARE_NORMAL_LIFT } < GLARE_NORMAL_SHARE * inks.size) return null
        val candidate = BooleanArray(n) { inkLevel[it] >= 0.0 && lift[it] >= GLARE_MIN_LIFT && paper[it] >= GLARE_CLIPPED && colour[it] <= GLARE_NEUTRAL_SPREAD }
        // Regions of 8-connected candidate cells; only those of GLARE_MIN_CELLS or more are kept.
        val seenCell = BooleanArray(n)
        val kept = BooleanArray(n)
        for (start in 0 until n) {
            if (!candidate[start] || seenCell[start]) continue
            val members = ArrayList<Int>()
            val stack = ArrayDeque<Int>().apply { add(start) }
            seenCell[start] = true
            while (stack.isNotEmpty()) {
                val c = stack.removeLast(); members += c
                for (dy in -1..1) for (dx in -1..1) {
                    val x = c % gx + dx; val y = c / gx + dy
                    if (x < 0 || y < 0 || x >= gx || y >= gy) continue
                    val j = y * gx + x
                    if (candidate[j] && !seenCell[j]) { seenCell[j] = true; stack.add(j) }
                }
            }
            if (members.size >= GLARE_MIN_CELLS) members.forEach { kept[it] = true }
        }
        val keptCells = kept.count { it }
        if (keptCells == 0) return null
        probe?.let { p -> p.glareCells = keptCells; p.glareLift = kept.indices.filter { kept[it] }.maxOf { lift[it] } }
        // The grid at the estimate copy's size (cells of `cell` pixels), so it can be enlarged to the page in one step.
        val grid = Mat(gy, gx, CvType.CV_32F)
        grid.put(0, 0, FloatArray(n) { if (kept[it]) min(lift[it], GLARE_MAX).toFloat() else 0f })
        val estimate = Mat()
        Imgproc.resize(grid, estimate, Size((gx * cell).toDouble(), (gy * cell).toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
        grid.release()
        val out = estimate.submat(0, rows, 0, cols).clone()
        estimate.release()
        return out
    }

    /**
     * n' = (n − 245 g) / (1 − g) where [grid] (estimate size, float g) says so, in place on [rgb]: in 8 bits, in strips, and
     * in each strip only across the columns that have any glare (12 MP timing, `scan-bench stage2 time`).
     */
    private fun liftGlare(rgb: Mat, grid: Mat) {
        val g8 = Mat(); grid.convertTo(g8, CvType.CV_8U, 255.0)
        val big = Mat(); Imgproc.resize(g8, big, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        g8.release()
        val columns = Mat(); val offset = Mat(); val keep = Mat(); val offset3 = Mat(); val keep3 = Mat()
        val row = ByteArray(rgb.cols())
        try {
            var y0 = 0
            while (y0 < rgb.rows()) {
                val y1 = min(rgb.rows(), y0 + STRIP_ROWS)
                val w = big.rowRange(y0, y1)
                Core.reduce(w, columns, 0, Core.REDUCE_MAX)
                columns.get(0, 0, row)
                val x0 = row.indexOfFirst { it.toInt() != 0 }
                if (x0 >= 0) {
                    val x1 = row.indexOfLast { it.toInt() != 0 } + 1
                    val g = w.colRange(x0, x1)
                    val part = rgb.submat(y0, y1, x0, x1)
                    // offset = 245 g; keep = 255 (1 − g); n' = (n − offset) · 255 / keep, rounded and clipped by OpenCV.
                    g.convertTo(offset, CvType.CV_8U, PAPER_TARGET / 255.0)
                    g.convertTo(keep, CvType.CV_8U, -1.0, 255.0)
                    Imgproc.cvtColor(offset, offset3, Imgproc.COLOR_GRAY2RGB)
                    Imgproc.cvtColor(keep, keep3, Imgproc.COLOR_GRAY2RGB)
                    Core.subtract(part, offset3, part)
                    Core.divide(part, keep3, part, 255.0)
                    part.release(); g.release()
                }
                w.release()
                y0 = y1
            }
        } finally {
            listOf(big, columns, offset, keep, offset3, keep3).forEach(Mat::release)
        }
    }

    /** [v] (estimate size, 8 bits) with the glare of [grid] taken out as [liftGlare] does: (v − [level] g) / (1 − g). */
    private fun unGlare(v: Mat, grid: Mat, level: Double): Mat {
        val f = Mat(); val keep = Mat(); val out = Mat()
        try {
            v.convertTo(f, CvType.CV_32F)
            Core.scaleAdd(grid, -level, f, f)
            grid.convertTo(keep, CvType.CV_32F, -1.0, 1.0)
            Core.divide(f, keep, f)
            f.convertTo(out, CvType.CV_8U)
            return out
        } finally {
            f.release(); keep.release()
        }
    }

    /**
     * Show-through (R150, F445): the back page's print seen through thin paper, pale, soft, on blank paper. Read on the
     * estimate copy [gray] (the page with its light divided out). Clear paper is paper-bright, away from any print, and
     * flat once its marks are closed away (a picture's pale areas are not flat, a grey tint is not paper-bright). Pale,
     * neutral marks ([spread] below [GHOST_NEUTRAL_SPREAD]) at least [GHOST_MIN_STEP] levels (and [GHOST_NOISE_STEPS]
     * times the grain) below that paper are taken for show-through. When they cover at least [GHOST_MIN_SHARE] of the
     * clear paper, their depth at full size ([sample]) and the clear paper (the only place anything is lifted) are
     * returned, unless they are deeper than [GHOST_MAX_DEPTH] (then they are taken for real content: pencil, grey print).
     */
    internal fun ghosts(gray: Mat, spread: Mat, sample: Mat, probe: Probe?): Ghosts? {
        val m = Mat(); val dark = Mat(); val near = Mat(); val closed = Mat(); val step = Mat(); val ghost = Mat(); val clear = Mat(); val t = Mat()
        try {
            Imgproc.medianBlur(gray, m, 3)
            Imgproc.threshold(m, dark, GHOST_DARK * PAPER_TARGET, 255.0, Imgproc.THRESH_BINARY_INV)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
            Imgproc.dilate(dark, near, kernel)
            Imgproc.morphologyEx(m, closed, Imgproc.MORPH_CLOSE, kernel)
            kernel.release()
            Core.subtract(closed, m, step)
            // Clear paper: bright pixels away from print, on a closed page that is paper-bright and flat.
            Imgproc.threshold(m, clear, GHOST_PALE * PAPER_TARGET - 0.5, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_not(near, near)
            Core.bitwise_and(clear, near, clear)
            Imgproc.threshold(closed, t, GHOST_PAPER * PAPER_TARGET, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_and(clear, t, clear)
            Imgproc.GaussianBlur(closed, t, Size(0.0, 0.0), GHOST_FLAT_SIGMA)
            Core.absdiff(closed, t, t)
            Imgproc.threshold(t, t, GHOST_FLAT, 255.0, Imgproc.THRESH_BINARY_INV)
            Core.bitwise_and(clear, t, clear)
            // The page's own grain on that paper: a pale mark must stand out from it (a dim, boosted page is all speckles).
            val minStep = max(GHOST_MIN_STEP, GHOST_NOISE_STEPS * grain(gray, clear))
            probe?.ghostStep = minStep
            Imgproc.threshold(step, ghost, minStep - 0.5, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_and(ghost, clear, ghost)
            Imgproc.threshold(spread, t, GHOST_NEUTRAL_SPREAD, 255.0, Imgproc.THRESH_BINARY_INV)
            Core.bitwise_and(ghost, t, ghost)
            val clearCount = Core.countNonZero(clear)
            val ghostCount = Core.countNonZero(ghost)
            if (ghostCount > 0) {
                val sharp = sharpShare(m, ghost, step)
                probe?.ghostSharpShare = sharp
                if (sharp > GHOST_MAX_SHARP) { probe?.ghostSharp = true; return null }
            }
            if (clearCount < 0.2 * gray.total()) return null
            val share = ghostCount.toDouble() / clearCount
            probe?.ghostShare = share
            if (share < GHOST_MIN_SHARE) return null
            // Depth at full size: the nearest-neighbour samples at the pale marks, as a share of the paper.
            val s = ByteArray(sample.total().toInt()); sample.get(0, 0, s)
            val mk = ByteArray(ghost.total().toInt()); ghost.get(0, 0, mk)
            val hist = IntArray(256)
            var count = 0
            for (i in s.indices) if (mk[i].toInt() != 0) { hist[s[i].toInt() and 0xFF]++; count++ }
            val wanted = ((1.0 - GHOST_QUANTILE) * count).toLong()
            var seen = 0L
            var level = 255
            for (v in 0 until 256) { seen += hist[v]; if (seen > wanted) { level = v; break } }
            val depth = 1.0 - level / PAPER_TARGET
            probe?.ghostDepth = depth
            if (depth !in GHOST_MIN_DEPTH..GHOST_MAX_DEPTH) return null
            // The front's print must be far darker than the marks: on a page of faint print (small text shot from afar)
            // the pale marks are the text itself.
            hist.fill(0)
            for (b in s) hist[b.toInt() and 0xFF]++
            val darkest = (GHOST_PRINT_QUANTILE * s.size).toLong()
            seen = 0L
            level = 255
            for (v in 0 until 256) { seen += hist[v]; if (seen > darkest) { level = v; break } }
            val print = 1.0 - level / PAPER_TARGET
            probe?.printDepth = print
            if (print < max(GHOST_PRINT_MIN, GHOST_PRINT_RATIO * depth)) return null
            // The clear paper, one estimate pixel wider so the marks' soft edges at full size are inside it.
            // R221: only around the marks found, not over all the clear paper, so a faint hairline elsewhere is left alone.
            val zone = Mat()
            val widen = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(GHOST_ZONE_GROW, GHOST_ZONE_GROW))
            try { Imgproc.dilate(ghost, zone, widen) } finally { widen.release() }
            Core.bitwise_and(zone, clear, zone)
            return Ghosts(depth, zone)
        } finally {
            listOf(m, dark, near, closed, step, ghost, clear, t).forEach(Mat::release)
        }
    }

    /**
     * Share of the pale marks [mask] whose edge is sharp: within a pixel of a gradient (Sobel of [gray], per pixel) above
     * [GHOST_SHARP] of the marks' peak depth ([step] under [mask]). Show-through is blurred by the paper; pencil, hairlines and faded print
     * have crisp edges.
     */
    private fun sharpShare(gray: Mat, mask: Mat, step: Mat): Double {
        val gx = Mat(); val gy = Mat(); val g = Mat(); val limit = Mat(); val hard = Mat(); val near = Mat(); val k = Mat()
        try {
            val f = Mat(); gray.convertTo(f, CvType.CV_32F)
            Imgproc.Sobel(f, gx, CvType.CV_32F, 1, 0, 3, 1.0 / 8.0); Imgproc.Sobel(f, gy, CvType.CV_32F, 0, 1, 3, 1.0 / 8.0)
            f.release()
            Core.magnitude(gx, gy, g)
            // The marks' peak depth (levels): a crisp edge climbs a good part of it within a pixel, a blurred one does not.
            val peak = Core.minMaxLoc(step, mask).maxVal
            limit.create(g.size(), CvType.CV_32F); limit.setTo(Scalar(GHOST_SHARP * peak))
            Core.compare(g, limit, hard, Core.CMP_GT)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.dilate(hard, near, kernel); kernel.release()
            Core.bitwise_and(near, mask, near)
            return Core.countNonZero(near).toDouble() / max(1, Core.countNonZero(mask))
        } finally {
            listOf(gx, gy, g, limit, hard, near, k).forEach(Mat::release)
        }
    }

    /** What [ghosts] found: the depth to lift (a share of the paper) and where (estimate size, 8-bit, 255 = clear paper). */
    internal class Ghosts(val depth: Double, val zone: Mat)

    /** σ of the grain (grey levels) of [gray] where [mask] is set: 1.4826 × the median of |pixel − its 5 × 5 blur|. */
    private fun grain(gray: Mat, mask: Mat): Double {
        val f = Mat(); val blur = Mat(); val q = Mat()
        try {
            gray.convertTo(f, CvType.CV_32F)
            Imgproc.GaussianBlur(f, blur, Size(5.0, 5.0), 0.0)
            Core.absdiff(f, blur, f)
            f.convertTo(q, CvType.CV_8U, 4.0)
            val values = ByteArray(q.total().toInt()); q.get(0, 0, values)
            val inside = ByteArray(mask.total().toInt()); mask.get(0, 0, inside)
            val hist = IntArray(256)
            var count = 0
            for (i in values.indices) if (inside[i].toInt() != 0) { hist[values[i].toInt() and 0xFF]++; count++ }
            if (count == 0) return 0.0
            var seen = 0
            for (v in 0 until 256) { seen += hist[v]; if (seen * 2 >= count) return 1.4826 * v / 4.0 }
            return 1.4826 * 64.0
        } finally {
            f.release(); blur.release(); q.release()
        }
    }

    /**
     * On the clear paper of [ghosts] only, neutral pixels up to its depth below the paper are lifted to it, fading out over
     * [GHOST_KNEE] more; darker ones are kept, and print, pictures and coloured marks are left as they are. Where to lift
     * is read on the estimate copy (the clear paper, and [spread] under [GHOST_LIFT_SPREAD]) and enlarged, its edge as far
     * as the enlargement's smooth edge reaches, so the full-size work is one masked table look-up per strip (12 MP timing,
     * `scan-bench stage2 time`; cut at half instead, the edges of the marks stayed: show_through ghost Auto 1.35 → 1.60).
     */
    private fun liftGhosts(rgb: Mat, ghosts: Ghosts, spread: Mat) {
        val to = PAPER_TARGET * (1.0 - ghosts.depth)
        val from = PAPER_TARGET * (1.0 - ghosts.depth - GHOST_KNEE)
        val lut = Mat(1, 256, CvType.CV_8U)
        lut.put(0, 0, ByteArray(256) { v ->
            val out = when {
                v >= PAPER_TARGET -> v.toDouble()
                v >= to -> PAPER_TARGET
                v > from -> v + (PAPER_TARGET - v) * (v - from) / (to - from)
                else -> v.toDouble()
            }
            (out + 0.5).toInt().coerceIn(0, 255).toByte()
        })
        val where = Mat(); val mask = Mat(); val mapped = Mat()
        try {
            Core.compare(spread, Scalar(GHOST_LIFT_SPREAD), where, Core.CMP_LT)
            Core.min(where, ghosts.zone, where)
            Imgproc.resize(where, mask, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.threshold(mask, mask, 0.0, 255.0, Imgproc.THRESH_BINARY)
            var y0 = 0
            while (y0 < rgb.rows()) {
                val y1 = min(rgb.rows(), y0 + STRIP_ROWS)
                val m = mask.rowRange(y0, y1)
                if (Core.countNonZero(m) > 0) {
                    val part = rgb.rowRange(y0, y1)
                    Core.LUT(part, lut, mapped)
                    mapped.copyTo(part, m)
                    part.release()
                }
                m.release()
                y0 = y1
            }
        } finally {
            listOf(lut, where, mask, mapped).forEach(Mat::release)
        }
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

    /**
     * Where [stretchLut] sends the level [v]: [ink] to [inkTarget], linearly up to the knee [toe] of the way from paper
     * down to ink, and the knee and everything above it as they are (R331). [toe] 0 is the old linear stretch to paper.
     */
    internal fun stretched(v: Double, ink: Double, paper: Double, inkTarget: Double, toe: Double = INK_STRETCH_TOE): Double {
        val knee = paper - toe * (paper - ink)
        return when {
            v >= knee -> v
            v <= ink -> v * inkTarget / ink
            else -> inkTarget + (v - ink) * (knee - inkTarget) / (knee - ink)
        }
    }

    /** The 256-level table of [stretched]. */
    private fun stretchLut(ink: Double, paper: Double, inkTarget: Double): Mat {
        val lut = Mat(1, 256, CvType.CV_8U)
        val data = ByteArray(256) { v -> (stretched(v.toDouble(), ink, paper, inkTarget) + 0.5).toInt().coerceIn(0, 255).toByte() }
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
