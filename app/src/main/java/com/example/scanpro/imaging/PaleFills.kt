package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The pale areas printed on a page: a table's grey header, a tinted box, a light grey drawing. They are hardly darker than
 * the paper, so a light map follows them and takes them to white with the shadows. What tells them from a shadow, and
 * from paper dimmed by the blur of close print, is their outline: a step of the same height nearly all the way round, over
 * within a few pixels, inside the page. The paler the area, the closer to a rectangle it must be.
 *
 * Works on the small copy the light is read from. Text on a fill does not hide it: strokes are filled in first.
 */
internal object PaleFills {
    /** The stroke filler, and the change over [REACH] px either side of a point under which it is flat. */
    private const val STROKE = 9.0
    private const val REACH = 2
    private const val FLAT = 0.028f
    private const val SOFT = 0.06f
    /** Darker than its surroundings by this much of 255, a pixel is part of a stroke. */
    private const val STROKE_LEVEL = 225.0
    /** Room kept round an area for its surroundings: the ring its step is read against, and a wider one. */
    private const val ROOM = 18
    /** How much further out both rings lie when a box whose sides are out of focus, or run along a rule, is looked at again. */
    private const val BLUR = 3.0
    private const val RING_FROM = 5.0
    private const val RING_TO = 8.0
    private const val WIDE_FROM = 10.0
    private const val WIDE_TO = 13.0

    private const val PART_AREA = 0.0004
    private const val PART_SIDE = 4
    private const val PART_STEP = 0.04
    private const val MAX_AREA = 0.5
    private const val MAX_GROWN = 0.3
    private const val MAX_STEP = 0.5
    private const val MAX_TILT = 4.0

    /**
     * An area's outline [step] (median), the [share] of the outline that has it, how much of it is over at once ([sharp]),
     * how much of the area is [bare] of strokes, the share of its outline at the page's [rim], and its shape. The page has
     * been cut out square, so a printed box is hardly [tilt]ed; the shadow of a finger or an arm mostly is, and is less sharp.
     */
    private class Look(
        val step: Double, val share: Double, val sharp: Double, val bare: Double, val rim: Double, val blurred: Boolean,
        val area: Double, val rectangle: Double, val solid: Double, val side: Double, val tilt: Double
    ) {
        private val crisp get() = step >= 0.15 && share >= 0.92 && sharp >= 0.96
        private val box get() = tilt <= MAX_TILT && rectangle >= (if (crisp) 0.82 else 0.86) && share >= 0.82 && sharp >= 0.90
        private val clear get() = step >= 0.10 && side >= 9 && area >= 0.002 && (step >= 0.15 || share >= 0.90 && area >= 0.004)
        private val wide get() = step >= 0.08 && rectangle >= 0.97 && share >= 0.86 && area >= 0.03 && bare >= 0.50
        private val faint get() = step >= 0.045 && share >= 0.95 && rectangle >= 0.93 && side >= 11 && area >= 0.006 && bare >= 0.40
        private val focusless get() = step >= 0.15 && share >= 0.85 && sharp >= 0.97 && rectangle >= 0.95 && area >= 0.006
        private val drawing get() = step >= 0.10 && share >= 0.97 && solid >= 0.90 && area >= 0.004 && (tilt <= MAX_TILT || rectangle < 0.84) &&
            sharp >= (if (crisp && share >= 0.99 && rectangle < 0.84) 0.96 else 0.975)
        val isFill get() = sharp <= 1.3 && rim <= 0.04 && step <= MAX_STEP && bare >= 0.25 &&
            if (blurred) box && focusless else box && (clear || wide || faint) || drawing
        val isPart get() = step in PART_STEP..MAX_STEP && share >= 0.5 && rim <= 0.10
    }

    /** What one reading works on: the page without strokes, how steep it is, and where there is no stroke. */
    private class Sheet(val paper: Mat, val steep: Mat, val bare: Mat, val out: Mat) {
        val w = paper.cols(); val h = paper.rows()
    }

    /** 255 on the pale fills of [small] (RGB), else 0; its size. Nothing is looked for on [printed] (255): photos and dark blocks. */
    fun find(small: Mat, printed: Mat): Mat {
        val w = small.cols(); val h = small.rows()
        val out = Mat.zeros(h, w, CvType.CV_8U)
        if (w < 64 || h < 64) return out
        val soft = Mat(); val paper = Mat(); val steep = Mat(); val bare = Mat(); val flat = Mat(); val parts = Mat.zeros(h, w, CvType.CV_8U)
        val stroke = rect(STROKE)
        try {
            Imgproc.GaussianBlur(small, soft, Size(3.0, 3.0), 0.0)
            Imgproc.morphologyEx(soft, paper, Imgproc.MORPH_CLOSE, stroke)
            Imgproc.GaussianBlur(paper, paper, Size(3.0, 3.0), 0.0)
            bareOf(soft, paper, bare)
            steepness(paper, steep)
            val sheet = Sheet(paper, steep, bare, out)
            Imgproc.threshold(steep, flat, FLAT.toDouble(), 255.0, Imgproc.THRESH_BINARY_INV)
            flat.convertTo(flat, CvType.CV_8U)
            flat.setTo(Scalar(0.0), printed)
            // Each flat area by itself, then the parts text, a rule or a fold cut one fill into.
            eachArea(flat, w, h) { mask, at, area, sides ->
                if (area < PART_AREA * w * h || area > MAX_AREA * w * h || min(sides.width, sides.height) < PART_SIDE) return@eachArea
                close(mask, 7.0)
                if (judge(sheet, mask, at)?.isPart == true) { val to = parts.submat(at); Core.bitwise_or(to, mask, to); to.release() }
            }
            if (Core.countNonZero(parts) == 0) return out
            for (size in JOINS) {
                parts.copyTo(flat); close(flat, size)
                eachArea(flat, w, h) { mask, at, _, _ -> judgeSquared(sheet, mask, at) }
            }
            if (Core.countNonZero(out) > 0) grow(sheet, parts)
            return out
        } catch (error: Throwable) {
            out.release()
            throw error
        } finally {
            listOf(soft, paper, steep, bare, flat, parts, stroke).forEach(Mat::release)
        }
    }

    private val JOINS = listOf(13.0, 25.0, 49.0, 67.0)
    private val GROWS = listOf(9.0, 31.0, 61.0)
    /** How near a fill's colour the rest of it is; how much of the ground between two parts may be lighter, and by how much. */
    private const val SAME = 0.05
    private const val LIGHTER = 1.05
    private const val LIGHTER_SHARE = 0.04
    /** How much of a rectangle its parts cover for it to be one fill. */
    private const val MOST = 0.6

    /** The rest of each fill found, where big letters, a rule or a shadow cut it off: the same colour, close by. */
    private fun grow(sheet: Sheet, parts: Mat) {
        val found = Mat(); val like = Mat(); val gentle = Mat(); val near = Mat(); val lo = Mat(); val opener = rect(3.0)
        val seeds = ArrayList<Pair<Mat, Scalar>>()
        try {
            sheet.out.copyTo(found); close(found, 5.0)
            Imgproc.threshold(sheet.steep, gentle, SOFT.toDouble(), 255.0, Imgproc.THRESH_BINARY_INV); gentle.convertTo(gentle, CvType.CV_8U)
            eachArea(found, sheet.w, sheet.h) { mask, at, _, _ ->
                val whole = Mat.zeros(sheet.h, sheet.w, CvType.CV_8U)
                val to = whole.submat(at); mask.copyTo(to); to.release()
                Core.bitwise_and(whole, parts, whole)
                if (Core.countNonZero(whole) == 0) whole.release() else seeds += whole to Core.mean(sheet.paper, whole)
            }
            for ((own, colour) in seeds) {
                val from = Scalar(DoubleArray(3) { colour.`val`[it] * (1 - SAME) }); val upTo = Scalar(DoubleArray(3) { colour.`val`[it] * (1 + SAME) })
                Core.inRange(sheet.paper, from, upTo, like)
                Core.bitwise_and(like, gentle, like)
                Imgproc.morphologyEx(like, like, Imgproc.MORPH_OPEN, opener)
                Core.bitwise_or(like, own, like)
                val size = Core.countNonZero(own)
                for (reach in GROWS) {
                    like.copyTo(near); close(near, reach)
                    eachArea(near, sheet.w, sheet.h) { mask, at, area, _ ->
                        val mine = own.submat(at)
                        try { Core.bitwise_and(mask, mine, lo) } finally { mine.release() }
                        if (area >= 1.1 * size && area <= MAX_GROWN * sheet.w * sheet.h && 2 * Core.countNonZero(lo) >= size && lighter(sheet, mask, at, colour) <= LIGHTER_SHARE * Core.countNonZero(mask)) judgeSquared(sheet, mask, at)
                    }
                }
            }
            for (a in seeds.indices) for (b in a + 1 until seeds.size) bridge(sheet, seeds[a], seeds[b])
        } finally {
            seeds.forEach { it.first.release() }
            listOf(found, like, gentle, near, lo, opener).forEach(Mat::release)
        }
    }

    /** How many pixels of [mask] (a window [at] of the page) are lighter than a fill of [colour]: paper, not the fill. */
    private fun lighter(sheet: Sheet, mask: Mat, at: Rect, colour: Scalar): Int {
        val here = sheet.paper.submat(at); val hit = Mat()
        try {
            Core.inRange(here, Scalar(0.0, 0.0, 0.0), Scalar(DoubleArray(3) { colour.`val`[it] * LIGHTER }), hit)
            Core.bitwise_not(hit, hit); Core.bitwise_and(hit, mask, hit)
            return Core.countNonZero(hit)
        } finally {
            here.release(); hit.release()
        }
    }

    /**
     * Two parts of one box: letters across the whole of it cut it in two (nothing lighter than the box lies between them),
     * or a shadow's edge does (together they still are one rectangle with a step nearly all round).
     */
    private fun bridge(sheet: Sheet, a: Pair<Mat, Scalar>, b: Pair<Mat, Scalar>) {
        val both = Mat(); val points = Mat(); val hull = MatOfInt(); val between = Mat.zeros(sheet.h, sheet.w, CvType.CV_8U)
        val polygon = MatOfPoint(); val outline = MatOfPoint(); val page = Rect(0, 0, sheet.w, sheet.h)
        try {
            Core.bitwise_or(a.first, b.first, both)
            Core.findNonZero(both, points); points.copyTo(outline)
            Imgproc.convexHull(outline, hull)
            val all = outline.toArray(); polygon.fromList(hull.toArray().map { all[it] })
            Imgproc.fillConvexPoly(between, polygon, Scalar(255.0))
            val size = Core.countNonZero(between)
            if (size > MAX_GROWN * sheet.w * sheet.h) return
            val colour = Scalar(DoubleArray(3) { max(a.second.`val`[it], b.second.`val`[it]) })
            val same = (0..2).all { abs(a.second.`val`[it] / max(1.0, b.second.`val`[it]) - 1) <= SAME }
            if (same && lighter(sheet, between, page, colour) <= LIGHTER_SHARE * size) { Core.bitwise_or(sheet.out, between, sheet.out); return }
            if (Core.countNonZero(both) < MOST * size) return
            val at = Imgproc.boundingRect(polygon).let { val x = max(0, it.x - ROOM); val y = max(0, it.y - ROOM); Rect(x, y, min(sheet.w, it.x + it.width + ROOM) - x, min(sheet.h, it.y + it.height + ROOM) - y) }
            val window = between.submat(at)
            try { judge(sheet, window, at) } finally { window.release() }
        } finally {
            listOf(both, points, hull, between, polygon, outline).forEach(Mat::release)
        }
    }

    /**
     * [light], read round the [fills] of [small], made exact on them. A fill is one flat colour, so how its own level varies
     * is the light on it: that, over the fill's share of the paper's light, also follows a shadow's edge across the fill,
     * which the paper on either side cannot tell. Returns [fills] with each fill's level in place of 255: what its
     * darkest channel is on the page once the light is divided out.
     */
    fun settle(small: Mat, fills: Mat, light: Mat): Mat {
        val levels = Mat.zeros(fills.size(), CvType.CV_8U)
        if (Core.countNonZero(fills) == 0) return levels
        val soft = Mat(); val kernel = rect(LETTER); val rim = rect(SOFT_RIM); val outside = Mat(); val own = Mat()
        try {
            Imgproc.GaussianBlur(small, soft, Size(3.0, 3.0), 0.0)
            eachArea(fills, small.cols(), small.rows()) { mask, at, _, _ ->
                val from = soft.submat(at); val to = light.submat(at); val levelHere = levels.submat(at)
                try {
                    // Letters filled in by the fill alone, never by its soft rim or the paper beside it.
                    Imgproc.erode(mask, outside, rim)
                    if (Core.countNonZero(outside) == 0) return@eachArea
                    Core.bitwise_not(outside, outside); from.copyTo(own)
                    own.setTo(Scalar(0.0, 0.0, 0.0), outside); Imgproc.dilate(own, own, kernel)
                    Core.inRange(own, Scalar(0.0, 0.0, 0.0), Scalar(0.0, 0.0, 0.0), outside)
                    own.setTo(Scalar(255.0, 255.0, 255.0), outside); Imgproc.erode(own, own, kernel)
                    Imgproc.blur(own, own, Size(3.0, 3.0))
                    val n = at.width * at.height
                    val inside = ByteArray(n).also { mask.get(0, 0, it) }; val level = ByteArray(n * 3).also { own.get(0, 0, it) }; val lit = ByteArray(n * 3).also { to.get(0, 0, it) }
                    val points = inside.indices.filter { inside[it].toInt() != 0 }
                    val shares = DoubleArray(3) { c -> median(DoubleArray(points.size) { k -> val i = points[k] * 3 + c; (level[i].toInt() and 0xFF) / max(1.0, (lit[i].toInt() and 0xFF).toDouble()) }) }
                    for (i in points) {
                        val near = (0..2).minOf { (level[i * 3 + it].toInt() and 0xFF) / (max(0.05, shares[it]) * max(1, lit[i * 3 + it].toInt() and 0xFF)) }
                        // Much darker than the fill in this light: a letter too broad to be filled in.
                        if (near < DEEPEST_SHADE) continue
                        for (c in 0..2) lit[i * 3 + c] = ((level[i * 3 + c].toInt() and 0xFF) / max(0.05, shares[c]) + 0.5).toInt().coerceIn(1, 255).toByte()
                    }
                    to.put(0, 0, lit)
                    levelHere.setTo(Scalar((shares.min() * 255.0).coerceIn(1.0, 255.0)), mask)
                } finally {
                    from.release(); to.release(); levelHere.release()
                }
            }
            return levels
        } catch (error: Throwable) {
            levels.release()
            throw error
        } finally {
            listOf(soft, kernel, rim, outside, own).forEach(Mat::release)
        }
    }

    private const val LETTER = 21.0
    private const val SOFT_RIM = 7.0
    private const val DEEPEST_SHADE = 0.55

    /** [judge] on [mask] as it is, and squared up; the box squared up is given a second look with its rings further out. */
    private fun judgeSquared(sheet: Sheet, mask: Mat, at: Rect) {
        judge(sheet, mask, at)
        val box = squared(mask) ?: return
        try { if (judge(sheet, box, at)?.isFill == false) judge(sheet, box, at, BLUR) } finally { box.release() }
    }

    /** Looks at the area [mask] (255 in a window [at] of the page), and marks it in [Sheet.out] if it is a fill. */
    private fun judge(sheet: Sheet, mask: Mat, at: Rect, blur: Double = 0.0): Look? {
        val contours = ArrayList<MatOfPoint>(); val unused = Mat()
        val outside = Mat(); val away = Mat(); val ring = Mat(); val near = Mat(); val far = Mat(); val inner = Mat(); val full = Mat(); val points = MatOfPoint2f(); val hull = MatOfInt()
        val paper = sheet.paper.submat(at); val bareHere = sheet.bare.submat(at)
        try {
            Imgproc.findContours(mask, contours, unused, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
            val outline = contours.maxByOrNull { it.rows() } ?: return null
            mask.setTo(Scalar(0.0)); Imgproc.drawContours(mask, listOf(outline), 0, Scalar(255.0), -1)
            Core.bitwise_not(mask, outside)
            Imgproc.distanceTransform(outside, away, Imgproc.DIST_L2, 3)
            fun ringLight(from: Double, to: Double, reach: Double, into: Mat) {
                Core.inRange(away, Scalar(from + blur), Scalar(to + blur - 0.01), ring)
                val only = Mat.zeros(paper.size(), paper.type()); val kernel = rect(reach + 2 * blur)
                try { paper.copyTo(only, ring); Imgproc.dilate(only, into, kernel) } finally { only.release(); kernel.release() }
            }
            ringLight(RING_FROM, RING_TO, 15.0, near); ringLight(WIDE_FROM, WIDE_TO, 25.0, far)
            Imgproc.blur(paper, inner, Size(3.0, 3.0))
            val w = mask.cols(); val n = w * mask.rows() * 3
            val nearPx = ByteArray(n).also { near.get(0, 0, it) }; val farPx = ByteArray(n).also { far.get(0, 0, it) }; val innerPx = ByteArray(n).also { inner.get(0, 0, it) }
            val line = outline.toArray()
            val steps = DoubleArray(line.size); val wide = DoubleArray(line.size); var onRim = 0
            for ((i, p) in line.withIndex()) {
                val x = p.x.toInt(); val y = p.y.toInt(); val k = (y * w + x) * 3
                val px = x + at.x; val py = y + at.y
                if (px < RING_TO || py < RING_TO || px >= sheet.w - RING_TO || py >= sheet.h - RING_TO) onRim++
                var low = 9.0; var lowWide = 9.0
                for (c in k..k + 2) {
                    val v = (innerPx[c].toInt() and 0xFF).toDouble()
                    low = min(low, v / max(1, nearPx[c].toInt() and 0xFF)); lowWide = min(lowWide, v / max(1, farPx[c].toInt() and 0xFF))
                }
                steps[i] = 1 - low; wide[i] = 1 - lowWide
            }
            val step = median(steps); val least = 0.6 * max(step, 0.045)
            // Its full size, with the soft rim that is not flat.
            Core.inRange(away, Scalar(0.0), Scalar(2.99 + blur), full)
            contours.forEach(Mat::release); contours.clear()
            Imgproc.findContours(full, contours, unused, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
            val whole = contours.maxByOrNull { it.rows() } ?: return null
            whole.convertTo(points, CvType.CV_32F)
            val box = Imgproc.minAreaRect(points); val size = Core.countNonZero(full).toDouble()
            Imgproc.convexHull(whole, hull)
            val corners = whole.toArray().let { all -> hull.toArray().map { all[it] } }
            val look = Look(
                step = step, share = steps.count { it >= least }.toDouble() / steps.size, sharp = step / max(0.01, median(wide)),
                bare = Core.mean(bareHere, mask).`val`[0] / 255.0, rim = onRim.toDouble() / line.size, blurred = blur > 0, area = size / (sheet.w * sheet.h),
                rectangle = size / ((box.size.width + 1) * (box.size.height + 1)), solid = size / pixels(corners), side = min(box.size.width, box.size.height) + 1,
                tilt = (box.angle % 90 + 90).rem(90.0).let { min(it, 90 - it) }
            )
            if (look.isFill) mark(sheet, mask, away, paper, near, step, at, blur)
            return look
        } finally {
            contours.forEach(Mat::release)
            listOf(unused, outside, away, ring, near, far, inner, full, points, hull, paper, bareHere).forEach(Mat::release)
        }
    }

    /** The fill itself with its rim, and what else is close by as far as that is nearer to the fill than to the paper. */
    private fun mark(sheet: Sheet, mask: Mat, away: Mat, paper: Mat, near: Mat, step: Double, at: Rect, blur: Double) {
        val share = Mat(); val low = Mat(); val channel = Mat(); val close = Mat(); val tidy = rect(9.0)
        val to = sheet.out.submat(at)
        try {
            Core.divide(paper, near, share, 255.0)
            Core.extractChannel(share, low, 0)
            for (c in 1..2) { Core.extractChannel(share, channel, c); Core.min(low, channel, low) }
            Core.inRange(low, Scalar(0.0), Scalar(255.0 * (1 - step / 2)), low)
            Core.inRange(away, Scalar(0.0), Scalar(5.0), close)
            Core.bitwise_and(low, close, low)
            Core.inRange(away, Scalar(0.0), Scalar(2.99 + blur), close)
            Imgproc.morphologyEx(close, close, Imgproc.MORPH_OPEN, tidy)
            Core.bitwise_or(low, close, low)
            Core.bitwise_or(to, low, to)
        } finally {
            listOf(share, low, channel, close, tidy, to).forEach(Mat::release)
        }
    }

    /** [mask] squared up to its tightest rectangle, when it already covers most of that; the caller releases it. */
    private fun squared(mask: Mat): Mat? {
        val contours = ArrayList<MatOfPoint>(); val unused = Mat(); val points = MatOfPoint2f()
        try {
            Imgproc.findContours(mask, contours, unused, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
            val outline = contours.maxByOrNull { it.rows() } ?: return null
            outline.convertTo(points, CvType.CV_32F)
            val corners = arrayOfNulls<Point>(4); Imgproc.minAreaRect(points).points(corners)
            val out = Mat.zeros(mask.size(), CvType.CV_8U); val shape = MatOfPoint(*corners.requireNoNulls())
            Imgproc.fillConvexPoly(out, shape, Scalar(255.0)); shape.release()
            if (Core.countNonZero(mask) >= MOST * Core.countNonZero(out)) return out
            out.release()
            return null
        } finally {
            contours.forEach(Mat::release); unused.release(); points.release()
        }
    }

    /** Runs [look] on every connected area of [mask]: the area alone, in a window with [ROOM] round it, its size and sides. */
    private inline fun eachArea(mask: Mat, w: Int, h: Int, look: (Mat, Rect, Int, Size) -> Unit) {
        val labels = Mat(); val stats = Mat(); val centres = Mat()
        try {
            val count = Imgproc.connectedComponentsWithStats(mask, labels, stats, centres, 4, CvType.CV_32S)
            val row = IntArray(5)
            for (i in 1 until count) {
                stats.get(i, 0, row)
                if (row[4] < PART_AREA * w * h || min(row[2], row[3]) < PART_SIDE) continue
                val x0 = max(0, row[0] - ROOM); val y0 = max(0, row[1] - ROOM)
                val at = Rect(x0, y0, min(w, row[0] + row[2] + ROOM) - x0, min(h, row[1] + row[3] + ROOM) - y0)
                val window = labels.submat(at); val one = Mat()
                try { Core.inRange(window, Scalar(i.toDouble()), Scalar(i.toDouble()), one); look(one, at, row[4], Size(row[2].toDouble(), row[3].toDouble())) } finally { window.release(); one.release() }
            }
        } finally {
            labels.release(); stats.release(); centres.release()
        }
    }

    /** 255 where [soft] has no stroke within two pixels. */
    private fun bareOf(soft: Mat, paper: Mat, bare: Mat) {
        val share = Mat(); val kernel = rect(5.0)
        try {
            Core.divide(soft, paper, share, 255.0)
            Imgproc.cvtColor(share, bare, Imgproc.COLOR_RGB2GRAY)
            Imgproc.threshold(bare, bare, STROKE_LEVEL - 1, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.erode(bare, bare, kernel)
        } finally {
            share.release(); kernel.release()
        }
    }

    /** The largest relative change of [paper] over [REACH] px either way, across or down, in any channel; one float each. */
    private fun steepness(paper: Mat, steep: Mat) {
        val w = paper.cols(); val h = paper.rows(); val n = w * h * 3
        val around = Mat()
        try {
            Imgproc.blur(paper, around, Size(5.0, 5.0))
            val px = ByteArray(n).also { paper.get(0, 0, it) }; val mean = ByteArray(n).also { around.get(0, 0, it) }
            val out = FloatArray(w * h); val dx = REACH * 3; val dy = REACH * w * 3
            for (y in 0 until h) for (x in 0 until w) {
                var most = 0f
                for (i in (y * w + x) * 3 until (y * w + x) * 3 + 3) {
                    val level = max(1, mean[i].toInt() and 0xFF)
                    val across = if (x >= REACH && x < w - REACH) abs((px[i + dx].toInt() and 0xFF) - (px[i - dx].toInt() and 0xFF)) else 0
                    val down = if (y >= REACH && y < h - REACH) abs((px[i + dy].toInt() and 0xFF) - (px[i - dy].toInt() and 0xFF)) else 0
                    most = max(most, max(across, down).toFloat() / level)
                }
                out[y * w + x] = most
            }
            steep.create(h, w, CvType.CV_32F); steep.put(0, 0, out)
        } finally {
            around.release()
        }
    }

    /** Closes gaps in [mask], as if the page went on empty past its edges. */
    private fun close(mask: Mat, size: Double) {
        val kernel = rect(size); val roomy = Mat(); val pad = size.toInt()
        try {
            Core.copyMakeBorder(mask, roomy, pad, pad, pad, pad, Core.BORDER_CONSTANT, Scalar(0.0))
            Imgproc.morphologyEx(roomy, roomy, Imgproc.MORPH_CLOSE, kernel)
            val inside = roomy.submat(Rect(pad, pad, mask.cols(), mask.rows()))
            inside.copyTo(mask); inside.release()
        } finally {
            kernel.release(); roomy.release()
        }
    }

    /** How many pixels a polygon through pixel centres covers. */
    private fun pixels(corners: List<Point>): Double {
        var twice = 0.0; var round = 0.0
        for (i in corners.indices) {
            val a = corners[i]; val b = corners[(i + 1) % corners.size]
            twice += a.x * b.y - b.x * a.y; round += kotlin.math.hypot(a.x - b.x, a.y - b.y)
        }
        return max(1.0, abs(twice) / 2 + round / 2)
    }

    private fun median(values: DoubleArray): Double = values.sortedArray()[values.size / 2]

    private fun rect(size: Double): Mat = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(size, size))
}
