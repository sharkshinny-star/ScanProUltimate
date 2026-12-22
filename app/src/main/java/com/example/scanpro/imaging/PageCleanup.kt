package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The two switches "Remove shadows" and "Remove fingers" (owner's phone, 2026-12-22: on a photo of a room the first
 * turned a dark red bed white with a hard line across it, and the second painted out part of a window frame).
 *
 * - **Shadows.** A page of paper: each spot is compared with the paper round it; where a coloured area has no paper near,
 *   the light is carried over from the nearest paper, never read off the coloured area itself. A photo has no paper to go
 *   by: its dark parts are lifted gently, with one gain for all three colours, so nothing turns white or changes hue.
 * - **Fingers.** Only on a page of paper, and only a patch that has a finger's colour (judged against the paper), a
 *   finger's shape (one contact with the edge, a rounded tip) and paper round it. Anything else is left as it is.
 */
object PageCleanup {
    private const val LIGHT_SIZE = 512.0
    /** The part of the light's unevenness taken out of a photo, and the most a dark or light part may change. */
    private const val PHOTO_STRENGTH = 0.5
    private const val PHOTO_MAX_GAIN = 1.7
    private const val PHOTO_MIN_GAIN = 0.92

    private const val FINGER_SIZE = 800.0
    private const val FINGER_MIN_AREA = 0.001
    private const val FINGER_MAX_AREA = 0.12
    private const val FINGER_MAX_SIDE = 0.45
    /** A finger is full (no notches), and its tip is narrower than its body; a printed block's end is not. */
    private const val FINGER_MIN_SOLIDITY = 0.88
    private const val FINGER_TIP_AT = 0.12
    private const val FINGER_TIP_DEPTH = 0.30
    private const val FINGER_MAX_TIP = 0.82
    private const val FINGER_MIN_DEPTH = 0.25
    private const val FINGER_MAX_DEPTH = 6.0
    private const val FINGER_MIN_PAPER_ROUND = 0.60
    /** Mean step between neighbouring pixels inside the patch: skin is smooth, print and weave are not. */
    private const val FINGER_MAX_ROUGHNESS = 7.0

    /** Evens out the light, in place on [rgb]; returns it. */
    internal fun evenLight(rgb: Mat, picture: Boolean = AutoEnhance.looksLikePicture(rgb)): Mat =
        if (picture) liftPhotoShadows(rgb) else MatFilters.flattenPage(rgb)?.let { it.release(); rgb } ?: MatFilters.removeShadows(rgb, inPlace = true, extendPaper = true)

    /**
     * A photo's dark parts lifted towards the rest: the light is the brightness with its detail smoothed away but its
     * large edges kept (a guided filter), and every pixel is multiplied by one gain for its three channels. Pixels near
     * white get less of the gain, so nothing clips.
     */
    private fun liftPhotoShadows(rgb: Mat): Mat {
        val small = Mat(); val gray = Mat(); val light = Mat(); val gain = Mat(); val full = Mat()
        val strip = Mat(); val value = Mat(); val channel = Mat(); val room = Mat(); val g3 = Mat()
        try {
            val scale = min(1.0, LIGHT_SIZE / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
            gray.convertTo(gray, CvType.CV_32F, 1.0 / 255.0)
            guided(gray, max(8, max(small.cols(), small.rows()) / 12), 0.02, light)
            val values = FloatArray(light.total().toInt()); light.get(0, 0, values)
            val sorted = values.copyOf(); sorted.sort()
            val target = sorted[(sorted.size * 0.7).toInt().coerceAtMost(sorted.size - 1)].toDouble().coerceIn(0.35, 0.75)
            for (i in values.indices) {
                values[i] = (target / values[i].toDouble().coerceAtLeast(0.02)).pow(PHOTO_STRENGTH).coerceIn(PHOTO_MIN_GAIN, PHOTO_MAX_GAIN).toFloat()
            }
            gain.create(light.size(), CvType.CV_32F); gain.put(0, 0, values)
            Imgproc.GaussianBlur(gain, gain, Size(0.0, 0.0), 2.0)
            Imgproc.resize(gain, full, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            // In strips: float work on the whole page would take many times its memory.
            var from = 0
            while (from < rgb.rows()) {
                val to = min(rgb.rows(), from + 256)
                val rows = rgb.rowRange(from, to); val g = full.rowRange(from, to)
                Core.extractChannel(rows, value, 0)
                for (c in 1..2) { Core.extractChannel(rows, channel, c); Core.max(value, channel, value) }
                // gain' = 1 + (gain - 1) * (1 - (value / 255)^2): the full lift in the dark, none at white.
                value.convertTo(room, CvType.CV_32F, 1.0 / 255.0)
                Core.multiply(room, room, room); Core.multiply(room, Scalar(-1.0), room); Core.add(room, Scalar(1.0), room)
                Core.subtract(g, Scalar(1.0), channel); Core.multiply(channel, room, room); Core.add(room, Scalar(1.0), room)
                Core.merge(listOf(room, room, room), g3)
                rows.convertTo(strip, CvType.CV_32FC3)
                Core.multiply(strip, g3, strip)
                strip.convertTo(strip, CvType.CV_8UC3); strip.copyTo(rows)
                rows.release(); g.release()
                from = to
            }
            return rgb
        } finally {
            listOf(small, gray, light, gain, full, strip, value, channel, room, g3).forEach(Mat::release)
        }
    }

    /** [image] (one channel, 0..1) smoothed within [radius] but not across edges stronger than about sqrt([eps]), into [out]. */
    private fun guided(image: Mat, radius: Int, eps: Double, out: Mat) {
        val size = Size(2.0 * radius + 1, 2.0 * radius + 1)
        val mean = Mat(); val square = Mat(); val variance = Mat(); val a = Mat(); val b = Mat(); val den = Mat()
        try {
            Imgproc.blur(image, mean, size)
            Core.multiply(image, image, square); Imgproc.blur(square, square, size)
            Core.multiply(mean, mean, variance); Core.subtract(square, variance, variance)
            Core.add(variance, Scalar(eps), den); Core.divide(variance, den, a)
            Core.multiply(a, mean, b); Core.subtract(mean, b, b)
            Imgproc.blur(a, a, size); Imgproc.blur(b, b, size)
            Core.multiply(a, image, out); Core.add(out, b, out)
        } finally {
            listOf(mean, square, variance, a, b, den).forEach(Mat::release)
        }
    }

    /** Whether [removeFingers] would change [rgb]. */
    internal fun hasFingers(rgb: Mat): Boolean {
        val small = Mat()
        try {
            shrink(rgb, small)
            return fingerMask(rgb, small)?.also(Mat::release) != null
        } finally {
            small.release()
        }
    }

    /** Fills fingers at the page's edge with the paper round them, in place on [rgb]; returns it. */
    internal fun removeFingers(rgb: Mat): Mat {
        val small = Mat(); val filled = Mat(); val filledFull = Mat(); val maskFull = Mat()
        var mask: Mat? = null
        try {
            shrink(rgb, small)
            mask = fingerMask(rgb, small) ?: return rgb
            MatFilters.paperFill(small, mask, filled)
            Imgproc.resize(filled, filledFull, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.resize(mask, maskFull, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.threshold(maskFull, maskFull, 127.0, 255.0, Imgproc.THRESH_BINARY)
            filledFull.copyTo(rgb, maskFull)
            return rgb
        } finally {
            mask?.release()
            listOf(small, filled, filledFull, maskFull).forEach(Mat::release)
        }
    }

    private fun shrink(rgb: Mat, small: Mat) {
        val scale = min(1.0, FINGER_SIZE / max(rgb.cols(), rgb.rows()))
        Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
    }

    /** The fingers on [small] (a copy of [rgb]) grown over their soft edge and shadow, 255 = finger; null for none. */
    private fun fingerMask(rgb: Mat, small: Mat): Mat? {
        if (AutoEnhance.looksLikePicture(rgb)) return null
        val even = Mat(); val ycc = Mat(); val hsv = Mat(); val skin = Mat(); val warm = Mat(); val red = Mat()
        val labels = Mat(); val stats = Mat(); val centroids = Mat(); val part = Mat(); val gray = Mat(); val paper = Mat()
        val open = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        val close = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
        val grow = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(17.0, 17.0))
        val round = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(41.0, 41.0))
        var keep: Mat? = null
        try {
            // The light's colour comes off first (white paper under a warm lamp is as orange as skin), then the shade.
            balancePaper(small, even)
            Imgproc.cvtColor(even, ycc, Imgproc.COLOR_RGB2YCrCb)
            Imgproc.cvtColor(even, hsv, Imgproc.COLOR_RGB2HSV)
            Core.inRange(ycc, Scalar(40.0, 135.0, 77.0), Scalar(255.0, 180.0, 128.0), skin)
            // Skin is orange to red; a pink or purple print is not.
            Core.inRange(hsv, Scalar(0.0, 38.0, 60.0), Scalar(22.0, 185.0, 255.0), warm)
            Core.inRange(hsv, Scalar(174.0, 38.0, 60.0), Scalar(180.0, 185.0, 255.0), red)
            Core.bitwise_or(warm, red, warm); Core.bitwise_and(skin, warm, skin)
            Imgproc.morphologyEx(skin, skin, Imgproc.MORPH_OPEN, open)
            Imgproc.morphologyEx(skin, skin, Imgproc.MORPH_CLOSE, close)
            Imgproc.cvtColor(even, gray, Imgproc.COLOR_RGB2GRAY)
            // Paper: pale and not dark (a finger throws a shadow on it).
            Core.inRange(hsv, Scalar(0.0, 0.0, 110.0), Scalar(180.0, 60.0, 255.0), paper)

            val w = small.cols(); val h = small.rows()
            val count = Imgproc.connectedComponentsWithStats(skin, labels, stats, centroids)
            for (label in 1 until count) {
                fun stat(which: Int) = stats.get(label, which)[0].toInt()
                val box = Rect(stat(Imgproc.CC_STAT_LEFT), stat(Imgproc.CC_STAT_TOP), stat(Imgproc.CC_STAT_WIDTH), stat(Imgproc.CC_STAT_HEIGHT))
                val area = stat(Imgproc.CC_STAT_AREA).toDouble()
                val atEdge = box.x == 0 || box.y == 0 || box.x + box.width == w || box.y + box.height == h
                if (!atEdge || area < FINGER_MIN_AREA * w * h || area > FINGER_MAX_AREA * w * h) continue
                if (box.width > FINGER_MAX_SIDE * w || box.height > FINGER_MAX_SIDE * h) continue
                Core.compare(labels, Scalar(label.toDouble()), part, Core.CMP_EQ)
                if (!fingerShaped(part, box, area) || roughness(gray, part, box) > FINGER_MAX_ROUGHNESS) continue
                val grown = Mat()
                Imgproc.dilate(part, grown, grow)
                if (paperRound(grown, paper, round) < FINGER_MIN_PAPER_ROUND) { grown.release(); continue }
                val all = keep
                if (all == null) keep = grown else { Core.bitwise_or(all, grown, all); grown.release() }
            }
            return keep
        } catch (error: Throwable) {
            keep?.release()
            throw error
        } finally {
            listOf(even, ycc, hsv, skin, warm, red, labels, stats, centroids, part, gray, paper, open, close, grow, round).forEach(Mat::release)
        }
    }

    /** [out]: [small] with each channel scaled so that the bright end of the page is neutral. */
    private fun balancePaper(small: Mat, out: Mat) {
        val bytes = ByteArray((small.total() * 3).toInt()); small.get(0, 0, bytes)
        val histograms = Array(3) { IntArray(256) }
        for (i in bytes.indices) histograms[i % 3][bytes[i].toInt() and 0xFF]++
        val n = bytes.size / 3
        val top = DoubleArray(3) { c ->
            var seen = 0; var level = 255
            for (v in 0..255) { seen += histograms[c][v]; if (seen > n * 0.85) { level = v; break } }
            level.toDouble().coerceAtLeast(1.0)
        }
        // Never more than a lamp's tint: a page whose bright end is a real colour is not made white.
        val white = top.max()
        Core.multiply(small, Scalar(DoubleArray(3) { 235.0 / white * min(white / top[it], 1.6) }), out)
    }

    /**
     * One contact with one side of the page (or a corner), no notches, neither a sliver nor a long bar, and a rounded tip:
     * near its far end the patch is clearly narrower than at its widest. A printed block or a frame ends square.
     */
    private fun fingerShaped(part: Mat, box: Rect, area: Double): Boolean {
        val w = part.cols(); val h = part.rows()
        val sub = part.submat(box)
        val pixels = ByteArray(box.width * box.height)
        sub.get(0, 0, pixels); sub.release()
        fun on(x: Int, y: Int) = pixels[y * box.width + x].toInt() != 0
        val left = if (box.x == 0) (0 until box.height).count { on(0, it) } else 0
        val right = if (box.x + box.width == w) (0 until box.height).count { on(box.width - 1, it) } else 0
        val top = if (box.y == 0) (0 until box.width).count { on(it, 0) } else 0
        val bottom = if (box.y + box.height == h) (0 until box.width).count { on(it, box.height - 1) } else 0
        val contact = max(max(left, right), max(top, bottom))
        // From one side to the opposite one: a stripe across the page, not a finger.
        if ((left > 0 && right > 0) || (top > 0 && bottom > 0)) return false
        // Extents of each line parallel to the touched side, from the edge inwards.
        val sideways = contact == left || contact == right
        val depth = if (sideways) box.width else box.height
        val across = if (sideways) box.height else box.width
        val widths = IntArray(depth)
        for (d in 0 until depth) {
            val line = when (contact) { left -> d; right -> depth - 1 - d; top -> d; else -> depth - 1 - d }
            var first = -1; var last = -1; var filled = 0
            for (a in 0 until across) if (if (sideways) on(line, a) else on(a, line)) { if (first < 0) first = a; last = a; filled++ }
            widths[d] = if (first < 0) 0 else last - first + 1
        }
        val widest = widths.max()
        if (depth < FINGER_MIN_DEPTH * widest || depth > FINGER_MAX_DEPTH * widest || contact < 0.35 * widest) return false
        // A thumb lying along the edge is wider than it is deep: its tip is then looked at closer to its end.
        val tipAt = ceil(min(FINGER_TIP_AT * widest, FINGER_TIP_DEPTH * depth)).toInt()
        val nearTip = widths[(depth - 1 - tipAt).coerceIn(0, depth - 1)]
        if (nearTip > FINGER_MAX_TIP * widest) return false
        return area / hullArea(pixels, box) >= FINGER_MIN_SOLIDITY
    }

    /** The area inside the patch's outline drawn tight round it (its convex hull), from each row's two ends. */
    private fun hullArea(pixels: ByteArray, box: Rect): Double {
        val points = ArrayList<IntArray>()
        for (y in 0 until box.height) {
            var first = -1; var last = -1
            for (x in 0 until box.width) if (pixels[y * box.width + x].toInt() != 0) { if (first < 0) first = x; last = x + 1 }
            if (first >= 0) { points += intArrayOf(first, y); points += intArrayOf(first, y + 1); points += intArrayOf(last, y); points += intArrayOf(last, y + 1) }
        }
        points.sortWith(compareBy({ it[0] }, { it[1] }))
        fun cross(o: IntArray, a: IntArray, b: IntArray) = (a[0] - o[0]).toLong() * (b[1] - o[1]) - (a[1] - o[1]).toLong() * (b[0] - o[0])
        fun half(list: List<IntArray>): List<IntArray> {
            val chain = ArrayList<IntArray>()
            for (p in list) {
                while (chain.size >= 2 && cross(chain[chain.size - 2], chain.last(), p) <= 0) chain.removeAt(chain.size - 1)
                chain += p
            }
            return chain.dropLast(1)
        }
        val hull = half(points) + half(points.reversed())
        var twice = 0L
        for (i in hull.indices) { val a = hull[i]; val b = hull[(i + 1) % hull.size]; twice += a[0].toLong() * b[1] - b[0].toLong() * a[1] }
        return max(1.0, kotlin.math.abs(twice) / 2.0)
    }

    /** Mean difference between neighbouring pixels inside the patch, away from its outline. */
    private fun roughness(gray: Mat, part: Mat, box: Rect): Double {
        val inner = Mat(); val patch = gray.submat(box); val sub = part.submat(box); val soft = Mat(); val diff = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(9.0, 9.0))
        try {
            Imgproc.erode(sub, inner, kernel)
            if (Core.countNonZero(inner) < 20) return 0.0
            Imgproc.GaussianBlur(patch, soft, Size(0.0, 0.0), 2.5)
            Core.absdiff(patch, soft, diff)
            return Core.mean(diff, inner).`val`[0]
        } finally {
            listOf(inner, patch, sub, soft, diff, kernel).forEach(Mat::release)
        }
    }

    /** The share of paper in a band round [grown]. */
    private fun paperRound(grown: Mat, paper: Mat, kernel: Mat): Double {
        val band = Mat(); val both = Mat()
        try {
            Imgproc.dilate(grown, band, kernel)
            Core.subtract(band, grown, band)
            val total = Core.countNonZero(band)
            if (total == 0) return 0.0
            Core.bitwise_and(band, paper, both)
            return Core.countNonZero(both).toDouble() / total
        } finally {
            band.release(); both.release()
        }
    }
}
