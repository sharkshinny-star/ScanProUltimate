// T78: curved-page scenes and the flattening measure (mode "t78"). Each scene is a flat page of text lines, bent by a
// known amount, laid on a desk in perspective; the page's corners are given (the outline is T72's job). Measured, before
// (the straight perspective crop the app makes today) and after (the Coons flattening with CurveDetector's bows):
//  - straight: mean RMS distance of the text lines from a straight line, per mille of the page height (0 = straight);
//  - aspect:   |output width/height ÷ the flat page's width/height − 1|, per cent;
//  - the verdict, the number of lines, and the bends found against the true ones (share of the page height).
// Flat scenes must come back FLAT or UNKNOWN, so their page is left exactly as it is today.

import com.example.scanpro.imaging.CurveDetector
import com.example.scanpro.imaging.CurvedPage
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
import kotlin.math.pow

/** How the page's rows move: dev(u, v) in pixels, u and v in 0..1 across and down the flat page. */
private class Bend(val name: String, val top: Double, val bottom: Double, val profile: (Double, Double) -> Double) {
    fun dev(u: Double, v: Double) = ((1 - v) * top + v * bottom) * profile(u, v)
}

private class CurvedScene(val name: String, val pageW: Int, val pageH: Int, val columns: Int, val bend: Bend, val tilt: Double, val curved: Boolean)

private fun curvedScenes(): List<CurvedScene> {
    val parabola: (Double, Double) -> Double = { u, _ -> 4 * u * (1 - u) }
    val spine: (Double, Double) -> Double = { u, _ -> u.pow(3) }
    val curl: (Double, Double) -> Double = { u, v -> (max(0.0, (u - 0.55) / 0.45)).pow(2) * (max(0.0, (0.45 - v) / 0.45)).pow(2) }
    return listOf(
        CurvedScene("c_flat_page", 1200, 1600, 1, Bend("none", 0.0, 0.0, parabola), 0.0, false),
        CurvedScene("c_flat_two_columns", 1200, 1600, 2, Bend("none", 0.0, 0.0, parabola), 0.0, false),
        CurvedScene("c_flat_perspective", 1200, 1600, 1, Bend("none", 0.0, 0.0, parabola), 0.12, false),
        CurvedScene("c_book_page_bulge", 1200, 1600, 1, Bend("parabola", -45.0, -30.0, parabola), 0.0, true),
        CurvedScene("c_book_page_tilted", 1200, 1600, 1, Bend("parabola", -50.0, -36.0, parabola), 0.10, true),
        CurvedScene("c_book_spine_side", 1200, 1600, 1, Bend("spine", 70.0, 55.0, spine), 0.05, true),
        CurvedScene("c_bent_receipt", 600, 1800, 1, Bend("parabola", 28.0, 28.0, parabola), 0.0, true),
        CurvedScene("c_mild_bend", 1200, 1600, 1, Bend("parabola", -14.0, -12.0, parabola), 0.0, true),
        CurvedScene("c_corner_curl", 1200, 1600, 1, Bend("curl", 60.0, 0.0, curl), 0.0, true),
    )
}

/** A flat page: paper with lines of "words" (dark bars of varying length), one or two columns. */
private fun flatPage(w: Int, h: Int, columns: Int): Mat {
    val page = Mat(h, w, CvType.CV_8UC1, Scalar(236.0))
    val margin = w * 0.08
    val gap = if (columns == 2) w * 0.06 else 0.0
    val columnWidth = (w - 2 * margin - gap) / columns
    var y = h * 0.08
    var row = 0
    while (y < h * 0.92) {
        for (c in 0 until columns) {
            var x = margin + c * (columnWidth + gap)
            val end = x + columnWidth * (if (row % 7 == 6) 0.55 else 1.0)
            var word = 0
            while (x < end) {
                val len = 30.0 + ((row * 37 + word * 53 + c * 11) % 70)
                Imgproc.rectangle(page, Point(x, y), Point(minOf(x + len, end), y + 13.0), Scalar(40.0), -1)
                x += len + 14
                word++
            }
        }
        y += 36.0
        row++
    }
    return page
}

/**
 * [page] and its mask bent by [bend]: each row is shifted down by dev and, as paper does not stretch, squeezed along
 * itself so its length along the curve stays the page's width (the ends come closer). On a canvas [pad] taller above
 * and below. The page then spans the same chord in every row; its true width is the length along the curve.
 */
private fun bent(page: Mat, bend: Bend, pad: Int): Pair<Mat, Mat> {
    val w = page.cols(); val h = page.rows()
    val padded = Mat(); Core.copyMakeBorder(page, padded, pad, pad, 0, 0, Core.BORDER_CONSTANT, Scalar(0.0))
    val mask = Mat(h, w, CvType.CV_8UC1, Scalar(255.0))
    val paddedMask = Mat(); Core.copyMakeBorder(mask, paddedMask, pad, pad, 0, 0, Core.BORDER_CONSTANT, Scalar(0.0))
    val rows = h + 2 * pad
    val xs = FloatArray(rows * w); val ys = FloatArray(rows * w)
    val arc = DoubleArray(w)
    for (yy in 0 until rows) {
        val v = ((yy - pad) / (h - 1.0)).coerceIn(0.0, 1.0)
        arc[0] = 0.0
        for (x in 1 until w) {
            val dy = bend.dev(x / (w - 1.0), v) - bend.dev((x - 1) / (w - 1.0), v)
            arc[x] = arc[x - 1] + kotlin.math.sqrt(1 + dy * dy)
        }
        for (x in 0 until w) {
            val u = x / (w - 1.0)
            xs[yy * w + x] = ((w - 1) * arc[x] / arc[w - 1]).toFloat(); ys[yy * w + x] = (yy - bend.dev(u, v)).toFloat()
        }
    }
    val mapX = Mat(rows, w, CvType.CV_32FC1).also { it.put(0, 0, xs) }
    val mapY = Mat(rows, w, CvType.CV_32FC1).also { it.put(0, 0, ys) }
    val out = Mat(); val outMask = Mat()
    Imgproc.remap(padded, out, mapX, mapY, Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(0.0))
    Imgproc.remap(paddedMask, outMask, mapX, mapY, Imgproc.INTER_NEAREST, Core.BORDER_CONSTANT, Scalar(0.0))
    listOf(padded, mask, paddedMask, mapX, mapY).forEach { it.release() }
    return out to outMask
}

private fun perspective(src: List<Point>, dst: List<Point>): Mat =
    Imgproc.getPerspectiveTransform(MatOfPoint2f(*src.toTypedArray()), MatOfPoint2f(*dst.toTypedArray()))

private fun apply(h: Mat, p: Point): Point {
    val m = DoubleArray(9).also { h.get(0, 0, it) }
    val w = m[6] * p.x + m[7] * p.y + m[8]
    return Point((m[0] * p.x + m[1] * p.y + m[2]) / w, (m[3] * p.x + m[4] * p.y + m[5]) / w)
}

private class Rendered(val image: Mat, val corners: Array<CurvedPage.Pt>, val trueTopBend: Double, val trueBottomBend: Double, val trueAspect: Double)

/** The scene photographed: the bent page on a dark desk, its long side about 1,400 px, tilted by [CurvedScene.tilt]. */
private fun render(s: CurvedScene): Rendered {
    val flat = flatPage(s.pageW, s.pageH, s.columns)
    val pad = 120
    val (page, mask) = bent(flat, s.bend, pad)
    flat.release()
    val canvasW = 1500; val canvasH = 1900
    val scale = 1500.0 / max(s.pageW, s.pageH) * 0.85
    val pw = s.pageW * scale; val ph = s.pageH * scale
    val x0 = (canvasW - pw) / 2; val y0 = (canvasH - ph) / 2
    val t = s.tilt * pw
    // The flat page rectangle (in the padded bent image) to a quad on the desk: the far edge narrower when tilted.
    val src = listOf(Point(0.0, pad.toDouble()), Point(s.pageW.toDouble(), pad.toDouble()), Point(s.pageW.toDouble(), (pad + s.pageH).toDouble()), Point(0.0, (pad + s.pageH).toDouble()))
    val dst = listOf(Point(x0 + t, y0), Point(x0 + pw - t, y0), Point(x0 + pw, y0 + ph), Point(x0, y0 + ph))
    val h = perspective(src, dst)
    val warped = Mat(); val warpedMask = Mat()
    Imgproc.warpPerspective(page, warped, h, Size(canvasW.toDouble(), canvasH.toDouble()), Imgproc.INTER_LINEAR)
    Imgproc.warpPerspective(mask, warpedMask, h, Size(canvasW.toDouble(), canvasH.toDouble()), Imgproc.INTER_NEAREST)
    val desk = Mat(canvasH, canvasW, CvType.CV_8UC1, Scalar(70.0))
    warped.copyTo(desk, warpedMask)
    // The outline's corners: where the bent page's corners landed.
    fun corner(u: Double, v: Double): CurvedPage.Pt {
        val p = apply(h, Point(u * s.pageW, pad + v * s.pageH + s.bend.dev(u, v)))
        return CurvedPage.Pt(p.x.toFloat(), p.y.toFloat())
    }
    val corners = arrayOf(corner(0.0, 0.0), corner(1.0, 0.0), corner(1.0, 1.0), corner(0.0, 1.0))
    // True bends of the top and bottom edges, relative to their chords, as a share of the page height.
    fun chordBend(v: Double) = (s.bend.dev(0.5, v) - (s.bend.dev(0.0, v) + s.bend.dev(1.0, v)) / 2) / s.pageH
    // The paper's true width/height: its length along the middle row's curve (the chord is shorter), over its height.
    var length = 0.0
    for (x in 1 until s.pageW) {
        val dy = s.bend.dev(x / (s.pageW - 1.0), 0.5) - s.bend.dev((x - 1) / (s.pageW - 1.0), 0.5)
        length += kotlin.math.sqrt(1 + dy * dy)
    }
    listOf(page, mask, warped, warpedMask, h).forEach { it.release() }
    return Rendered(desk, corners, chordBend(0.0), chordBend(1.0), (length + 1) / s.pageH)
}

/** Today's straight crop: a perspective warp to the outline's longest sides. */
private fun straightCrop(image: Mat, c: Array<CurvedPage.Pt>): Mat {
    val w = max((c[1] - c[0]).length(), (c[2] - c[3]).length()).toDouble()
    val h = max((c[3] - c[0]).length(), (c[2] - c[1]).length()).toDouble()
    val m = perspective(c.map { Point(it.x.toDouble(), it.y.toDouble()) }, listOf(Point(0.0, 0.0), Point(w, 0.0), Point(w, h), Point(0.0, h)))
    val out = Mat()
    Imgproc.warpPerspective(image, out, m, Size(w, h), Imgproc.INTER_LINEAR)
    m.release()
    return out
}

fun t78Bench(only: String?, time: Boolean = false) {
    println("# T78 curved pages: straight = text-line RMS from a straight line (per mille of height), aspect = |w/h ÷ true − 1| %")
    println("scene                 | verdict  | lines | bend top/bottom found (true)         | straight before → after | aspect before → after")
    var flatTouched = 0
    var curvedImproved = 0; var curvedTotal = 0
    for (s in curvedScenes().filter { only == null || only in it.name }) {
        val r = render(s)
        val estimate = CurveDetector.detect(r.image, r.corners)
        if (time) {
            // As the app runs it: on a copy of at most 1,600 px on the long side (ImageProcessor.proposeCurve).
            val scale = 1600.0 / max(r.image.cols(), r.image.rows())
            val small = Mat(); Imgproc.resize(r.image, small, Size(r.image.cols() * scale, r.image.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            val c = r.corners.map { CurvedPage.Pt((it.x * scale).toFloat(), (it.y * scale).toFloat()) }.toTypedArray()
            repeat(3) { CurveDetector.detect(small, c) }
            val runs = (1..5).map { val t0 = System.nanoTime(); CurveDetector.detect(small, c); (System.nanoTime() - t0) / 1e6 }.sorted()
            println("  ${s.name}: detect ${"%.0f".format(runs[2])} ms at ${small.cols()}x${small.rows()} (median of 5)")
            small.release()
        }
        val before = straightCrop(r.image, r.corners)
        val after = if (estimate.verdict == CurveDetector.Verdict.CURVED) CurveDetector.flatten(r.image, r.corners, estimate.topBow, estimate.bottomBow) else before
        val trueAspect = r.trueAspect
        fun aspect(m: Mat) = abs(m.cols().toDouble() / m.rows() / trueAspect - 1) * 100
        val sb = CurveDetector.straightness(before)?.times(1000)
        val sa = CurveDetector.straightness(after)?.times(1000)
        fun f(x: Double?) = x?.let { "%5.2f".format(it) } ?: "  -  "
        println("%-21s | %-8s | %5d | %+.4f/%+.4f (%+.4f/%+.4f) | %s → %s           | %5.2f → %5.2f".format(
            s.name, estimate.verdict, estimate.lines, estimate.topBend, estimate.bottomBend, r.trueTopBend, r.trueBottomBend,
            f(sb), f(sa), aspect(before), aspect(after)))
        if (!s.curved && estimate.verdict == CurveDetector.Verdict.CURVED) flatTouched++
        if (s.curved) { curvedTotal++; if (sb != null && sa != null && sa < sb * 0.7) curvedImproved++ }
        if (after !== before) after.release()
        before.release(); r.image.release()
    }
    if (time) {
        // The extra decode proposeCurve needs: a 12 MP JPEG read at half size (as BitmapFactory's inSampleSize 2) and
        // shrunk to 1,600 px. Desktop libjpeg; a phone's decoder differs.
        val big = Mat(); Imgproc.resize(render(curvedScenes()[3]).image, big, Size(4096.0, 3072.0))
        val file = java.io.File.createTempFile("t78", ".jpg"); org.opencv.imgcodecs.Imgcodecs.imwrite(file.path, big); big.release()
        val runs = (1..7).map {
            val t0 = System.nanoTime()
            val half = org.opencv.imgcodecs.Imgcodecs.imread(file.path, org.opencv.imgcodecs.Imgcodecs.IMREAD_REDUCED_GRAYSCALE_2)
            val small = Mat(); Imgproc.resize(half, small, Size(1600.0, 1200.0), 0.0, 0.0, Imgproc.INTER_AREA)
            half.release(); small.release()
            (System.nanoTime() - t0) / 1e6
        }.sorted()
        println("  decode 12 MP JPEG to 1,600 px: ${"%.0f".format(runs[3])} ms (median of 7)")
        file.delete()
    }
    println("flat pages changed: $flatTouched (must be 0); curved pages straightened by 30 % or more: $curvedImproved/$curvedTotal")
}
