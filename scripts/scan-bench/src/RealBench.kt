// Real-photo bench (T76): the detector and the page filters on the owner's own labelled photos. See README.md.
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.AutoEnhance
import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.DocumentEdgeDetector
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One labelled photo: [corners] are TL, TR, BR, BL as shares of the width and height of the upright photo; null = no page in it. */
class RealLabel(val file: String, val scene: String, val corners: List<P>?)

/** The detector's answer for one photo in one mode, in pixels of the analysed (scaled) photo. */
class RealDetection(val usable: Boolean, val corners: List<P>?, val confidence: Float, val ms: Double, val mlPage: Float, val detection: DocumentDetection? = null)

/** Filter measures taken without ground truth, on the page cut out with the labelled corners. */
class BlindScores(val paperSigmaL: Double, val contrast: Double, val clip: Double, val cast: Double, val noise: Double, val sharp: Double)

object RealBench {
    /** `live` switch: score an outline as found only if the live preview would draw it ([DocumentDetection.showsLiveOutline]). */
    @JvmField var live = false
    /** `ready`: found only if [DocumentDetection.isConvincingPage] (auto-capture); `crop`: found only if usable and at least CropConfidence.CONFIDENT, which is DocumentDetection.READY_CONFIDENCE (the photo is cut to it). */
    @JvmField var scoring = ""
    fun scoringFrom(args: Array<String>) {
        require(listOf("live" in args, "ready" in args, "crop" in args).count { it } <= 1) { "bench switches live, ready and crop are exclusive: give at most one" }
        live = "live" in args; scoring = if ("ready" in args) "ready" else if ("crop" in args) "crop" else "" }
    fun counts(det: DocumentDetection, minArea: Float): Boolean = when {
        live -> det.showsLiveOutline(minArea)
        scoring == "ready" -> det.isConvincingPage && det.isUsableOutline(minArea)
        scoring == "crop" -> det.isUsableOutline(minArea) && det.confidence >= DocumentDetection.READY_CONFIDENCE
        else -> det.isUsableOutline(minArea)
    }

    /** The long side the detector sees, as for a captured photo in the bench (the bench scenes are 1280 x 960). */
    const val ANALYSIS_LONG_SIDE = 1280.0
    private const val PAGE_LONG_SIDE = 1400.0
    private val FILTERS = listOf(PageFilter.ORIGINAL, PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)

    // ---- labels.json ---------------------------------------------------------------------------------------------

    /** `{"photos":[{"file":"a.jpg","scene":"document","corners":[[x,y],[x,y],[x,y],[x,y]]}]}`; no `corners` (or null) means no page. */
    fun parseLabels(text: String): List<RealLabel> {
        val root = MiniJson(text).value() as? Map<*, *> ?: error("labels.json: an object with \"photos\" was expected")
        val photos = root["photos"] as? List<*> ?: error("labels.json: \"photos\" must be a list")
        return photos.mapIndexed { i, entry ->
            val m = entry as? Map<*, *> ?: error("labels.json: photo $i is not an object")
            val file = m["file"] as? String ?: error("labels.json: photo $i has no \"file\"")
            val scene = (m["scene"] as? String) ?: "document"
            val corners = (m["corners"] as? List<*>)?.map { c ->
                val xy = c as? List<*> ?: error("labels.json: $file: a corner must be [x, y]")
                P((xy[0] as Number).toDouble(), (xy[1] as Number).toDouble())
            }
            if (corners != null && corners.size != 4) error("labels.json: $file needs exactly 4 corners, has ${corners.size}")
            if (corners != null && corners.any { it.x !in -0.05..1.05 || it.y !in -0.05..1.05 }) error("labels.json: $file: corners must be shares of the width and height (0..1)")
            RealLabel(file, scene, corners)
        }
    }

    // ---- metrics (tested by `real selftest`) ---------------------------------------------------------------------

    /** Mean distance between matching corners as a share of the diagonal, in percent (the `err%` column of the bench). */
    fun cornerErrorPct(truth: List<P>, found: List<P>, width: Int, height: Int): Double =
        truth.indices.map { hypot(found[it].x - truth[it].x, found[it].y - truth[it].y) }.average() / hypot(width.toDouble(), height.toDouble()) * 100

    /**
     * T120: curved-aware corner error. For bent pages a straight quad cannot reach 2%. Each found corner is measured
     * against a zone (parallelogram) between the chord through the real corners and the line touching the bow's
     * deepest point. Inside the zone = 0 error; outside = distance to nearest zone edge.
     */
    fun curvedCornerErrorPct(truth: List<P>, outline: List<P>, found: List<P>, width: Int, height: Int): Double {
        val diag = hypot(width.toDouble(), height.toDouble())
        return truth.indices.map { i ->
            val corner = truth[i]
            val fc = found[i]
            val nearest = nearestPointOnOutline(outline, corner)
            val bow = hypot(nearest.x - corner.x, nearest.y - corner.y)
            if (bow < 1.0) return@map hypot(fc.x - corner.x, fc.y - corner.y)
            val nx = (nearest.x - corner.x) / bow; val ny = (nearest.y - corner.y) / bow
            val proj = (fc.x - corner.x) * nx + (fc.y - corner.y) * ny
            val along = when { proj < 0.0 -> 0.0; proj > bow -> proj - bow; else -> 0.0 }
            val perp = abs((fc.x - corner.x) * (-ny) + (fc.y - corner.y) * nx)
            hypot(along, perp)
        }.average() / diag * 100
    }

    private fun nearestPointOnOutline(outline: List<P>, target: P): P {
        var bestDist = Double.MAX_VALUE; var best = outline[0]
        for (i in outline.indices) {
            val a = outline[i]; val b = outline[(i + 1) % outline.size]
            val dx = b.x - a.x; val dy = b.y - a.y; val len2 = dx * dx + dy * dy
            val t = if (len2 < 1e-9) 0.0 else ((target.x - a.x) * dx + (target.y - a.y) * dy) / len2
            val tc = t.coerceIn(0.0, 1.0)
            val px = a.x + tc * dx; val py = a.y + tc * dy
            val d = hypot(px - target.x, py - target.y)
            if (d < bestDist) { bestDist = d; best = P(px, py) }
        }
        return best
    }

    /** Intersection over union of two quadrilaterals drawn on a [width] x [height] image (computed on a quarter-size mask). */
    fun quadIou(a: List<P>, b: List<P>, width: Int, height: Int): Double {
        val w = max(1, width / 4); val h = max(1, height / 4)
        fun mask(p: List<P>) = Mat.zeros(h, w, CvType.CV_8U).also {
            Imgproc.fillPoly(it, listOf(MatOfPoint(*p.map { q -> Point(q.x / 4, q.y / 4) }.toTypedArray())), Scalar(255.0))
        }
        val x = mask(a); val y = mask(b); val i = Mat(); val u = Mat()
        Core.bitwise_and(x, y, i); Core.bitwise_or(x, y, u)
        val result = Core.countNonZero(i).toDouble() / max(1, Core.countNonZero(u))
        listOf(x, y, i, u).forEach { it.release() }
        return result
    }

    /**
     * Blind filter measures on [page] (RGB, as [MatFilters.look] takes and returns) against masks made from the page
     * before any filter ([Masks]): paper σL* (evenness of the white), contrast (paper L* minus ink L*), clip% (share of the
     * mid tones, which should survive, that ended at L* ≥ 99 or ≤ 1), cast (chroma of the paper's mean colour), noise
     * (σ of the luminance minus its 5 x 5 blur on flat paper) and sharp (variance of the Laplacian around the ink).
     */
    fun blindScores(page: Mat, masks: Masks): BlindScores {
        val rgb = Mat()
        if (page.channels() == 3) page.copyTo(rgb) else Imgproc.cvtColor(page, rgb, Imgproc.COLOR_GRAY2RGB)
        val lab8 = Mat(); Imgproc.cvtColor(rgb, lab8, Imgproc.COLOR_RGB2Lab)
        val lab = Mat(); lab8.convertTo(lab, CvType.CV_32FC3)
        val channels = ArrayList<Mat>(); Core.split(lab, channels)
        val l = channels[0]; Core.multiply(l, Scalar(100.0 / 255.0), l)
        val mean = MatOfDouble(); val std = MatOfDouble()
        Core.meanStdDev(l, mean, std, masks.paper)
        val paperL = mean.toArray()[0]; val paperSigma = std.toArray()[0]
        val inkL = if (Core.countNonZero(masks.ink) > 0) Core.mean(l, masks.ink).`val`[0] else Double.NaN
        val clip = if (Core.countNonZero(masks.mid) == 0) Double.NaN else {
            fun share(threshold: Double, above: Boolean): Int {
                val t = Mat(); Imgproc.threshold(l, t, threshold, 255.0, if (above) Imgproc.THRESH_BINARY else Imgproc.THRESH_BINARY_INV)
                val t8 = Mat(); t.convertTo(t8, CvType.CV_8U)
                val on = Mat(); Core.bitwise_and(t8, masks.mid, on)
                val n = Core.countNonZero(on)
                t.release(); t8.release(); on.release()
                return n
            }
            (share(99.0, true) + share(1.0, false)).toDouble() / Core.countNonZero(masks.mid) * 100
        }
        val a = Core.mean(channels[1], masks.paper).`val`[0] - 128.0
        val b = Core.mean(channels[2], masks.paper).`val`[0] - 128.0
        val gray = Mat(); Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
        val gf = Mat(); gray.convertTo(gf, CvType.CV_32F)
        val blur = Mat(); Imgproc.GaussianBlur(gf, blur, Size(5.0, 5.0), 0.0)
        val hp = Mat(); Core.subtract(gf, blur, hp)
        val nm = MatOfDouble(); val ns = MatOfDouble(); Core.meanStdDev(hp, nm, ns, masks.flatPaper)
        val sharp = if (Core.countNonZero(masks.textArea) > 0) {
            val lap = Mat(); Imgproc.Laplacian(gf, lap, CvType.CV_32F)
            val lm = MatOfDouble(); val ls = MatOfDouble(); Core.meanStdDev(lap, lm, ls, masks.textArea)
            val v = ls.toArray()[0] * ls.toArray()[0]
            lap.release(); lm.release(); ls.release()
            v
        } else Double.NaN
        val result = BlindScores(paperSigma, paperL - inkL, clip, hypot(a, b), ns.toArray()[0], sharp)
        listOf(rgb, lab8, lab, gray, gf, blur, hp).forEach { it.release() }
        channels.forEach { it.release() }
        listOf(mean, std, nm, ns).forEach { it.release() }
        return result
    }

    /** Paper, ink and mid-tone masks of an unfiltered page (RGB), by Otsu on L*; ink counts only when clearly darker than the paper. */
    class Masks(val paper: Mat, val ink: Mat, val mid: Mat, val flatPaper: Mat, val textArea: Mat) {
        fun release() = listOf(paper, ink, mid, flatPaper, textArea).forEach { it.release() }
    }

    fun masksOf(page: Mat): Masks {
        val lab = Mat(); Imgproc.cvtColor(page, lab, Imgproc.COLOR_RGB2Lab)
        val l8 = Mat(); Core.extractChannel(lab, l8, 0)
        val split = Mat(); val otsu = Imgproc.threshold(l8, split, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        val paper = Mat(); Imgproc.threshold(l8, paper, otsu, 255.0, Imgproc.THRESH_BINARY)
        val paperMean = Core.mean(l8, paper).`val`[0]
        val inkRaw = Mat(); Imgproc.threshold(l8, inkRaw, max(0.0, min(otsu, paperMean - 40.0)), 255.0, Imgproc.THRESH_BINARY_INV)
        val ink = inkRaw
        val inkMean = if (Core.countNonZero(ink) > 0) Core.mean(l8, ink).`val`[0] else paperMean
        val mid = Mat()
        val brighterThanInk = Mat(); Imgproc.threshold(l8, brighterThanInk, inkMean + 10.0, 255.0, Imgproc.THRESH_BINARY)
        val darkerThanPaper = Mat(); Imgproc.threshold(l8, darkerThanPaper, paperMean - 10.0, 255.0, Imgproc.THRESH_BINARY_INV)
        Core.bitwise_and(brighterThanInk, darkerThanPaper, mid)
        val flat = Mat(); Imgproc.erode(paper, flat, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))
        val text = Mat(); Imgproc.dilate(ink, text, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))
        listOf(lab, l8, split, brighterThanInk, darkerThanPaper).forEach { it.release() }
        // An ink mask under 0.2% of the page is stray dark pixels, not text: contrast is then reported as missing.
        if (Core.countNonZero(ink) < 0.002 * ink.rows() * ink.cols()) ink.setTo(Scalar(0.0))
        return Masks(paper, ink, mid, flat, text)
    }

    // ---- loading and detection -----------------------------------------------------------------------------------

    /** The photo as OpenCV reads it: BGR with the EXIF orientation applied (the default of imread; no IGNORE_ORIENTATION flag). */
    fun loadUpright(file: File): Mat = Imgcodecs.imread(file.path, Imgcodecs.IMREAD_COLOR)

    fun scaledForAnalysis(bgr: Mat): Mat {
        val long = max(bgr.cols(), bgr.rows()).toDouble()
        if (long <= ANALYSIS_LONG_SIDE) return bgr.clone()
        val s = ANALYSIS_LONG_SIDE / long
        val out = Mat(); Imgproc.resize(bgr, out, Size(bgr.cols() * s, bgr.rows() * s), 0.0, 0.0, Imgproc.INTER_AREA)
        return out
    }

    /** Detects the page in [analysed] (BGR) as the app treats a captured photo: grey plus colour maps, no learned finder (`noml`). */
    /** T95: `model` (default none, as the app) runs the learned finder on the photo first; `finderMs` gets its time. */
    fun detect(analysed: Mat, mode: ScanMode, model: TfliteFormat.ParsedModel? = null, finderMs: MutableList<Double>? = null): RealDetection {
        val gray = Mat(); Imgproc.cvtColor(analysed, gray, Imgproc.COLOR_BGR2GRAY)
        val rgba = Mat(); Imgproc.cvtColor(analysed, rgba, Imgproc.COLOR_BGR2RGBA)
        val small = DocumentEdgeDetector.downscaledForMaps(rgba)
        val chroma = DocumentEdgeDetector.chromaMap(small ?: rgba)
        val planes = DocumentEdgeDetector.colourPlanes(small ?: rgba)
        try {
            val seg = if (model == null) null else {
                inferBenchSeg(model, gray, planes)
                val t0 = System.nanoTime()
                inferBenchSeg(model, gray, planes).also { finderMs?.add((System.nanoTime() - t0) / 1e6) }
            }
            val learned = learnedFor(gray, planes)
            DocumentEdgeDetector.detect(gray, chroma, planes, seg, mode, learned)
            val t = System.nanoTime()
            val det = DocumentEdgeDetector.detect(gray, chroma, planes, seg, mode, learned)
            val ms = (System.nanoTime() - t) / 1e6
            val q = det.quad
            // The app's own post-capture gate: cards are exempt from the area floor, pages are not.
            val minArea = if (mode == ScanMode.ID_CARD) 0f else DocumentDetection.MIN_PAGE_AREA
            val usable = q != null && counts(det, minArea)
            val corners = q?.let { listOf(it.topLeft, it.topRight, it.bottomRight, it.bottomLeft).map { p -> P(p.x * analysed.cols().toDouble(), p.y * analysed.rows().toDouble()) } }
            return RealDetection(usable, corners, det.confidence, ms, det.mlPageScore, det)
        } finally {
            listOf(gray, rgba, chroma, planes).forEach { it.release() }
            small?.release()
        }
    }

    /** The labelled page cut out flat (RGB), its long side [PAGE_LONG_SIDE] at most. */
    fun cutOut(bgr: Mat, corners: List<P>): Mat {
        val c = corners.map { P(it.x * bgr.cols(), it.y * bgr.rows()) }
        val w = (hypot(c[1].x - c[0].x, c[1].y - c[0].y) + hypot(c[2].x - c[3].x, c[2].y - c[3].y)) / 2
        val h = (hypot(c[3].x - c[0].x, c[3].y - c[0].y) + hypot(c[2].x - c[1].x, c[2].y - c[1].y)) / 2
        val k = min(1.0, PAGE_LONG_SIDE / max(w, h))
        val outW = max(8, (w * k).toInt()); val outH = max(8, (h * k).toInt())
        val src = MatOfPoint2f(*c.map { Point(it.x, it.y) }.toTypedArray())
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point(outW - 1.0, 0.0), Point(outW - 1.0, outH - 1.0), Point(0.0, outH - 1.0))
        val m = Imgproc.getPerspectiveTransform(src, dst)
        val out = Mat(); Imgproc.warpPerspective(bgr, out, m, Size(outW.toDouble(), outH.toDouble()), Imgproc.INTER_LINEAR)
        val rgb = Mat(); Imgproc.cvtColor(out, rgb, Imgproc.COLOR_BGR2RGB)
        listOf(src, dst, m, out).forEach { it.release() }
        return rgb
    }

    // ---- the command ---------------------------------------------------------------------------------------------

    class PhotoResult(val name: String, val scene: String, val width: Int, val height: Int, val truth: List<P>?,
                      val document: RealDetection, val idCard: RealDetection,
                      val filterRows: Map<String, BlindScores>)

    /** Runs every labelled photo of [dir] ([labelsFile] defaults to labels.json in it). Names in the result are anonymous: scene and a running number. */
    fun ingest(dir: File, labelsFile: File = File(dir, "labels.json"), withFilters: Boolean = true): List<PhotoResult> {
        val labels = parseLabels(labelsFile.readText())
        val counters = HashMap<String, Int>()
        return labels.map { label ->
            val file = File(dir, label.file)
            require(file.isFile) { "photo not found: ${label.file}" }
            val bgr = loadUpright(file)
            require(!bgr.empty()) { "photo cannot be read: ${label.file}" }
            val n = counters.merge(label.scene, 1, Int::plus)!!
            val name = "%s_%02d".format(label.scene, n)
            val analysed = scaledForAnalysis(bgr)
            val doc = detect(analysed, ScanMode.DOCUMENT)
            val id = detect(analysed, ScanMode.ID_CARD)
            val truthPx = label.corners?.map { P(it.x * analysed.cols(), it.y * analysed.rows()) }
            val filterRows = LinkedHashMap<String, BlindScores>()
            if (withFilters && label.corners != null) {
                val page = cutOut(bgr, label.corners)
                val masks = masksOf(page)
                filterRows["input"] = blindScores(page, masks)
                filterRows["ENHANCED"] = AutoEnhance.apply(page.clone()).let { e -> blindScores(e, masks).also { e.release() } }
                FILTERS.forEach { f ->
                    listOf(false, true).forEach { enhance ->
                        if (f == PageFilter.ORIGINAL && enhance) return@forEach
                        val out = MatFilters.look(page.clone(), f, PageAdjustments(enhance = enhance))
                        filterRows["${f.name} ${if (enhance) "on" else "off"}"] = blindScores(out, masks)
                        out.release()
                    }
                }
                masks.release(); page.release()
            }
            val result = PhotoResult(name, label.scene, analysed.cols(), analysed.rows(), truthPx, doc, id, filterRows)
            bgr.release(); analysed.release()
            result
        }
    }

    private fun isCardScene(scene: String) = scene.startsWith("id")

    fun report(results: List<PhotoResult>, log: (String) -> Unit, perPhoto: Boolean) {
        log("scene | found | err% | IoU | ms | conf | mlPage     (own mode: ID mode for id_* scenes, document mode otherwise; the other mode on the next line)")
        class Tally(var total: Int = 0, var found: Int = 0, var under2: Int = 0, var iou: Double = 0.0)
        val tallies = LinkedHashMap<String, Tally>()
        fun line(name: String, det: RealDetection, truth: List<P>?, w: Int, h: Int): Pair<Double, Double>? {
            if (!det.usable || det.corners == null) {
                log("$name | false | - | 0 | %.1f | %.2f | %.2f".format(det.ms, det.confidence, det.mlPage)); return null
            }
            if (truth == null) { log("$name | true | - | - | %.1f | %.2f | %.2f".format(det.ms, det.confidence, det.mlPage)); return null }
            val err = cornerErrorPct(truth, det.corners, w, h)
            val o = quadIou(truth, det.corners, w, h)
            log("$name | true | %.2f | %.3f | %.1f | %.2f | %.2f".format(err, o, det.ms, det.confidence, det.mlPage))
            return err to o
        }
        results.forEach { r ->
            val card = isCardScene(r.scene)
            val own = if (card) r.idCard else r.document
            val other = if (card) r.document else r.idCard
            val ownStats = line(r.name, own, r.truth, r.width, r.height)
            val t = tallies.getOrPut("${r.scene} (${if (card) "ID" else "document"} mode)") { Tally() }
            t.total++
            if (own.usable) t.found++
            if (ownStats != null) { if (ownStats.first < 2.0) t.under2++; t.iou += ownStats.second }
            log("    ${if (card) "document" else "ID"} mode:")
            line("    ${r.name}", other, r.truth, r.width, r.height)
        }
        results.groupBy { it.scene }.forEach { (scene, list) ->
            if (scene == "nopage") {
                log("no-page photos cropped: document mode ${list.count { it.document.usable }}/${list.size}, ID mode ${list.count { it.idCard.usable }}/${list.size}")
            }
        }
        tallies.forEach { (key, t) ->
            if (key.startsWith("nopage")) return@forEach
            log("real $key: found ${t.found}/${t.total}, under 2% err: ${t.under2}/${t.total}, mean IoU ${"%.3f".format(if (t.total == 0) 0.0 else t.iou / max(1, t.found))}")
        }
        val withFilters = results.filter { it.filterRows.isNotEmpty() }
        if (withFilters.isEmpty()) return
        val header = "%-14s | %7s | %8s | %6s | %5s | %5s | %7s".format("filter", "paperSigL", "contrast", "clip%", "cast", "noise", "sharp")
        fun mean(values: List<Double>): Double = values.filter { !it.isNaN() }.let { if (it.isEmpty()) Double.NaN else it.average() }
        fun row(name: String, scores: List<BlindScores>) = log("%-14s | %7.2f | %8.1f | %6.2f | %5.1f | %5.2f | %7.0f".format(name,
            mean(scores.map { it.paperSigmaL }), mean(scores.map { it.contrast }), mean(scores.map { it.clip }),
            mean(scores.map { it.cast }), mean(scores.map { it.noise }), mean(scores.map { it.sharp })))
        withFilters.groupBy { it.scene }.forEach { (scene, list) ->
            log("\n== filters, $scene (mean of ${list.size} photo${if (list.size == 1) "" else "s"}; blind measures on the labelled page)")
            log(header)
            list.first().filterRows.keys.forEach { f -> row(f, list.map { it.filterRows.getValue(f) }) }
        }
        if (perPhoto) withFilters.forEach { r ->
            log("\n== ${r.name}"); log(header)
            r.filterRows.forEach { (f, s) -> row(f, listOf(s)) }
        }
    }

    fun run(args: Array<String>) {
        if ("selftest" in args) { RealBenchSelfTest.run(); return }
        val folder = args.firstOrNull { it.startsWith("photos=") }?.removePrefix("photos=")
            ?: error("usage: real photos=<folder> [labels=<labels.json>] [out=<file>] [nofilters] [perphoto]   |   real selftest")
        val labels = args.firstOrNull { it.startsWith("labels=") }?.removePrefix("labels=")?.let { File(it) } ?: File(folder, "labels.json")
        val outFile = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=")?.let { File(it).apply { absoluteFile.parentFile?.mkdirs(); writeText("") } }
        val log: (String) -> Unit = { println(it); outFile?.appendText(it + "\n") }
        report(ingest(File(folder), labels, "nofilters" !in args), log, "perphoto" in args)
    }
}

/** A just-enough JSON reader (objects, lists, strings, numbers, true, false, null) so the bench needs no library. */
private class MiniJson(private val s: String) {
    private var i = 0
    fun value(): Any? {
        ws()
        val v = when (val c = s.getOrNull(i) ?: error("labels.json: unexpected end")) {
            '{' -> obj()
            '[' -> list()
            '"' -> str()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); null }
            else -> if (c == '-' || c.isDigit()) num() else error("labels.json: unexpected '$c' at $i")
        }
        ws()
        return v
    }
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun expect(word: String) { if (!s.startsWith(word, i)) error("labels.json: expected $word at $i"); i += word.length }
    private fun obj(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>(); i++; ws()
        if (s[i] == '}') { i++; return m }
        while (true) {
            ws(); val k = str(); ws(); if (s[i] != ':') error("labels.json: ':' expected at $i"); i++
            m[k] = value(); ws()
            if (s[i] == ',') { i++; continue }
            if (s[i] == '}') { i++; return m }
            error("labels.json: ',' or '}' expected at $i")
        }
    }
    private fun list(): List<Any?> {
        val l = ArrayList<Any?>(); i++; ws()
        if (s[i] == ']') { i++; return l }
        while (true) {
            l += value(); ws()
            if (s[i] == ',') { i++; continue }
            if (s[i] == ']') { i++; return l }
            error("labels.json: ',' or ']' expected at $i")
        }
    }
    private fun str(): String {
        if (s[i] != '"') error("labels.json: string expected at $i")
        i++; val b = StringBuilder()
        while (s[i] != '"') {
            if (s[i] == '\\') {
                i++
                when (val e = s[i]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                    'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> b.append(e)
                }
            } else b.append(s[i])
            i++
        }
        i++
        return b.toString()
    }
    private fun num(): Double {
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
        return s.substring(start, i).toDouble()
    }
}

/** `real selftest`: the metrics and the ingest path on a synthetic photo stored sideways with an EXIF orientation tag. */
object RealBenchSelfTest {
    private fun check(ok: Boolean, what: String) { if (!ok) throw AssertionError("selftest failed: $what") else println("ok: $what") }
    private fun near(a: Double, b: Double, tol: Double) = Math.abs(a - b) <= tol

    /** A JPEG with an EXIF APP1 segment that says "Orientation = [orientation]" inserted after the SOI marker. */
    fun withOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
        val tiff = byteArrayOf(0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
        val body = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }

    private val TRUTH = listOf(P(0.20, 0.15), P(0.80, 0.20), P(0.78, 0.85), P(0.22, 0.80))

    /** The upright synthetic photo: grey desk, a light page with ruled "text" lines inside [TRUTH], a faint warm tint. */
    fun upright(w: Int = 800, h: Int = 600): Mat {
        val m = Mat(h, w, CvType.CV_8UC3, Scalar(70.0, 78.0, 84.0))
        val px = TRUTH.map { Point(it.x * w, it.y * h) }
        Imgproc.fillConvexPoly(m, MatOfPoint(*px.toTypedArray()), Scalar(215.0, 225.0, 235.0))
        var y = 0.28
        while (y < 0.76) {
            Imgproc.line(m, Point(0.30 * w, y * h), Point(0.70 * w, y * h), Scalar(60.0, 60.0, 60.0), 2)
            y += 0.04
        }
        return m
    }

    fun run() {
        val square = listOf(P(0.0, 0.0), P(100.0, 0.0), P(100.0, 100.0), P(0.0, 100.0))
        check(near(RealBench.cornerErrorPct(square, square, 100, 100), 0.0, 1e-9), "identical corners: error 0")
        check(near(RealBench.quadIou(square, square, 100, 100), 1.0, 1e-9), "identical corners: IoU 1")
        // Every corner 10 px out on a 300 x 400 frame (diagonal 500): 2% of the diagonal.
        val moved = square.map { P(it.x + 6.0, it.y + 8.0) }
        check(near(RealBench.cornerErrorPct(square, moved, 300, 400), 2.0, 1e-9), "corners 10 px out on a 500 px diagonal: 2%")
        val half = listOf(P(50.0, 0.0), P(150.0, 0.0), P(150.0, 100.0), P(50.0, 100.0))
        check(near(RealBench.quadIou(square, half, 400, 400), 1.0 / 3.0, 0.06), "half-shifted squares: IoU about 1/3 (quarter-size mask)")

        val labels = RealBench.parseLabels("""{"photos":[{"file":"a.jpg","scene":"document","corners":[[0.2,0.15],[0.8,0.2],[0.78,0.85],[0.22,0.8]]},
            {"file":"b.jpg","scene":"nopage","corners":null}]}""")
        check(labels.size == 2 && labels[0].corners!!.size == 4 && labels[1].corners == null, "labels.json parses, null corners mean no page")

        val dir = File.createTempFile("realbench", "").apply { delete(); mkdirs() }
        try {
            val upright = upright()
            // Stored sideways (rotated 90 degrees anticlockwise) with Orientation 6: a viewer turns it back 90 degrees clockwise.
            val sideways = Mat(); Core.rotate(upright, sideways, Core.ROTATE_90_COUNTERCLOCKWISE)
            val bytes = MatOfByte(); Imgcodecs.imencode(".jpg", sideways, bytes)
            File(dir, "a.jpg").writeBytes(withOrientation(bytes.toArray(), 6))
            val desk = Mat(600, 800, CvType.CV_8UC3, Scalar(70.0, 78.0, 84.0)); Imgcodecs.imencode(".jpg", desk, bytes)
            File(dir, "b.jpg").writeBytes(bytes.toArray())
            File(dir, "labels.json").writeText("""{"photos":[{"file":"a.jpg","scene":"document","corners":[[0.2,0.15],[0.8,0.2],[0.78,0.85],[0.22,0.8]]},{"file":"b.jpg","scene":"nopage"}]}""")
            val loaded = RealBench.loadUpright(File(dir, "a.jpg"))
            check(loaded.cols() == 800 && loaded.rows() == 600, "EXIF orientation applied: the sideways file loads upright (800 x 600)")
            val results = RealBench.ingest(dir)
            val a = results[0]
            check(a.name == "document_01" && results[1].name == "nopage_01", "photo names are anonymous scene numbers")
            check(a.document.usable && a.document.corners != null, "detector finds the synthetic page in document mode")
            val err = RealBench.cornerErrorPct(a.truth!!, a.document.corners!!, a.width, a.height)
            val iou = RealBench.quadIou(a.truth, a.document.corners!!, a.width, a.height)
            check(err < 2.0 && iou > 0.95, "corner error ${"%.2f".format(err)}% and IoU ${"%.3f".format(iou)} on the synthetic page")
            check(!results[1].document.usable, "no page found on the empty desk")
            val input = a.filterRows.getValue("input"); val bw = a.filterRows.getValue("BW off")
            check(input.paperSigmaL < 6.0, "flat synthetic paper has a small paper sigma (${"%.2f".format(input.paperSigmaL)})")
            check(input.contrast > 40.0, "ruled lines give a clear contrast (${"%.1f".format(input.contrast)})")
            check(input.cast > 1.0, "the warm tint of the paper shows as a cast (${"%.1f".format(input.cast)})")
            check(bw.cast < input.cast, "BW removes the cast (${"%.1f".format(bw.cast)} < ${"%.1f".format(input.cast)})")
            val lines = ArrayList<String>(); RealBench.report(results, { lines += it }, false)
            check(lines.any { it.startsWith("real document (document mode): found 1/1") }, "the report summarises the document photos")
            check(lines.any { it.startsWith("no-page photos cropped: document mode 0/1") }, "the report counts no-page false crops")
        } finally { dir.deleteRecursively() }
        println("real selftest: PASS")
    }
}
