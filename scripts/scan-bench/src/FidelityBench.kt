import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * `fidelity` (2026-12-17): what each named filter keeps of the photo, measured against Original on real photos
 * (DocScanner dev and owner photos), with the default Enhance on. Cleaning is the filters' purpose (paper to white, ink
 * to near black), so every measure is taken after the photo's tones are mapped onto the filter's by one monotone curve
 * fitted per page (the "tone-matched original"): a pure tone change scores as no loss.
 *
 * - detail: σ of the fine high-pass (luminance minus a σ 1 blur) in text areas, filtered over tone-matched original
 *   (below 1: fine detail lost; above 1: sharpened); dcorr: correlation of the two high-passes (1: same detail).
 * - dEab: median a*b* distance on clearly coloured pixels (chroma over 25) from the original white-balanced onto the
 *   filter's paper (per-channel gains: an even neutral light), and chroma: median chroma against that (1 = same).
 * - vis: how far coloured pixels stand from the paper (CIE76), filtered over original (Grey and B&W may drop it;
 *   a highlighter that vanishes scores near 0).
 * - levels: distinct grey levels per 16 × 16 tile in smooth non-paper areas (photos, gradients), filtered over original
 *   (below 1: posterised or clipped); pclip: share of those pixels sent to pure black or white, per cent.
 * - halo: mean overshoot (L*) of the filtered page beyond the 7 × 7 range of the tone-matched original next to strong
 *   edges; p99 of it.
 * - noise: σ of the fine high-pass on paper, filtered over original (1: same grain; paper clipped to white reads 0).
 * - paper, ink: median L* of the paper and 2nd percentile L* in text areas (the purpose: paper near 100, ink dark).
 *
 * `preview` adds the preview check: each page enlarged to 3,400 px (cubic) is filtered there and at 1,280 px; the mean
 * grey difference between the full render shrunk to 1,280 and the preview, both softened by σ 1 px, per filter (a
 * faithful preview reads low).
 * `jpeg` adds the storage check: a B&W page stored at 2,200 and at 3,400 px (JPEG 96 as `Bitmap.compress`, and PNG),
 * and Colour pages as JPEG 96 with 4:2:0 and 4:4:4 chroma (size, PSNR on clearly coloured edges); OpenCV's libjpeg
 * stands in for Android's encoder.
 * `dump=<dir>` writes Original and every filter's output for the first photos. Desktop JVM, not a device claim.
 */
object FidelityBench {
    private val FILTERS = listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)
    private const val PAGE_SIDE = 2000.0

    class Score(
        val detail: Double, val dcorr: Double, val dEab: Double?, val chroma: Double?, val vis: Double?,
        val levels: Double?, val pclip: Double?, val halo: Double, val halo99: Double, val noise: Double?, val paper: Double, val ink: Double,
    )

    private fun lab(rgb: Mat): List<Mat> {
        val f = Mat(); rgb.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
        val lab = Mat(); Imgproc.cvtColor(f, lab, Imgproc.COLOR_RGB2Lab); f.release()
        val parts = ArrayList<Mat>(); Core.split(lab, parts); lab.release()
        return parts
    }

    private fun floats(m: Mat): FloatArray = FloatArray(m.total().toInt()).also { m.get(0, 0, it) }
    private fun bytes(m: Mat): ByteArray = ByteArray(m.total().toInt()).also { m.get(0, 0, it) }

    private fun median(values: List<Double>): Double = values.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }

    /** The monotone curve that maps the original's L* (in tenths of a unit, 0..1000) onto the filtered page's. */
    private fun toneCurve(lo: FloatArray, lf: FloatArray): FloatArray {
        val bins = 101
        val lists = Array(bins) { ArrayList<Float>() }
        for (i in lo.indices) if (i % 3 == 0) lists[lo[i].toInt().coerceIn(0, 100)] += lf[i]
        val curve = FloatArray(bins) { Float.NaN }
        for (b in 0 until bins) if (lists[b].size >= 5) { lists[b].sort(); curve[b] = lists[b][lists[b].size / 2] }
        // Fill gaps by the nearest known value, then make it non-decreasing.
        var last = curve.firstOrNull { !it.isNaN() } ?: 0f
        for (b in 0 until bins) if (curve[b].isNaN()) curve[b] = last else last = curve[b]
        for (b in 1 until bins) curve[b] = max(curve[b], curve[b - 1])
        return curve
    }

    private fun highPass(l: Mat): Mat {
        val blur = Mat(); Imgproc.GaussianBlur(l, blur, Size(0.0, 0.0), 1.0)
        val hp = Mat(); Core.subtract(l, blur, hp); blur.release()
        return hp
    }

    private fun maskOf(count: Int, test: (Int) -> Boolean, w: Int, h: Int): Mat {
        val b = ByteArray(count) { if (test(it)) 255.toByte() else 0 }
        return Mat(h, w, CvType.CV_8U).also { it.put(0, 0, b) }
    }

    private fun stdOn(m: Mat, mask: Mat): Double {
        val mean = MatOfDouble(); val sd = MatOfDouble()
        try { Core.meanStdDev(m, mean, sd, mask); return sd[0, 0][0] } finally { mean.release(); sd.release() }
    }

    fun score(original: Mat, filtered: Mat): Score? {
        val w = original.cols(); val h = original.rows(); val n = w * h
        val o = lab(original); val f = lab(filtered)
        val lo = floats(o[0]); val ao = floats(o[1]); val bo = floats(o[2])
        val lf = floats(f[0]); val af = floats(f[1]); val bf = floats(f[2])
        val curve = toneCurve(lo, lf)
        val ref = FloatArray(n) { val x = lo[it].coerceIn(0f, 100f); val i = x.toInt().coerceAtMost(99); curve[i] + (curve[i + 1] - curve[i]) * (x - i) }
        val refMat = Mat(h, w, CvType.CV_32F).also { it.put(0, 0, ref) }
        // Strong edges of the original (Sobel of the lightly blurred L*), and areas near them.
        val sm = Mat(); Imgproc.GaussianBlur(o[0], sm, Size(0.0, 0.0), 1.0)
        val gx = Mat(); val gy = Mat(); Imgproc.Sobel(sm, gx, CvType.CV_32F, 1, 0); Imgproc.Sobel(sm, gy, CvType.CV_32F, 0, 1)
        val mag = Mat(); Core.magnitude(gx, gy, mag)
        val g = floats(mag)
        val edge = maskOf(n, { g[it] > 40f }, w, h)
        if (Core.countNonZero(edge) < 200) { (o + f + listOf(refMat, sm, gx, gy, mag, edge)).forEach(Mat::release); return null }
        val near = Mat(); Imgproc.dilate(edge, near, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))
        val far = Mat(); Imgproc.dilate(edge, far, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 15.0)))
        val nearB = bytes(near); val farB = bytes(far)
        // Local spread of the original's L* (5 × 5) for flat and smooth areas.
        val mean = Mat(); val sq = Mat(); val meanSq = Mat()
        Imgproc.boxFilter(o[0], mean, CvType.CV_32F, Size(5.0, 5.0)); Core.multiply(o[0], o[0], sq); Imgproc.boxFilter(sq, meanSq, CvType.CV_32F, Size(5.0, 5.0))
        val mf = floats(mean); val msq = floats(meanSq)
        val sd = FloatArray(n) { sqrt(max(0f, msq[it] - mf[it] * mf[it])) }
        val chromaO = FloatArray(n) { hypot(ao[it], bo[it]) }
        val sortedL = lo.copyOf().also { it.sort() }
        val paperO = sortedL[(n * 0.9).toInt()]
        val paperMask = maskOf(n, { lo[it] > paperO - 8 && sd[it] < 2.5f && chromaO[it] < 10 && farB[it].toInt() == 0 }, w, h)
        val colourMask = Mat().also { m -> maskOf(n, { chromaO[it] > 25 && lo[it] in 15f..92f }, w, h).let { raw -> Imgproc.erode(raw, m, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))); raw.release() } }
        val smoothMask = maskOf(n, { farB[it].toInt() == 0 && sd[it] in 0.6f..6f && (lo[it] < paperO - 12 || chromaO[it] > 15) }, w, h)

        // detail
        val hpF = highPass(f[0]); val hpR = highPass(refMat)
        val detail = stdOn(hpF, near).let { s -> s / max(1e-3, stdOn(hpR, near)) }
        val hf = floats(hpF); val hr = floats(hpR)
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in 0 until n) if (nearB[i].toInt() != 0) { sxy += hf[i] * hr[i]; sxx += hf[i] * hf[i]; syy += hr[i] * hr[i] }
        val dcorr = sxy / max(1e-9, sqrt(sxx * syy))
        // colour
        val cb = bytes(colourMask)
        val colourIdx = (0 until n).filter { cb[it].toInt() != 0 }
        val paperB = bytes(paperMask)
        val paperIdx = (0 until n).filter { paperB[it].toInt() != 0 }
        fun medianOf(idx: List<Int>, v: (Int) -> Float) = idx.map { v(it) }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }
        var dEab: Double? = null; var chroma: Double? = null; var vis: Double? = null
        if (colourIdx.size >= 300 && paperIdx.size >= 300) {
            // Reference: the original with its paper's colour and level mapped onto the filtered paper's, per channel (an
            // even, neutral light); the filter's own colour change is measured against that.
            val rgbO = ByteArray(n * 3).also { original.get(0, 0, it) }; val rgbF = ByteArray(n * 3).also { filtered.get(0, 0, it) }
            val gains = DoubleArray(3) { c -> medianOf(paperIdx) { (rgbF[it * 3 + c].toInt() and 255).toFloat() } / max(1.0f, medianOf(paperIdx) { (rgbO[it * 3 + c].toInt() and 255).toFloat() }).toDouble() }
            val refRgb = Mat(); Core.multiply(original, org.opencv.core.Scalar(gains[0], gains[1], gains[2]), refRgb)
            val r = lab(refRgb); refRgb.release()
            val ar = floats(r[1]); val br = floats(r[2]); r.forEach(Mat::release)
            dEab = medianOf(colourIdx) { hypot(af[it] - ar[it], bf[it] - br[it]) }.toDouble()
            chroma = medianOf(colourIdx) { hypot(af[it], bf[it]) / max(1f, hypot(ar[it], br[it])) }.toDouble()
            val pO = floatArrayOf(medianOf(paperIdx) { lo[it] }, medianOf(paperIdx) { ao[it] }, medianOf(paperIdx) { bo[it] })
            val pF = floatArrayOf(medianOf(paperIdx) { lf[it] }, medianOf(paperIdx) { af[it] }, medianOf(paperIdx) { bf[it] })
            fun d(l: Float, a: Float, b: Float, p: FloatArray) = sqrt((l - p[0]) * (l - p[0]) + (a - p[1]) * (a - p[1]) + (b - p[2]) * (b - p[2]))
            vis = colourIdx.sumOf { d(lf[it], af[it], bf[it], pF).toDouble() } / max(1e-3, colourIdx.sumOf { d(lo[it], ao[it], bo[it], pO).toDouble() })
        }
        // banding in smooth areas: distinct 8-bit grey levels per 16 × 16 tile
        val grayO = Mat(); val grayF = Mat(); Imgproc.cvtColor(original, grayO, Imgproc.COLOR_RGB2GRAY); Imgproc.cvtColor(filtered, grayF, Imgproc.COLOR_RGB2GRAY)
        val go = bytes(grayO); val gf = bytes(grayF); val sb = bytes(smoothMask)
        var levelSum = 0.0; var tiles = 0; var clipped = 0L; var smoothCount = 0L
        for (ty in 0 until h / 16) for (tx in 0 until w / 16) {
            val seenO = BooleanArray(256); val seenF = BooleanArray(256); var count = 0; var tileClipped = 0
            for (y in ty * 16 until ty * 16 + 16) for (x in tx * 16 until tx * 16 + 16) {
                val i = y * w + x
                if (sb[i].toInt() == 0) continue
                count++; seenO[go[i].toInt() and 255] = true; val v = gf[i].toInt() and 255; seenF[v] = true
                if ((v == 0 || v == 255) && (go[i].toInt() and 255) in 1..254) tileClipped++
            }
            if (count >= 128) { levelSum += seenF.count { it }.toDouble() / max(1, seenO.count { it }); tiles++; smoothCount += count; clipped += tileClipped }
        }
        val levels = if (tiles >= 8) levelSum / tiles else null
        val pclip = if (tiles >= 8) clipped * 100.0 / smoothCount else null
        // halo: overshoot beyond the 7 × 7 range of the tone-matched original, next to strong edges
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        val hi = Mat(); val loM = Mat(); Imgproc.dilate(refMat, hi, kernel); Imgproc.erode(refMat, loM, kernel)
        val his = floats(hi); val los = floats(loM)
        val over = ArrayList<Float>()
        for (i in 0 until n) if (nearB[i].toInt() != 0) over += max(0f, max(lf[i] - his[i], los[i] - lf[i]))
        over.sort()
        val halo = over.average(); val halo99 = over[(over.size * 0.99).toInt().coerceAtMost(over.size - 1)].toDouble()
        // noise on paper
        val hpO = highPass(o[0])
        val noise = if (paperIdx.size >= 500) stdOn(hpF, paperMask) / max(1e-3, stdOn(hpO, paperMask)) else null
        val paper = if (paperIdx.isNotEmpty()) medianOf(paperIdx) { lf[it] }.toDouble() else 0.0
        val nearIdx = (0 until n).filter { nearB[it].toInt() != 0 }.map { lf[it] }.sorted()
        val ink = nearIdx[(nearIdx.size * 0.02).toInt()].toDouble()
        (o + f + listOf(refMat, sm, gx, gy, mag, edge, near, far, mean, sq, meanSq, paperMask, colourMask, smoothMask, hpF, hpR, grayO, grayF, kernel, hi, loM, hpO)).forEach(Mat::release)
        return Score(detail, dcorr, dEab, chroma, vis, levels, pclip, halo, halo99, noise, paper, ink)
    }

    /** The page cut out of [bgr] with a cubic perspective warp (as the app does), RGB, at most [PAGE_SIDE] long. */
    fun cutOut(bgr: Mat, corners: List<P>): Mat {
        val c = corners.map { P(it.x * bgr.cols(), it.y * bgr.rows()) }
        val w = (hypot(c[1].x - c[0].x, c[1].y - c[0].y) + hypot(c[2].x - c[3].x, c[2].y - c[3].y)) / 2
        val h = (hypot(c[3].x - c[0].x, c[3].y - c[0].y) + hypot(c[2].x - c[1].x, c[2].y - c[1].y)) / 2
        val k = min(1.0, PAGE_SIDE / max(w, h))
        val outW = max(8, (w * k).toInt()); val outH = max(8, (h * k).toInt())
        val src = MatOfPoint2f(*c.map { Point(it.x, it.y) }.toTypedArray())
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point(outW.toDouble(), 0.0), Point(outW.toDouble(), outH.toDouble()), Point(0.0, outH.toDouble()))
        val m = Imgproc.getPerspectiveTransform(src, dst)
        val out = Mat(); Imgproc.warpPerspective(bgr, out, m, Size(outW.toDouble(), outH.toDouble()), Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
        val rgb = Mat(); Imgproc.cvtColor(out, rgb, Imgproc.COLOR_BGR2RGB)
        listOf(src, dst, m, out).forEach { it.release() }
        return rgb
    }

    fun pages(args: Array<String>): List<Pair<String, Mat>> {
        val given = args.filter { it.startsWith("photos=") }.map { File(it.removePrefix("photos=")) }
        val folders = given.ifEmpty { listOf(File("datasets/docscanner/dev"), File("datasets/owner")).filter { it.isDirectory } }
        val perFolder = args.firstOrNull { it.startsWith("n=") }?.removePrefix("n=")?.toInt() ?: 40
        val out = ArrayList<Pair<String, Mat>>()
        for (folder in folders) {
            val files = folder.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png") }.sortedBy { it.path }.toList()
            val step = maxOf(1, files.size / perFolder)
            for (file in files.filterIndexed { i, _ -> i % step == 0 }) {
                val bgr = RealBench.loadUpright(file)
                if (bgr.empty()) continue
                val analysed = RealBench.scaledForAnalysis(bgr)
                val det = RealBench.detect(analysed, ScanMode.DOCUMENT)
                if (det.usable && det.corners != null) {
                    val group = if (folder.name == "owner") "owner" else file.parentFile.name
                    out += "$group/${file.nameWithoutExtension}" to cutOut(bgr, det.corners!!.map { P(it.x / analysed.cols(), it.y / analysed.rows()) })
                }
                bgr.release(); analysed.release()
            }
        }
        return out
    }

    private fun fmt(v: Double?, pattern: String) = if (v == null) " ".repeat(pattern.format(0.0).length - 1) + "-" else pattern.format(v)

    fun run(args: Array<String>) {
        val dump = args.firstOrNull { it.startsWith("dump=") }?.removePrefix("dump=")?.let { File(it).apply { mkdirs() } }
        val enhance = "plain" !in args
        println("== fidelity: each filter against Original on real photos, Enhance ${if (enhance) "on" else "off"} (detail/dcorr/chroma/levels near 1 keep the photo; dEab, halo low)")
        val pages = pages(args)
        if (pages.isEmpty()) { println("no photos: fetch the DocScanner set or pass photos=<folder>"); return }
        val adjustments = PageAdjustments().copy(enhance = enhance)
        val scores = linkedMapOf<PageFilter, MutableList<Score>>()
        val byGroup = linkedMapOf<String, MutableList<Score>>()
        pages.forEachIndexed { index, (name, page) ->
            if (dump != null && index < 12) Imgcodecs.imwrite(File(dump, "${name.replace('/', '_')}_ORIGINAL.png").path, Mat().also { Imgproc.cvtColor(page, it, Imgproc.COLOR_RGB2BGR) })
            for (filter in FILTERS) {
                val look = MatFilters.look(page.clone(), filter, adjustments)
                score(page, look)?.let { s -> scores.getOrPut(filter) { mutableListOf() } += s; byGroup.getOrPut("%-14s %-10s".format(name.substringBefore('/').take(14), filter)) { mutableListOf() } += s }
                if (dump != null && index < 12) Imgcodecs.imwrite(File(dump, "${name.replace('/', '_')}_$filter.png").path, Mat().also { Imgproc.cvtColor(look, it, Imgproc.COLOR_RGB2BGR) })
                look.release()
            }
        }
        println("pages: ${pages.size} (medians over pages)")
        println("filter      | detail | dcorr |  dEab | chroma |  vis | levels | pclip |  halo | halo99 | noise | paper |  ink")
        for ((filter, list) in scores) println(row("%-11s".format(filter), list))
        println("by group: group filter | detail | dcorr |  dEab | chroma |  vis | levels | pclip |  halo | halo99 | noise | paper |  ink")
        for ((key, list) in byGroup.toSortedMap()) println(row(key, list))
        if ("jpeg" in args) jpeg(pages.take(args.firstOrNull { it.startsWith("pn=") }?.removePrefix("pn=")?.toInt() ?: 10).map { it.second }, adjustments, dump)
        if ("preview" in args) preview(pages.take(args.firstOrNull { it.startsWith("pn=") }?.removePrefix("pn=")?.toInt() ?: 10).map { it.second }, adjustments, dump)
        pages.forEach { it.second.release() }
    }

    private fun row(label: String, list: List<Score>): String {
        fun m(f: (Score) -> Double?) = list.mapNotNull(f).let { if (it.isEmpty()) null else median(it) }
        return "%s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s  n=%d".format(
            label, fmt(m { it.detail }, "%6.2f"), fmt(m { it.dcorr }, "%5.2f"), fmt(m { it.dEab }, "%5.1f"), fmt(m { it.chroma }, "%6.2f"),
            fmt(m { it.vis }, "%4.2f"), fmt(m { it.levels }, "%6.2f"), fmt(m { it.pclip }, "%5.1f"), fmt(m { it.halo }, "%5.2f"), fmt(m { it.halo99 }, "%6.1f"),
            fmt(m { it.noise }, "%5.2f"), fmt(m { it.paper }, "%5.1f"), fmt(m { it.ink }, "%4.1f"), list.size,
        )
    }

    /** Mean grey difference between the full-size render shrunk to preview size and the preview itself, per filter. */
    fun preview(pages: List<Mat>, adjustments: PageAdjustments, dump: File? = null) {
        val diffs = linkedMapOf<PageFilter, MutableList<Double>>()
        val signed = linkedMapOf<PageFilter, MutableList<Double>>()
        for (page in pages) {
            val k = 3400.0 / max(page.cols(), page.rows())
            val big = Mat(); Imgproc.resize(page, big, Size(page.cols() * k, page.rows() * k), 0.0, 0.0, Imgproc.INTER_CUBIC)
            val pk = 1280.0 / max(big.cols(), big.rows())
            val small = Mat(); Imgproc.resize(big, small, Size(big.cols() * pk, big.rows() * pk), 0.0, 0.0, Imgproc.INTER_AREA)
            for (filter in FILTERS) {
                val full = MatFilters.look(big.clone(), filter, adjustments)
                val prev = MatFilters.look(small.clone(), filter, adjustments, preview = true)
                val shrunk = Mat(); Imgproc.resize(full, shrunk, prev.size(), 0.0, 0.0, Imgproc.INTER_AREA)
                if (dump != null && filter == PageFilter.BW && page === pages.first()) {
                    val plain = MatFilters.look(small.clone(), filter, adjustments)
                    for ((n, m) in listOf("saved_shrunk" to shrunk, "preview_plain" to plain, "preview" to prev)) Imgcodecs.imwrite(File(dump, "bwpreview_$n.png").path, m)
                    plain.release()
                }
                // Both softened by σ 1 px, so a stroke edge one pixel off (B&W has no grey edge to absorb it) counts little.
                Imgproc.GaussianBlur(shrunk, shrunk, Size(0.0, 0.0), 1.0); Imgproc.GaussianBlur(prev, prev, Size(0.0, 0.0), 1.0)
                val d = Mat(); Core.absdiff(shrunk, prev, d)
                diffs.getOrPut(filter) { mutableListOf() } += Core.mean(d).`val`.take(3).average()
                signed.getOrPut(filter) { mutableListOf() } += Core.mean(prev).`val`.take(3).average() - Core.mean(shrunk).`val`.take(3).average()
                listOf(full, prev, shrunk, d).forEach(Mat::release)
            }
            big.release(); small.release()
        }
        println("preview at 1,280 px against the 3,400 px render shrunk (mean grey difference, ${pages.size} pages):")
        for ((filter, list) in diffs) println("%-11s mean %5.2f  max %5.2f  preview brighter by %5.2f".format(filter, list.average(), list.max(), signed[filter]!!.average()))
    }

    private fun encoded(rgb: Mat, ext: String, vararg params: Int): Pair<Int, Mat> {
        val bgr = Mat(); Imgproc.cvtColor(rgb, bgr, Imgproc.COLOR_RGB2BGR)
        val buf = org.opencv.core.MatOfByte()
        Imgcodecs.imencode(ext, bgr, buf, MatOfInt(*params))
        val size = buf.total().toInt()
        val back = Imgcodecs.imdecode(buf, Imgcodecs.IMREAD_COLOR); Imgproc.cvtColor(back, back, Imgproc.COLOR_BGR2RGB)
        bgr.release(); buf.release()
        return size to back
    }

    private fun psnr(a: Mat, b: Mat, mask: Mat? = null): Double {
        val d = Mat(); Core.absdiff(a, b, d); d.convertTo(d, CvType.CV_32F); Core.multiply(d, d, d)
        val mse = (if (mask == null) Core.mean(d) else Core.mean(d, mask)).`val`.take(3).average()
        d.release()
        return 10 * kotlin.math.log10(255.0 * 255.0 / max(1e-6, mse))
    }

    /** Storage: B&W at 2,200 and 3,400 px (JPEG 96, PNG); Colour JPEG 96 with 4:2:0 against 4:4:4. */
    fun jpeg(pages: List<Mat>, adjustments: PageAdjustments, dump: File? = null) {
        val q = Imgcodecs.IMWRITE_JPEG_QUALITY
        var bw2200 = 0L; var bw3400 = 0L; var png2200 = 0L; var png3400 = 0L
        var c420 = 0L; var c444 = 0L; val gain = ArrayList<Double>(); val gainAll = ArrayList<Double>()
        for (page in pages) {
            for ((side, add) in listOf(2200 to { j: Int, p: Int -> bw2200 += j; png2200 += p }, 3400 to { j: Int, p: Int -> bw3400 += j; png3400 += p })) {
                val k = side.toDouble() / max(page.cols(), page.rows())
                val big = Mat(); Imgproc.resize(page, big, Size(page.cols() * k, page.rows() * k), 0.0, 0.0, Imgproc.INTER_CUBIC)
                if (dump != null && page === pages.first()) Imgcodecs.imwrite(File(dump, "page_$side.png").path, Mat().also { Imgproc.cvtColor(big, it, Imgproc.COLOR_RGB2BGR) })
                val bw = MatFilters.look(big, PageFilter.BW, adjustments)
                if (dump != null && page === pages.first()) Imgcodecs.imwrite(File(dump, "bw_$side.png").path, bw)
                val (j, jm) = encoded(bw, ".jpg", q, 96); val (p, pm) = encoded(bw, ".png", Imgcodecs.IMWRITE_PNG_COMPRESSION, 9)
                add(j, p); listOf(bw, jm, pm).forEach(Mat::release)
            }
            val colour = MatFilters.look(page.clone(), PageFilter.COLOR, adjustments)
            val (a, am) = encoded(colour, ".jpg", q, 96, Imgcodecs.IMWRITE_JPEG_SAMPLING_FACTOR, Imgcodecs.IMWRITE_JPEG_SAMPLING_FACTOR_420)
            val (b, bm) = encoded(colour, ".jpg", q, 96, Imgcodecs.IMWRITE_JPEG_SAMPLING_FACTOR, Imgcodecs.IMWRITE_JPEG_SAMPLING_FACTOR_444)
            c420 += a; c444 += b
            // Coloured edges: chroma over 25 near a strong luminance or chroma change.
            val hsv = Mat(); Imgproc.cvtColor(colour, hsv, Imgproc.COLOR_RGB2HSV)
            val sat = Mat(); Core.extractChannel(hsv, sat, 1)
            val coloured = Mat(); Imgproc.threshold(sat, coloured, 70.0, 255.0, Imgproc.THRESH_BINARY)
            val edges = Mat(); Imgproc.morphologyEx(coloured, edges, Imgproc.MORPH_GRADIENT, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
            if (Core.countNonZero(edges) > 500) { gain += psnr(colour, bm, edges) - psnr(colour, am, edges) }
            gainAll += psnr(colour, bm) - psnr(colour, am)
            listOf(colour, am, bm, hsv, sat, coloured, edges).forEach(Mat::release)
        }
        val n = pages.size
        println("storage, ${n} pages (OpenCV libjpeg as a stand-in for Android's encoder):")
        println("B&W per page: JPEG 96 at 2,200 px %.0f KB, at 3,400 px %.0f KB; PNG at 2,200 px %.0f KB, at 3,400 px %.0f KB".format(bw2200 / 1024.0 / n, bw3400 / 1024.0 / n, png2200 / 1024.0 / n, png3400 / 1024.0 / n))
        println("Colour per page: JPEG 96 4:2:0 %.0f KB, 4:4:4 %.0f KB (+%.0f %%); PSNR gain of 4:4:4 on coloured edges %.1f dB (%d pages), whole page %.1f dB".format(
            c420 / 1024.0 / n, c444 / 1024.0 / n, (c444 - c420) * 100.0 / max(1L, c420), if (gain.isEmpty()) 0.0 else gain.average(), gain.size, gainAll.average()))
    }
}
