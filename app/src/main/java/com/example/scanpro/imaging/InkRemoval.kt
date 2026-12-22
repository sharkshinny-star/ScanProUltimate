package com.example.scanpro.imaging

import com.example.scanpro.model.PenInk
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * W8-B "Remove pen ink": lifts blue and red ballpoint marks off a printed page (a worksheet or form filled in by hand)
 * and fills them with the paper around them. The mask is decided by colour alone: a pixel is ink when its hue is blue
 * or red and it is clearly saturated. Black and dark-grey print has almost no saturation, so it never enters the mask
 * and is never touched; a blotch of blue or red that covers a large share of the page (a photo, a coloured block) is
 * not a pen stroke and is left alone. A stroke's core must also be clearly coloured (a colour difference of at least
 * [SEED_MIN_CHROMA] between its strongest and weakest channel) and not dark, so black print with a colour cast from the
 * light it was photographed in is not taken for ink. Nothing here is stored: the look is drawn from the untouched source each time.
 */
internal object InkRemoval {
    /** OpenCV hue runs 0..179: blue pens (and blue-black, violet) sit between these. */
    private const val BLUE_HUE_FROM = 95.0
    private const val BLUE_HUE_TO = 140.0
    /** Red pens wrap around the start of the hue circle; magenta-red ends the upper range. */
    private const val RED_HUE_LOW_TO = 8.0
    private const val RED_HUE_HIGH_FROM = 165.0
    /** A stroke's core is at least this saturated (0..255); ruled paper lines and tinted paper are paler and stay. */
    private const val SEED_SATURATION = 100.0
    /** The soft, anti-aliased edge of a stroke is taken in when it is at least this saturated and touches the core. */
    private const val EDGE_SATURATION = 40.0
    /** Near-black has no stable hue: below this brightness (0..255) a soft edge pixel is never ink. */
    private const val MIN_VALUE = 30.0
    /**
     * A stroke's core must also be brighter than this (0..255). Saturation (max-min)/max grows as brightness falls, so
     * black print shot under a cool or warm light (RGB 40,45,68, say) is "saturated" by that measure alone (M3, round 5).
     */
    private const val SEED_MIN_VALUE = 60.0
    /** ... and its colour difference (max - min of R, G, B, 0..255) must be at least this: a pen is clearly coloured, a cast is not. */
    private const val SEED_MIN_CHROMA = 45.0
    /** Connected patches are measured on a copy no larger than this (long side), to keep the peak memory down (m4). */
    private const val BLOB_SIZE = 2000.0
    /** A connected patch bigger than this share of the page is a picture or a printed block, not a pen stroke. */
    private const val MAX_BLOB_SHARE = 0.04
    /** The paper under the ink is estimated on a copy this large (long side); the fill is smooth, so it scales up. */
    private const val ESTIMATE_SIZE = 1000.0
    /** Width in pixels, on the estimate copy, by which the mask is widened before the paper is estimated. */
    private const val FILL_GROW = 13

    /** 8-bit mask the size of [rgb]: 255 where [ink] colours are, 0 elsewhere. The caller releases it. */
    fun mask(rgb: Mat, ink: PenInk): Mat {
        val hsv = Mat(); val seed = Mat(); val edge = Mat(); val part = Mat(); val grown = Mat()
        val out = Mat.zeros(rgb.size(), CvType.CV_8UC1)
        var done = false
        try {
            if (ink == PenInk.NONE) { done = true; return out }
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            seed.create(rgb.size(), CvType.CV_8UC1); seed.setTo(Scalar(0.0))
            edge.create(rgb.size(), CvType.CV_8UC1); edge.setTo(Scalar(0.0))
            val ranges = ArrayList<Pair<Double, Double>>()
            if (ink == PenInk.BLUE || ink == PenInk.BOTH) ranges += BLUE_HUE_FROM to BLUE_HUE_TO
            if (ink == PenInk.RED || ink == PenInk.BOTH) {
                ranges += 0.0 to RED_HUE_LOW_TO
                ranges += RED_HUE_HIGH_FROM to 179.0
            }
            for ((from, to) in ranges) {
                Core.inRange(hsv, Scalar(from, SEED_SATURATION, SEED_MIN_VALUE), Scalar(to, 255.0, 255.0), part)
                Core.bitwise_or(seed, part, seed)
                Core.inRange(hsv, Scalar(from, EDGE_SATURATION, MIN_VALUE), Scalar(to, 255.0, 255.0), part)
                Core.bitwise_or(edge, part, edge)
            }
            // The 36 MB HSV copy and the scratch mask are not needed again: free them before the rest.
            hsv.release(); part.release()
            requireChroma(rgb, seed)
            // Hysteresis: the strong core plus any softer ink-coloured pixel within a few pixels of it.
            val reach = max(1, (max(rgb.cols(), rgb.rows()) / ESTIMATE_SIZE).roundToInt()) * 2 + 1
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(reach.toDouble(), reach.toDouble()))
            Imgproc.dilate(seed, grown, kernel)
            kernel.release()
            Core.bitwise_and(edge, grown, edge)
            Core.bitwise_or(seed, edge, out)
            grown.release(); seed.release(); edge.release()

            removeLargePatches(out)
            done = true
            return out
        } finally {
            if (!done) out.release()
            listOf(hsv, seed, edge, part, grown).forEach(Mat::release)
        }
    }

    /** Clears from [seed] every pixel whose colour difference (max - min of R, G, B) is under [SEED_MIN_CHROMA]. */
    private fun requireChroma(rgb: Mat, seed: Mat) {
        val channels = ArrayList<Mat>()
        val high = Mat(); val low = Mat(); val enough = Mat()
        try {
            Core.split(rgb, channels)
            Core.max(channels[0], channels[1], high); Core.max(high, channels[2], high)
            Core.min(channels[0], channels[1], low); Core.min(low, channels[2], low)
            channels.forEach(Mat::release)
            Core.subtract(high, low, high)
            Imgproc.threshold(high, enough, SEED_MIN_CHROMA - 1.0, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_and(seed, enough, seed)
        } finally {
            channels.forEach(Mat::release)
            listOf(high, low, enough).forEach(Mat::release)
        }
    }

    /**
     * Leaves out of [out] the patches that are too big to be a pen stroke. They are found on a copy of at most
     * [BLOB_SIZE] pixels (a 12 MP page needs a third of the memory for the labels), and the patches found are cleared
     * from the full-size mask by scaling their outline back up.
     */
    private fun removeLargePatches(out: Mat) {
        val small = Mat(); val labels = Mat(); val stats = Mat(); val centroids = Mat(); val blob = Mat(); val big = Mat(); val bigFull = Mat()
        try {
            val scale = min(1.0, BLOB_SIZE / max(out.cols(), out.rows()).toDouble())
            if (scale < 1.0) {
                Imgproc.resize(out, small, Size(), scale, scale, Imgproc.INTER_AREA)
                // A thin stroke becomes a faint line when shrunk: any trace of it is still a stroke.
                Imgproc.threshold(small, small, 0.0, 255.0, Imgproc.THRESH_BINARY)
            } else {
                out.copyTo(small)
            }
            val limit = MAX_BLOB_SHARE * small.cols() * small.rows()
            val count = Imgproc.connectedComponentsWithStats(small, labels, stats, centroids)
            big.create(small.size(), CvType.CV_8UC1); big.setTo(Scalar(0.0))
            var any = false
            for (label in 1 until count) {
                if (stats.get(label, Imgproc.CC_STAT_AREA)[0] > limit) {
                    Core.compare(labels, Scalar(label.toDouble()), blob, Core.CMP_EQ)
                    Core.bitwise_or(big, blob, big)
                    any = true
                }
            }
            labels.release()
            if (!any) return
            if (scale < 1.0) {
                Imgproc.resize(big, bigFull, out.size(), 0.0, 0.0, Imgproc.INTER_NEAREST)
                out.setTo(Scalar(0.0), bigFull)
            } else {
                out.setTo(Scalar(0.0), big)
            }
        } finally {
            listOf(small, labels, stats, centroids, blob, big, bigFull).forEach(Mat::release)
        }
    }

    /**
     * [rgb] with the [ink] strokes filled by the surrounding paper, in place; returns [rgb]. A page with no ink of
     * that colour comes back byte for byte as it was.
     */
    fun remove(rgb: Mat, ink: PenInk): Mat {
        if (ink == PenInk.NONE) return rgb
        val mask = mask(rgb, ink)
        val small = Mat(); val smallMask = Mat(); val filled = Mat(); val filledFull = Mat()
        try {
            if (Core.countNonZero(mask) == 0) return rgb
            val scale = min(1.0, ESTIMATE_SIZE / max(rgb.cols(), rgb.rows()).toDouble())
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.resize(mask, smallMask, small.size(), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.threshold(smallMask, smallMask, 0.0, 255.0, Imgproc.THRESH_BINARY)
            // The paper fill fades in over a few pixels at the mask's edge (feathering made for blobs); a thin stroke
            // would only be half filled. So the estimate's mask is much wider than the stroke; only the pixels under the
            // exact mask are copied back, so the print next to a stroke is never painted over.
            val grow = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(FILL_GROW.toDouble(), FILL_GROW.toDouble()))
            Imgproc.dilate(smallMask, smallMask, grow)
            grow.release()
            MatFilters.fillMarks(small, smallMask, 3.0, filled)
            // Only the fill is needed from here: free the estimate's copies before the full-size one is made.
            small.release(); smallMask.release()
            Imgproc.resize(filled, filledFull, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            filled.release()
            filledFull.copyTo(rgb, mask)
            return rgb
        } finally {
            listOf(mask, small, smallMask, filled, filledFull).forEach(Mat::release)
        }
    }
}
