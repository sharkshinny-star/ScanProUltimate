package com.example.scanpro.imaging

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * What the named filters need to know about a page before they touch it: the light on its paper, and where a photo or a
 * dark block is printed on it. Both are read on a copy at most [AutoEnhance.ESTIMATE_SIDE] px long, so they cost little.
 *
 * A photo printed on a page and a shadow lying on it are both "darker than the paper". They are told apart by their
 * shape: a photo is a rectangle with hard sides, a drawing an island with a sharp outline, a shadow is ragged, soft, or runs off the page over even paper. The
 * light is never read off a printed area, so a grey photo keeps its tones, and the filters treat it as a photo.
 */
internal object PageRegions {
    /**
     * [light]: the paper's light, one level per channel (8-bit). [printed]: 255 where a photo, a block or a broad coloured
     * area is printed, 0 on paper and text; the size of [light]. [fills]: on a pale printed area ([PaleFills]), which
     * may have text on it, the level it has once the light is out; 0 elsewhere. [twoLights]: a lamp of another colour
     * shines on a part of the page, so the colour of its brightest part is the lamp's, not the paper's.
     */
    class Page(val light: Mat, val printed: Mat, val fills: Mat, val twoLights: Boolean = false) {
        fun release() { light.release(); printed.release(); fills.release() }
    }

    /** Stroke-free level, against the page's own even light, under which an area is darker than paper, and clearly so. */
    private const val DARKER = 0.93
    private const val CLEARLY_DARKER = 0.80
    private const val DARKEST = 0.68
    private const val CLEAR_SHARE = 0.40
    /** The smallest printed area looked for, as a share of the page. */
    private const val MIN_AREA = 0.004
    /** How much of its tightest rectangle a printed area fills, and how much of its outline is hard. */
    private const val MIN_FILL = 0.86
    private const val MIN_HARD = 0.60
    /** Level change over [HARD_REACH] px either side of the outline that makes it hard. */
    private const val HARD_STEP = 0.10
    private const val HARD_REACH = 3
    /** The same for a drawing, whose outline is not a rectangle's. */
    private const val SHARP_STEP = 0.18
    private const val MIN_SHARP = 0.75
    /** An area running off the page whose level varies less than this is paper in the shade, not a photo. */
    private const val EVEN_SPREAD = 0.075

    private const val JOIN_SIZE = 81.0
    private const val JOIN_LEVEL = 0.985

    /** Stroke-free level (of 255, light divided out) and colour spread at which an area starts to count as printed. */
    private const val PRINTED_LEVEL = 216.0
    private const val PRINTED_SPREAD = 34.0
    private const val CLOSE_SIZE = 21.0
    /** How far round a pale fill the light is not read: its soft rim. */
    private const val FILL_ROOM = 5.0

    /** Reads [rgb], a page of paper; null when there is too little paper on it to tell the light by. */
    fun read(rgb: Mat): Page? {
        val small = AutoEnhance.downscaled(rgb)
        val even = evenColour(small)
        val balanced = even ?: AutoEnhance.balanced(small)
        val boxes = printedBoxes(small)
        val fills = PaleFills.find(small, boxes)
        val notPaper = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(FILL_ROOM, FILL_ROOM))
        try {
            Imgproc.dilate(fills, notPaper, kernel)
            Core.bitwise_or(notPaper, boxes, notPaper)
            val light = AutoEnhance.paperLight(small, balanced, notPaper) ?: return null
            settleOnShade(light)
            val levels = PaleFills.settle(small, fills, light)
            val printed = printedAreas(small, light, boxes)
            // Text on a pale fill is text: only what lies in a photo or a dark block keeps all its tones.
            Core.bitwise_not(boxes, notPaper); Core.bitwise_and(notPaper, levels, notPaper)
            printed.setTo(Scalar(0.0), notPaper)
            return Page(light, printed, levels, twoLights = even != null)
        } finally {
            listOf(small, balanced, boxes, fills, notPaper, kernel).forEach(Mat::release)
        }
    }

    /** The rim looked at in [weight], as a share of the short side; a surface's largest slope; paper's saturation there. */
    private const val RIM = 0.07
    private const val SMOOTH_SLOPE = 0.02
    private const val SURFACE_SATURATION = 55.0
    private const val WEIGHT_SIDE = 256.0

    /**
     * How much [rgb] is a page of paper, 0 (a photo) to 1, for a picture whose bright, grey share [paper] alone does not
     * settle it (a page half in a shadow, or with big pictures on it, has little): a page has smooth, colourless paper
     * along most of its rim, whatever the light on it. Between the two the filters blend the page look into the photo look,
     * so a page near the line does not flip from one to the other between its preview and its saved copy.
     * [strong] is for a sheet of a strong colour of its own: smooth nearly everywhere. [rimCounts] under 1 trusts the rim
     * less, unless two lights explain the colour (see [MatFilters]: a wooden table in the dark is smooth and brown).
     */
    fun weight(rgb: Mat, paper: Double, strong: Boolean, rimCounts: Double = 1.0): Double {
        val byPaper = ramp(paper, PAPER_NONE, MatFilters.DOCUMENT_PAPER_FRACTION)
        if (byPaper >= 1.0) return 1.0
        val shrunk = Mat(); val closed = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        var small: Mat? = null
        try {
            val scale = min(1.0, WEIGHT_SIDE / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, shrunk, Size(), scale, scale, Imgproc.INTER_AREA)
            // Under two lights the bright part's strong colour is the lamp's: judged like any white page.
            val even = evenColour(shrunk)
            val sheet = strong && even == null
            small = even ?: AutoEnhance.balanced(shrunk)
            val w = small.cols(); val h = small.rows(); val n = w * h
            if (w < 16 || h < 16) return byPaper
            Imgproc.GaussianBlur(small, closed, Size(3.0, 3.0), 0.0)
            Imgproc.morphologyEx(closed, closed, Imgproc.MORPH_CLOSE, kernel)
            val px = ByteArray(n * 3).also { small.get(0, 0, it) }; val base = ByteArray(n * 3).also { closed.get(0, 0, it) }
            fun hi(b: ByteArray, i: Int) = max(b[i * 3].toInt() and 0xFF, max(b[i * 3 + 1].toInt() and 0xFF, b[i * 3 + 2].toInt() and 0xFF))
            fun lo(b: ByteArray, i: Int) = min(b[i * 3].toInt() and 0xFF, min(b[i * 3 + 1].toInt() and 0xFF, b[i * 3 + 2].toInt() and 0xFF))
            fun mean(b: ByteArray, i: Int) = ((b[i * 3].toInt() and 0xFF) + (b[i * 3 + 1].toInt() and 0xFF) + (b[i * 3 + 2].toInt() and 0xFF)) / 3.0
            val rim = max(2, (min(w, h) * RIM).toInt())
            var smooth = 0; var smoothRim = 0; var brightRim = 0; var rimCount = 0; var coloured = 0; var between = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                val top = hi(px, i); val spread = (top - lo(px, i)) * 255.0 / max(1, top)
                if (spread > 100 && top > 64) coloured++
                val level = max(1.0, mean(base, i)); val share = mean(px, i) / level
                if (share > 0.62 && share < 0.88) between++
                val left = if (x > 0) i - 1 else i; val right = if (x < w - 1) i + 1 else i
                val up = if (y > 0) i - w else i; val down = if (y < h - 1) i + w else i
                val slope = kotlin.math.hypot(mean(base, right) - mean(base, left), mean(base, down) - mean(base, up)) / 2
                val baseTop = hi(base, i)
                val even = slope < SMOOTH_SLOPE * max(40.0, level) && (baseTop - lo(base, i)) * 255.0 / max(1, baseTop) < SURFACE_SATURATION
                if (even) smooth++
                if (x < rim || y < rim || x >= w - rim || y >= h - rim) {
                    rimCount++
                    if (even) smoothRim++
                    if (spread < 45 && top >= RIM_BRIGHT) brightRim++
                }
            }
            fun share(count: Int, of: Int = n) = count.toDouble() / max(1, of)
            val byRim = if (sheet) min(ramp(share(smooth), 0.86, 0.94), 1 - ramp(share(between), 0.26, 0.32))
                else min(min(ramp(share(smoothRim, rimCount), 0.58, 0.66), ramp(share(brightRim, rimCount), 0.20, 0.30)), min(ramp(share(smooth), 0.28, 0.35), 1 - ramp(share(coloured), 0.28, 0.40)))
            return max(byPaper, byRim * if (even != null) 1.0 else rimCounts)
        } finally {
            small?.release(); listOf(shrunk, closed, kernel).forEach(Mat::release)
        }
    }

    /** The side of the copy [writing] looks at; how far it closes over strokes; how many squares across it counts writing in. */
    private const val WRITING_SIDE = 384.0
    private const val WRITING_CLOSE = 13.0
    private const val WRITING_GRID = 8

    /**
     * How sure it is, 0 to 1, that [rgb] is a sheet with writing on it, whatever the light's brightness or colour: a smooth
     * surface nearly everywhere, small dark strokes spread over most of it, and nothing between them. It finds the pages
     * [weight] takes for a photo: a receipt in a dark room, or half under a lamp of another colour. Wood, woven mats and
     * cloth are smooth and full of dark strokes too, but not clean between them (none of 448 pieces of desk passed,
     * F822); pale writing on a dark screen leaves the surface uneven.
     */
    fun writing(rgb: Mat): Double {
        val small = Mat(); val level = Mat(); val base = Mat(); val channel = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(WRITING_CLOSE, WRITING_CLOSE))
        try {
            val scale = min(1.0, WRITING_SIDE / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            val w = small.cols(); val h = small.rows(); val n = w * h
            if (w < 64 || h < 64) return 0.0
            Core.extractChannel(small, level, 0)
            for (c in 1..2) { Core.extractChannel(small, channel, c); Core.max(level, channel, level) }
            Imgproc.GaussianBlur(level, base, Size(3.0, 3.0), 0.0)
            Imgproc.morphologyEx(base, base, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.GaussianBlur(base, base, Size(9.0, 9.0), 0.0)
            val px = ByteArray(n).also { level.get(0, 0, it) }; val ground = ByteArray(n).also { base.get(0, 0, it) }
            fun at(b: ByteArray, x: Int, y: Int) = b[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)].toInt() and 0xFF
            val cells = IntArray(WRITING_GRID * WRITING_GRID); val dark = IntArray(cells.size)
            var smooth = 0; var clean = 0; var lit = 0L
            for (y in 0 until h) for (x in 0 until w) {
                val under = max(1, at(ground, x, y)); val share = at(px, x, y).toDouble() / under
                val slope = kotlin.math.hypot((at(ground, x + 1, y) - at(ground, x - 1, y)).toDouble(), (at(ground, x, y + 1) - at(ground, x, y - 1)).toDouble()) / 2
                if (slope < SMOOTH_SLOPE * max(30, under)) smooth++
                if (share > 0.90) clean++
                lit += under
                val cell = y * WRITING_GRID / h * WRITING_GRID + x * WRITING_GRID / w
                cells[cell]++
                if (share < 0.80) dark[cell]++
            }
            // Too dark to read anything by: only noise is left there.
            if (lit / n < WRITING_DARKEST) return 0.0
            val written = cells.indices.count { dark[it] > 0.02 * cells[it] && dark[it] < 0.45 * cells[it] }
            return min(ramp(smooth.toDouble() / n, 0.88, 0.94), min(ramp(clean.toDouble() / n, 0.70, 0.80), ramp(written.toDouble() / cells.size, 0.50, 0.65)))
        } finally {
            listOf(small, level, base, channel, kernel).forEach(Mat::release)
        }
    }

    private const val WRITING_DARKEST = 28

    /** How much the light's colour must change across the page (natural log of a channel ratio) to be two lights. */
    private const val TWO_LIGHTS = 0.18
    private const val COLOURED_EVERYWHERE = 0.33

    /**
     * [AutoEnhance.balanced], for a page that may lie under two lights: a warm lamp on one side and a grey evening on the
     * other. One colour for the whole page made the shaded half "blue", so it was not read as paper and stayed dark
     * (F822). The light's colour is taken as a smooth surface over the page, fitted to what most of it agrees on: a
     * coloured box, a photo or a coloured sheet does not bend it. Null under one light.
     */
    private fun evenColour(small: Mat): Mat? {
        val w = small.cols(); val h = small.rows()
        if (w < 32 || h < 32) return null
        val closed = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        val bytes = ByteArray(w * h * 3)
        try {
            Imgproc.GaussianBlur(small, closed, Size(5.0, 5.0), 0.0)
            Imgproc.morphologyEx(closed, closed, Imgproc.MORPH_CLOSE, kernel)
            closed.get(0, 0, bytes)
        } finally {
            closed.release(); kernel.release()
        }
        val step = max(1, max(w, h) / 48)
        val xs = ArrayList<DoubleArray>(); val red = ArrayList<Double>(); val blue = ArrayList<Double>()
        for (y in step / 2 until h step step) for (x in step / 2 until w step step) {
            val i = (y * w + x) * 3
            val r = bytes[i].toInt() and 0xFF; val g = bytes[i + 1].toInt() and 0xFF; val b = bytes[i + 2].toInt() and 0xFF
            if (min(r, min(g, b)) < 8) continue
            xs += basis(x, y, w, h); red += ln(r.toDouble() / g); blue += ln(b.toDouble() / g)
        }
        val ofRed = agreed(xs, red); val ofBlue = agreed(xs, blue)
        if (ofRed == null || ofBlue == null) return null
        fun range(surface: DoubleArray) = xs.map { value(surface, it) }.sorted().let { it[it.size * 95 / 100] - it[it.size * 5 / 100] }
        if (max(range(ofRed), range(ofBlue)) < TWO_LIGHTS) return null
        // Paper is nearly grey under one of the two; what is strongly coloured everywhere (a wooden table) is not white paper.
        val greyest = xs.map { at ->
            val r = exp(value(ofRed, at)); val b = exp(value(ofBlue, at))
            1.0 - min(1.0, min(r, b)) / max(1.0, max(r, b))
        }.sorted()[xs.size / 10]
        if (greyest > COLOURED_EVERYWHERE) return null
        val even = Mat(h, w, CvType.CV_8UC3)
        try {
            small.get(0, 0, bytes)
            for (y in 0 until h) for (x in 0 until w) {
                val at = basis(x, y, w, h); val i = (y * w + x) * 3
                val r = exp(value(ofRed, at)); val b = exp(value(ofBlue, at)); val top = max(1.0, max(r, b))
                // Against the strongest channel, so nothing is lifted past what the photo holds.
                fun put(c: Int, light: Double) { bytes[i + c] = ((bytes[i + c].toInt() and 0xFF) * top / light).coerceIn(0.0, 255.0).toInt().toByte() }
                put(0, r); put(1, 1.0); put(2, b)
            }
            even.put(0, 0, bytes)
            return AutoEnhance.balanced(even)
        } finally {
            even.release()
        }
    }

    /** The smooth surface most of [vs] lie on, or null when no surface holds at least half of them. */
    private fun agreed(xs: List<DoubleArray>, vs: List<Double>): DoubleArray? {
        if (xs.size < 60) return null
        var keep: List<Int> = xs.indices.toList()
        var surface = fit(xs, vs, keep, 6) ?: return null
        repeat(5) {
            val off = DoubleArray(xs.size) { abs(vs[it] - value(surface, xs[it])) }
            val limit = max(0.05, 2.0 * off.sorted()[off.size / 2])
            keep = xs.indices.filter { off[it] <= limit }
            if (keep.size < xs.size / 2) return null
            surface = fit(xs, vs, keep, 6) ?: return null
        }
        return surface
    }

    private const val PAPER_NONE = 0.36
    /** Paper on the rim that is in the light, on the balanced copy (whose bright end is 235). */
    private const val RIM_BRIGHT = 165

    private fun ramp(x: Double, from: Double, to: Double) = ((x - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    /**
     * Along a shadow's hard edge the map is a few pixels too coarse, and paper divided by light from the lit side keeps a
     * thin dark line. Each point takes the darkest light near it, so what is left there is too bright instead: white.
     */
    private fun settleOnShade(light: Mat) {
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try { Imgproc.erode(light, light, kernel) } finally { kernel.release() }
    }

    /** 255 inside printed rectangles (photos, dark blocks) of [small], judged before the light is known. */
    private fun printedBoxes(small: Mat): Mat {
        val w = small.cols(); val h = small.rows()
        val out = Mat.zeros(h, w, CvType.CV_8U)
        if (w < 64 || h < 64) return out
        val gray = Mat(); val level = Mat(); val mask = Mat(); val hierarchy = Mat()
        try {
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
            strokeFree(gray, gray)
            evenLevel(gray, level)
            val values = FloatArray(w * h).also { level.get(0, 0, it) }
            // Once with everything darker than paper joined up (a photo fades into the paper in places), once with the
            // clearly dark alone (a block that touches a faint shadow), once with the darkest (a drawing on a printed ground).
            for (limit in listOf(DARKER, CLEARLY_DARKER, DARKEST)) {
                Imgproc.threshold(level, mask, limit, 255.0, Imgproc.THRESH_BINARY_INV)
                mask.convertTo(mask, CvType.CV_8U)
                val contours = ArrayList<MatOfPoint>()
                Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
                for (contour in contours) {
                    if (Imgproc.contourArea(contour) >= MIN_AREA * w * h && isPrinted(contour, values, w, h)) {
                        Imgproc.drawContours(out, listOf(contour), 0, Scalar(255.0), -1)
                    }
                    contour.release()
                }
            }
            joinParts(out, level)
            // The light must not be read off their soft rim either.
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
            try { Imgproc.dilate(out, out, kernel) } finally { kernel.release() }
            return out
        } catch (error: Throwable) {
            out.release()
            throw error
        } finally {
            listOf(gray, level, mask, hierarchy).forEach(Mat::release)
        }
    }

    /** The parts of one photo joined where only a strip of it as light as the paper (a pale sky) runs between them. */
    private fun joinParts(boxes: Mat, level: Mat) {
        if (Core.countNonZero(boxes) == 0) return
        val joined = Mat(); val dark = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(JOIN_SIZE, JOIN_SIZE))
        try {
            Imgproc.morphologyEx(boxes, joined, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.threshold(level, dark, JOIN_LEVEL, 255.0, Imgproc.THRESH_BINARY_INV)
            dark.convertTo(dark, CvType.CV_8U)
            Core.bitwise_and(joined, dark, joined)
            Core.bitwise_or(boxes, joined, boxes)
        } finally {
            joined.release(); dark.release(); kernel.release()
        }
    }

    private fun isPrinted(contour: MatOfPoint, level: FloatArray, w: Int, h: Int): Boolean {
        val points = MatOfPoint2f(); contour.convertTo(points, CvType.CV_32F)
        val box = try { Imgproc.minAreaRect(points) } finally { points.release() }
        val boxArea = max(1.0, box.size.width * box.size.height)
        if (min(box.size.width, box.size.height) < 12) return false
        val rectangle = Imgproc.contourArea(contour) >= MIN_FILL * boxArea
        // The outline inside the page: how much of it is a hard step from one side to the other.
        var inner = 0; var hard = 0; var sharp = 0; var onRim = 0
        val outline = contour.toArray()
        fun at(x: Int, y: Int) = level[y * w + x]
        for (p in outline) {
            val x = p.x.toInt(); val y = p.y.toInt(); val r = HARD_REACH
            if (x < r + 1 || y < r + 1 || x > w - r - 2 || y > h - r - 2) { onRim++; continue }
            inner++
            val step = max(abs(at(x + r, y) - at(x - r, y)), abs(at(x, y + r) - at(x, y - r)))
            if (step >= HARD_STEP) hard++
            if (step >= SHARP_STEP) sharp++
        }
        val island = onRim < 0.04 * outline.size
        // A drawing has any outline, but it lies inside the page and is sharp nearly all round; a shadow comes in from outside.
        if (inner == 0 || !(rectangle && hard >= MIN_HARD * inner || island && sharp >= MIN_SHARP * inner)) return false
        // Its own tones: a photo varies, a shadow on paper does not.
        val inside = Mat.zeros(h, w, CvType.CV_8U)
        val bytes = ByteArray(w * h)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        try {
            Imgproc.drawContours(inside, listOf(contour), 0, Scalar(255.0), -1)
            Imgproc.erode(inside, inside, kernel, org.opencv.core.Point(-1.0, -1.0), 1, Core.BORDER_CONSTANT, Scalar(255.0))
            inside.get(0, 0, bytes)
        } finally {
            inside.release(); kernel.release()
        }
        var n = 0; var clear = 0; var sum = 0.0; var squares = 0.0
        for (i in bytes.indices) if (bytes[i].toInt() != 0) { val v = level[i]; n++; sum += v; squares += v.toDouble() * v; if (v < CLEARLY_DARKER) clear++ }
        if (n < 40 || clear < CLEAR_SHARE * n) return false
        val mean = sum / n
        val spread = kotlin.math.sqrt(max(0.0, squares / n - mean * mean)) / max(0.05, mean)
        return island || spread >= EVEN_SPREAD
    }

    /** Printed areas once the light is known: [boxes], and anything broad that is still darker or more coloured than paper. */
    private fun printedAreas(small: Mat, light: Mat, boxes: Mat): Mat {
        val flat = Mat(); val gray = Mat(); val hi = Mat(); val lo = Mat(); val channel = Mat(); val broad = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try {
            Core.divide(small, light, flat, 255.0)
            strokeFree(flat, flat)
            Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)
            Core.extractChannel(flat, hi, 0); hi.copyTo(lo)
            for (c in 1..2) { Core.extractChannel(flat, channel, c); Core.max(hi, channel, hi); Core.min(lo, channel, lo) }
            Core.subtract(hi, lo, hi)
            Imgproc.threshold(gray, broad, PRINTED_LEVEL, 255.0, Imgproc.THRESH_BINARY_INV)
            Imgproc.threshold(hi, hi, PRINTED_SPREAD, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_or(broad, hi, broad)
            // Without slivers: what is left of a wide pen stroke or a heading is ink.
            Imgproc.morphologyEx(broad, broad, Imgproc.MORPH_OPEN, kernel)
            Core.bitwise_or(broad, boxes, broad)
            Imgproc.GaussianBlur(broad, broad, Size(3.0, 3.0), 0.0)
            return broad
        } catch (error: Throwable) {
            broad.release()
            throw error
        } finally {
            listOf(flat, gray, hi, lo, channel, kernel).forEach(Mat::release)
        }
    }

    /** [from] with its strokes filled in by the paper round them, into [to]. */
    private fun strokeFree(from: Mat, to: Mat) {
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(CLOSE_SIZE, CLOSE_SIZE))
        try {
            Imgproc.GaussianBlur(from, to, Size(5.0, 5.0), 0.0)
            Imgproc.morphologyEx(to, to, Imgproc.MORPH_CLOSE, kernel)
        } finally {
            kernel.release()
        }
    }

    /**
     * [level]: [closed] (one channel, 8-bit) over the page's even light, a smooth surface (a quadratic in x and y) fitted
     * to the bright paper only, so neither a shadow nor a photo bends it.
     */
    private fun evenLevel(closed: Mat, level: Mat) {
        val w = closed.cols(); val h = closed.rows()
        val bytes = ByteArray(w * h).also { closed.get(0, 0, it) }
        val step = max(1, max(w, h) / 60)
        val xs = ArrayList<DoubleArray>(); val vs = ArrayList<Double>()
        for (y in step / 2 until h step step) for (x in step / 2 until w step step) { xs += basis(x, y, w, h); vs += (bytes[y * w + x].toInt() and 0xFF).toDouble() }
        val sorted = vs.sorted()
        val top = max(1.0, sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)])
        var surface = doubleArrayOf(top, 0.0, 0.0, 0.0, 0.0, 0.0)
        // A wide band first, then a narrower one; a small bright part cannot say how the light bends, only how it slopes.
        for (band in listOf(0.72, 0.84, 0.88, 0.90, 0.92)) {
            val keep = vs.indices.filter { vs[it] >= band * value(surface, xs[it]) && vs[it] <= 1.15 * top }
            if (keep.size < 12) break
            surface = fit(xs, vs, keep, if (keep.size > vs.size / 2) 6 else 3) ?: break
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val even = value(surface, basis(x, y, w, h)).coerceIn(0.55 * top, 1.1 * top)
            out[y * w + x] = ((bytes[y * w + x].toInt() and 0xFF) / even).toFloat()
        }
        level.create(h, w, CvType.CV_32F); level.put(0, 0, out)
    }

    private fun basis(x: Int, y: Int, w: Int, h: Int): DoubleArray {
        val u = 2.0 * x / w - 1; val v = 2.0 * y / h - 1
        return doubleArrayOf(1.0, u, v, u * v, u * u, v * v)
    }

    private fun value(surface: DoubleArray, at: DoubleArray): Double { var s = 0.0; for (i in surface.indices) s += surface[i] * at[i]; return s }

    /** Least squares over the first [terms] of the basis (normal equations). */
    private fun fit(xs: List<DoubleArray>, vs: List<Double>, keep: List<Int>, terms: Int): DoubleArray? {
        val a = Mat.zeros(terms, terms, CvType.CV_64F); val b = Mat.zeros(terms, 1, CvType.CV_64F); val s = Mat()
        try {
            val m = DoubleArray(terms * terms); val r = DoubleArray(terms)
            for (k in keep) { val x = xs[k]; for (i in 0 until terms) { r[i] += x[i] * vs[k]; for (j in 0 until terms) m[i * terms + j] += x[i] * x[j] } }
            a.put(0, 0, *m); b.put(0, 0, *r)
            if (!Core.solve(a, b, s, Core.DECOMP_SVD)) return null
            return DoubleArray(6) { if (it < terms) s.get(it, 0)[0] else 0.0 }
        } finally {
            a.release(); b.release(); s.release()
        }
    }
}
