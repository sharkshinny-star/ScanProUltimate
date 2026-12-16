import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.imaging.MatFilters
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/*
 * Enhancement and readability benchmark for the app's page filters (MatFilters.kt, compiled unchanged), the
 * measuring stick the roadmap asks for ("score each filter ... then tune, instead of judging by eye").
 *
 * A known flat page (ink text, coloured patches, paper of a known colour) is degraded the ways a photographed,
 * already-cropped page really is: a warm colour cast, a brightness ramp across the page, a corner shadow, dim noisy
 * light, a sheen of glare. Each of the app's filters then runs on each degraded page, and the output is scored
 * against the undegraded original using masks taken from the original:
 *
 *   contrast  mean paper luminance minus mean ink luminance (higher reads better); the original is about 211
 *   bgStd     the paper's luminance spread (lower is a cleaner, more even background)
 *   blown%    share of paper pixels at luminance 252 and up (whites clipped flat by over-enhancement)
 *   crushed%  share of ink pixels at luminance 3 and down (black-and-white output is expected to crush ink)
 *   halo      mean brightness overshoot above the paper level in a ring around the ink strokes (unsharp halos)
 *   dE        mean CIE Lab distance of the five colour patches from their true colours (colour fidelity; for GRAY
 *             and BW it measures desaturation and is reported only for completeness)
 *   faint%    how much of the faint content survives: a pencil-grey line and a highlighter bar are drawn on the
 *             original, and their Lab distinctness from the surrounding paper is measured again on the output, as a
 *             share of the original distinctness. 100 means fully kept, 0 means wiped out; this is the real harm
 *             behind a high blown% (a clean white background is fine until it eats the pencil notes)
 *
 * What a good filter does: raise contrast, cut bgStd, keep blown%, halo and dE low. The "input" row is the degraded
 * page before any filter, so each filter's row can be read as repair against that baseline. OCR word accuracy on a
 * phone (ML Kit) is the follow-up the roadmap names; nothing here substitutes for it.
 */

private const val PW = 1000
private const val PH = 1400

private class Patch(val rect: Rect, val color: Scalar)

/** Content much fainter than ink: pencil marks and highlighter, the first casualties of over-enhancement. */
private class FaintElement(val name: String, val rect: Rect)

private class PageTruth(val rgb: Mat, val inkMask: Mat, val paperMask: Mat, val haloRing: Mat, val patches: List<Patch>, val paper: Scalar, val faint: List<FaintElement>)

private fun renderTruth(): PageTruth {
    val img = BufferedImage(PW, PH, BufferedImage.TYPE_INT_RGB)
    val g = img.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    val paper = Color(248, 247, 242)
    g.color = paper
    g.fillRect(0, 0, PW, PH)
    g.color = Color(30, 30, 34)
    val random = Random(7)
    val words = listOf("Invoice", "Total", "ScanPro", "Quantity", "Amount", "Payment", "Reference", "Tax", "Subtotal", "Date")
    var y = 120f
    g.font = Font(Font.SANS_SERIF, Font.BOLD, 44)
    g.drawString("Subtotal Balance Payment", 80f, y)
    y += 70f
    while (y < PH - 260f) {
        val small = random.nextInt(4) == 0
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, if (small) 17 else 26)
        val text = StringBuilder()
        while (g.fontMetrics.stringWidth(text.toString()) < (PW - 160) * (0.55f + random.nextFloat() * 0.45f)) text.append(words[random.nextInt(words.size)]).append(' ')
        g.drawString(text.toString().trim(), 80f, y)
        if (random.nextInt(9) == 0) { g.stroke = BasicStroke(2f); g.drawLine(80, (y - 18).toInt(), PW - 80, (y - 18).toInt()) }
        y += if (small) 28f else 42f
    }
    // Faint content: a pencil-grey line and a pale highlighter bar. Over-enhancement wipes these out first.
    val faint = ArrayList<FaintElement>()
    run {
        val pencil = Rect(80, PH - 320, 600, 36)
        g.color = Color(176, 176, 176)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 26)
        g.drawString("pencil note in light grey pencil note", pencil.x.toFloat(), (pencil.y + 28).toFloat())
        faint += FaintElement("pencil", pencil)
        val mark = Rect(700, PH - 320, 220, 36)
        g.color = Color(250, 238, 150)
        g.fillRect(mark.x, mark.y, mark.width, mark.height)
        faint += FaintElement("highlight", mark)
    }

    // Five colour patches of known colour along the bottom, like a letterhead or a chart.
    val colors = listOf(Color(200, 40, 40), Color(40, 140, 60), Color(40, 70, 180), Color(220, 170, 30), Color(120, 60, 150))
    val patches = ArrayList<Patch>()
    colors.forEachIndexed { i, c ->
        val r = Rect(80 + i * 176, PH - 200, 140, 110)
        g.color = c
        g.fillRect(r.x, r.y, r.width, r.height)
        patches += Patch(r, Scalar(c.red.toDouble(), c.green.toDouble(), c.blue.toDouble()))
    }
    g.dispose()
    val rgb = bufToMat(img)
    Imgproc.cvtColor(rgb, rgb, Imgproc.COLOR_BGR2RGB)

    // Masks from the clean original: ink is dark, paper is bright and clear of ink and patches.
    val gray = Mat()
    Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
    val ink = Mat()
    Imgproc.threshold(gray, ink, 100.0, 255.0, Imgproc.THRESH_BINARY_INV)
    patches.forEach { Imgproc.rectangle(ink, it.rect, Scalar(0.0), -1) }
    val inkWide = Mat()
    val inkNear = Mat()
    val k7 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
    val k3 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
    Imgproc.dilate(ink, inkWide, k7)
    Imgproc.dilate(ink, inkNear, k3)
    val haloRing = Mat()
    Core.subtract(inkWide, inkNear, haloRing)
    val paperMask = Mat()
    Imgproc.threshold(gray, paperMask, 200.0, 255.0, Imgproc.THRESH_BINARY)
    Core.subtract(paperMask, inkWide, paperMask)
    patches.forEach { p -> Imgproc.rectangle(paperMask, Rect(p.rect.x - 6, p.rect.y - 6, p.rect.width + 12, p.rect.height + 12), Scalar(0.0), -1) }
    faint.forEach { p -> Imgproc.rectangle(paperMask, Rect(p.rect.x - 6, p.rect.y - 6, p.rect.width + 12, p.rect.height + 12), Scalar(0.0), -1) }
    listOf(gray, ink, inkWide, inkNear, k7, k3).forEach(Mat::release)
    return PageTruth(rgb, Mat(), paperMask, haloRing, patches, Scalar(248.0, 247.0, 242.0), faint).also { truth ->
        // The ink mask proper (eroded-free original) is rebuilt here so the metrics sample real stroke pixels.
        val g2 = Mat(); Imgproc.cvtColor(rgb, g2, Imgproc.COLOR_RGB2GRAY)
        Imgproc.threshold(g2, truth.inkMask, 90.0, 255.0, Imgproc.THRESH_BINARY_INV)
        truth.patches.forEach { Imgproc.rectangle(truth.inkMask, it.rect, Scalar(0.0), -1) }
        g2.release()
    }
}

/** A multiplicative light field (per-channel gains that vary across the page) plus noise and blur. */
private fun degrade(truth: Mat, name: String): Mat {
    val f = Mat()
    truth.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
    val gain = Mat(PH, PW, CvType.CV_32FC3)
    val row = FloatArray(PW * 3)
    for (y in 0 until PH) {
        for (x in 0 until PW) {
            val fx = x.toDouble() / PW
            val fy = y.toDouble() / PH
            var r = 1.0; var g = 1.0; var b = 1.0
            when (name) {
                "warm_cast" -> { r = 1.02; g = 0.97; b = 0.84 }
                "side_ramp" -> { val d = 1.0 - 0.45 * fx; r = d * 1.03; g = d * 0.99; b = d * 0.90 }
                "corner_shadow" -> {
                    val dist = Math.hypot(fx - 1.0, fy - 1.0)
                    val d = (0.52 + 0.48 * (dist / 0.9).coerceAtMost(1.0))
                    r = d; g = d; b = d * 0.96
                }
                "dim_noisy" -> { r = 0.42; g = 0.42; b = 0.40 }
                "glare_sheen" -> {
                    val dist = Math.hypot((fx - 0.65) * 1.4, (fy - 0.3) * 2.0)
                    val boost = 1.0 + 0.5 * Math.exp(-dist * dist * 14)
                    r = boost; g = boost; b = boost
                }
            }
            row[x * 3] = r.toFloat(); row[x * 3 + 1] = g.toFloat(); row[x * 3 + 2] = b.toFloat()
        }
        gain.put(y, 0, row)
    }
    Core.multiply(f, gain, f)
    Core.min(f, Scalar(1.0, 1.0, 1.0), f)
    val out = Mat()
    f.convertTo(out, CvType.CV_8UC3, 255.0)
    f.release(); gain.release()
    if (name == "dim_noisy") {
        val noise = Mat(PH, PW, CvType.CV_8UC3)
        Core.randn(noise, 0.0, 8.0)
        Core.add(out, noise, out)
        noise.release()
        Imgproc.GaussianBlur(out, out, Size(3.0, 3.0), 0.0)
    }
    return out
}

private class Scores(val contrast: Double, val bgStd: Double, val blown: Double, val crushed: Double, val halo: Double, val dE: Double, val faint: Double)

/** Mean Lab distance between the faint elements and the paper around them, on any image (1- or 3-channel). */
private fun faintDistinctness(image: Mat, truth: PageTruth): Double {
    val rgb = Mat()
    if (image.channels() == 3) image.copyTo(rgb) else Imgproc.cvtColor(image, rgb, Imgproc.COLOR_GRAY2RGB)
    val lab = Mat()
    Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
    val paper = Core.mean(lab, truth.paperMask).`val`
    var sum = 0.0
    truth.faint.forEach { e ->
        val m = Core.mean(lab.submat(e.rect)).`val`
        sum += Math.sqrt((m[0] - paper[0]) * (m[0] - paper[0]) + (m[1] - paper[1]) * (m[1] - paper[1]) + (m[2] - paper[2]) * (m[2] - paper[2]))
    }
    rgb.release(); lab.release()
    return sum / truth.faint.size
}

private fun score(rgb: Mat, truth: PageTruth, faintTruth: Double = 1.0): Scores {
    val gray = Mat()
    val source = if (rgb.channels() == 1) rgb else { Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY); gray }
    fun meanOn(mask: Mat) = Core.mean(source, mask).`val`[0]
    val paperMean = meanOn(truth.paperMask)
    val inkMean = meanOn(truth.inkMask)
    val std = MatOfDouble(); val mean = MatOfDouble()
    Core.meanStdDev(source, mean, std, truth.paperMask)
    val bgStd = std.toArray()[0]
    fun clippedShare(mask: Mat, threshold: Double, above: Boolean): Double {
        val clipped = Mat()
        Imgproc.threshold(source, clipped, threshold, 255.0, if (above) Imgproc.THRESH_BINARY else Imgproc.THRESH_BINARY_INV)
        val onMask = Mat()
        Core.bitwise_and(clipped, mask, onMask)
        val share = Core.countNonZero(onMask).toDouble() / max(1, Core.countNonZero(mask))
        clipped.release(); onMask.release()
        return share
    }
    val blown = clippedShare(truth.paperMask, 251.0, true)
    val crushed = clippedShare(truth.inkMask, 4.0, false)
    val halo = (Core.mean(source, truth.haloRing).`val`[0] - paperMean).coerceAtLeast(0.0)
    // Colour fidelity of the patches in Lab; a grayscale result keeps L only, so its dE mostly measures desaturation.
    var dE = 0.0
    if (rgb.channels() == 3) {
        val lab = Mat(); Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
        val truthLab = Mat(); Imgproc.cvtColor(truth.rgb, truthLab, Imgproc.COLOR_RGB2Lab)
        truth.patches.forEach { p ->
            val a = Core.mean(lab.submat(p.rect)).`val`
            val b = Core.mean(truthLab.submat(p.rect)).`val`
            dE += Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]))
        }
        dE /= truth.patches.size
        lab.release(); truthLab.release()
    } else dE = Double.NaN
    std.release(); mean.release()
    if (source === gray) gray.release()
    val faint = 100.0 * faintDistinctness(rgb, truth) / faintTruth
    return Scores(paperMean - inkMean, bgStd, blown, crushed, halo, dE, faint)
}

/*
 * R183 (T98): the old `enhance` table printed blown 100% / crushed ~100% / bgStd 0.0 for every filter. Those numbers were
 * true, not a fault in the masks: since T50 the default look runs Enhance first and every document filter maps the paper
 * to pure white and the ink to pure black (the T50 table shows the same, paper L* 100 / ink L* 0), so "paper at 252 and
 * up" and "ink at 3 and down", measured on the paper and ink masks, counted the filters' purpose as harm and saturated.
 * The table now measures what can go wrong instead:
 *
 *   contrast  text contrast, paper L* minus ink L* (0..100) on the original's masks; dC is the change from the
 *             unfiltered page (Original). Target: no filter lowers it (dC >= -0.5)
 *   dE        colour fidelity: CIE76 Lab distance (L* 0..100) of each colour patch's inner area from its true colour,
 *             mean of the five patches (dEmax the worst one). Target under 6 for the colour filters (Auto, Colour);
 *             Grey and B&W drop colour by design, Whiteboard deliberately strengthens marker colours (reported only)
 *   clip%     share of patch and faint-mark pixels pushed to L* >= 99 or <= 1 (tones that should survive)
 *   faint%    the pencil line's and highlighter's Lab distinctness from the paper, as a share of the original's
 *
 * Then the same filters on the DocScanner dev split (real photos, bench only, never the test split), each page cut out
 * flat along its labelled corners: local text contrast against the page as photographed (strokes are pixels 12 L* darker
 * than the paper around them, so a shadow does not count as ink; contrast is that local paper L* minus the stroke's), and an
 * approximate colour fidelity: per-pixel Lab distance, after a 5 x 5 blur, on the clearly coloured pixels, against the
 * photo with its paper white-balanced to white (no ground truth exists for real photos; read it with the synthetic dE).
 */
private val ENHANCE_SCENES = listOf("clean", "warm_cast", "side_ramp", "corner_shadow", "dim_noisy", "glare_sheen", "dark_room", "hard_shadow", "colour_cast", "low_contrast")
private val ENHANCE_FILTERS = listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)

private class FidelityScores(val contrast: Double, val dE: Double, val dEmax: Double, val clip: Double, val faint: Double)

private fun labOf(image: Mat): Mat {
    val rgb = Mat()
    if (image.channels() == 3) image.copyTo(rgb) else Imgproc.cvtColor(image, rgb, Imgproc.COLOR_GRAY2RGB)
    val f = Mat(); rgb.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
    val lab = Mat(); Imgproc.cvtColor(f, lab, Imgproc.COLOR_RGB2Lab) // float: L* 0..100, a*, b* unscaled
    rgb.release(); f.release()
    return lab
}

private fun dist(a: DoubleArray, b: DoubleArray) = Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]))

private fun fidelity(image: Mat, truth: PageTruth, truthLab: Mat, faintTruth: Double): FidelityScores {
    val lab = labOf(image)
    val l = Mat(); Core.extractChannel(lab, l, 0)
    val contrast = Core.mean(l, truth.paperMask).`val`[0] - Core.mean(l, truth.inkMask).`val`[0]
    val dEs = truth.patches.map { p ->
        val inner = Rect(p.rect.x + 12, p.rect.y + 12, p.rect.width - 24, p.rect.height - 24)
        dist(Core.mean(lab.submat(inner)).`val`, Core.mean(truthLab.submat(inner)).`val`)
    }
    val content = Mat.zeros(truth.paperMask.size(), CvType.CV_8U)
    truth.patches.forEach { Imgproc.rectangle(content, it.rect, Scalar(255.0), -1) }
    truth.faint.forEach { Imgproc.rectangle(content, it.rect, Scalar(255.0), -1) }
    val hi = Mat(); Core.compare(l, Scalar(99.0), hi, Core.CMP_GE)
    val lo = Mat(); Core.compare(l, Scalar(1.0), lo, Core.CMP_LE)
    Core.bitwise_or(hi, lo, hi); Core.bitwise_and(hi, content, hi)
    val clip = 100.0 * Core.countNonZero(hi) / max(1, Core.countNonZero(content))
    val paper = Core.mean(lab, truth.paperMask).`val`
    val faint = truth.faint.map { dist(Core.mean(lab.submat(it.rect)).`val`, paper) }.average()
    listOf(lab, l, content, hi, lo).forEach(Mat::release)
    return FidelityScores(contrast, dEs.average(), dEs.max(), clip, 100.0 * faint / faintTruth)
}

fun enhanceBench(dump: String?) {
    val truth = renderTruth()
    val truthLab = labOf(truth.rgb)
    val faintTruth = run { val lab = labOf(truth.rgb); val paper = Core.mean(lab, truth.paperMask).`val`; truth.faint.map { dist(Core.mean(lab.submat(it.rect)).`val`, paper) }.average().also { lab.release() } }
    println("enhance bench (R183/T98): synthetic page, default look (Enhance on), desktop JVM")
    val clean = fidelity(truth.rgb, truth, truthLab, faintTruth)
    println("true page: contrast %.1f dE %.1f".format(clean.contrast, clean.dE))
    class Row(val scene: String, val filter: PageFilter, val s: FidelityScores, val input: FidelityScores)
    val rows = ArrayList<Row>()
    ENHANCE_SCENES.forEach { name ->
        val input = t50Degrade(truth.rgb, name)
        println("\n== $name")
        println("%-10s | %8s | %6s | %5s | %6s | %6s | %6s".format("filter", "contrast", "dC", "dE", "dEmax", "clip%", "faint%"))
        val base = fidelity(input, truth, truthLab, faintTruth)
        println("%-10s | %8.1f | %6s | %5.1f | %6.1f | %6.2f | %6.0f".format("ORIGINAL", base.contrast, "", base.dE, base.dEmax, base.clip, base.faint))
        ENHANCE_FILTERS.forEach { filter ->
            val out = MatFilters.look(input.clone(), filter, PageAdjustments.DEFAULT)
            val s = fidelity(out, truth, truthLab, faintTruth)
            rows += Row(name, filter, s, base)
            println("%-10s | %8.1f | %+6.1f | %5.1f | %6.1f | %6.2f | %6.0f".format(filter.name, s.contrast, s.contrast - base.contrast, s.dE, s.dEmax, s.clip, s.faint))
            if (dump != null) {
                val bgr = Mat()
                if (out.channels() == 3) Imgproc.cvtColor(out, bgr, Imgproc.COLOR_RGB2BGR) else out.copyTo(bgr)
                Imgcodecs.imwrite("$dump/enh_${name}_${filter.name}.png", bgr)
                bgr.release()
            }
            out.release()
        }
        if (dump != null) { val bgr = Mat(); Imgproc.cvtColor(input, bgr, Imgproc.COLOR_RGB2BGR); Imgcodecs.imwrite("$dump/enh_${name}_input.png", bgr); bgr.release() }
        input.release()
    }
    println("\nsynthetic summary (${ENHANCE_SCENES.size} scenes): filter | dE mean | dE worst (scene) | contrast mean | dC min | scenes with lower contrast")
    ENHANCE_FILTERS.forEach { f ->
        val r = rows.filter { it.filter == f }
        val worst = r.maxBy { it.s.dE }
        println("%-10s | %5.1f | %5.1f (%s) | %5.1f | %+5.1f | %d/%d".format(f.name, r.map { it.s.dE }.average(), worst.s.dE, worst.scene,
            r.map { it.s.contrast }.average(), r.minOf { it.s.contrast - it.input.contrast }, r.count { it.s.contrast < it.input.contrast - 0.5 }, r.size))
    }
    truthLab.release()
    docScannerFilters()
}

/** L* (0..100, float) of an RGB or grey image. */
private fun lightness(image: Mat): Mat { val lab = labOf(image); val l = Mat(); Core.extractChannel(lab, l, 0); lab.release(); return l }

/** The paper's L* around every pixel: a 15 x 15 maximum (strokes removed) smoothed by a 5 sigma blur. */
private fun localPaper(l: Mat): Mat {
    val p = Mat(); Imgproc.dilate(l, p, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 15.0)))
    Imgproc.GaussianBlur(p, p, Size(0.0, 0.0), 5.0); return p
}

/** Text strokes of the unfiltered page: at least 12 L* darker than the paper around them (a shadow is not a stroke). */
private fun localInkMask(l: Mat): Mat {
    val p = localPaper(l); Core.subtract(p, Scalar(12.0), p)
    val m = Mat(); Core.compare(l, p, m, Core.CMP_LT); p.release(); return m
}

/** Local text contrast: mean, over [ink], of the paper L* around each stroke pixel minus its own L*. */
private fun localContrast(image: Mat, ink: Mat): Double {
    val l = lightness(image); val p = localPaper(l)
    Core.subtract(p, l, p)
    return Core.mean(p, ink).`val`[0].also { l.release(); p.release() }
}

/** The filters on the DocScanner dev split (val), read-only: never the test split, nothing written next to the photos. */
private fun docScannerFilters() {
    val manifest = DatasetManifest.check(DatasetManifest.defaultFile().readText())
    val rows = manifest.rows.filter { it.source.startsWith("huggingface:Prj2-DocScanner/DocScanner") && it.split == "val" }
    val present = rows.filter { java.io.File("datasets", it.file).isFile }
    if (manifest.problems.isNotEmpty() || present.size < rows.size || rows.isEmpty()) {
        println("\nDocScanner dev: skipped (${present.size}/${rows.size} photos present, ${manifest.problems.size} manifest problems; run python3 -I fetch-docscanner.py)")
        return
    }
    class R(val id: String, val contrast: Double, val dC: Double, val dE: Double, val blind: BlindScores)
    val results = ENHANCE_FILTERS.associateWith { ArrayList<R>() }
    val inputBlind = ArrayList<BlindScores>()
    var colourPhotos = 0
    present.forEach { row ->
        val f = java.io.File("datasets", row.file)
        require(DatasetManifest.sha256(f) == row.sha256) { "${row.id}: file differs from the manifest" }
        val bgr = RealBench.loadUpright(f)
        val page = RealBench.cutOut(bgr, requireNotNull(row.polygon).map { P(it.x, it.y) })
        bgr.release()
        val masks = RealBench.masksOf(page)
        val ink = run { val l = lightness(page); localInkMask(l).also { l.release() } }
        val hasInk = Core.countNonZero(ink) >= 0.002 * ink.total()
        val base = if (hasInk) localContrast(page, ink) else Double.NaN
        // Reference colours: the photo with its paper balanced to white, blurred like the outputs.
        val paperRgb = Core.mean(page, masks.paper).`val`
        val ref = Mat(); Core.multiply(page, Scalar(255.0 / max(1.0, paperRgb[0]), 255.0 / max(1.0, paperRgb[1]), 255.0 / max(1.0, paperRgb[2])), ref)
        Imgproc.GaussianBlur(ref, ref, Size(5.0, 5.0), 0.0)
        val refLab = labOf(ref)
        val chroma = Mat(); run {
            val ch = ArrayList<Mat>(); Core.split(refLab, ch)
            val c = Mat(); Core.magnitude(ch[1], ch[2], c)
            val m1 = Mat(); Core.compare(c, Scalar(20.0), m1, Core.CMP_GT)
            val m2 = Mat(); Core.inRange(ch[0], Scalar(20.0), Scalar(92.0), m2)
            Core.bitwise_and(m1, m2, chroma)
            Imgproc.erode(chroma, chroma, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0)))
            (ch + listOf(c, m1, m2)).forEach(Mat::release)
        }
        val hasColour = Core.countNonZero(chroma) >= 0.005 * chroma.total()
        if (hasColour) colourPhotos++
        val flatMasks = RealBench.Masks(masks.flatPaper, masks.ink, masks.mid, masks.flatPaper, masks.textArea)
        inputBlind += RealBench.blindScores(page, flatMasks)
        System.getenv("BENCH_PROBE")?.let { re -> if (Regex(re).containsMatchIn(row.id)) {
            val pr = com.example.scanpro.imaging.AutoEnhance.Probe()
            com.example.scanpro.imaging.AutoEnhance.apply(page.clone(), true, true, pr).release()
            println("PROBE ${row.id}: glareCells=${pr.glareCells} glareLift=${pr.glareLift} ghostLifted=${pr.ghostLifted} ghostShare=${pr.ghostShare} ghostDepth=${pr.ghostDepth} ghostSharp=${pr.ghostSharp} sharpShare=${pr.ghostSharpShare} usualPaper=${pr.usualPaper} printDepth=${pr.printDepth} paperShare=${pr.paperShare} ghostStep=${pr.ghostStep}")
        } }
        ENHANCE_FILTERS.forEach { filter ->
            val out = MatFilters.look(page.clone(), filter, PageAdjustments.DEFAULT)
            System.getenv("T123_DUMP")?.let { d -> if (filter == PageFilter.AUTO && Regex(System.getenv("T123_IDS") ?: "x").containsMatchIn(row.id)) {
                val b = Mat(); Imgproc.cvtColor(out, b, Imgproc.COLOR_RGB2BGR); Imgcodecs.imwrite("$d/${row.id}-auto.png", b)
                val e = com.example.scanpro.imaging.AutoEnhance.apply(page.clone()); Imgproc.cvtColor(e, b, Imgproc.COLOR_RGB2BGR); Imgcodecs.imwrite("$d/${row.id}-enh.png", b); e.release()
                Imgproc.cvtColor(page, b, Imgproc.COLOR_RGB2BGR); Imgcodecs.imwrite("$d/${row.id}-in.png", b); b.release() } }
            val c = if (hasInk) localContrast(out, ink) else Double.NaN
            val dE = if (!hasColour) Double.NaN else {
                val blurred = Mat()
                if (out.channels() == 3) out.copyTo(blurred) else Imgproc.cvtColor(out, blurred, Imgproc.COLOR_GRAY2RGB)
                Imgproc.GaussianBlur(blurred, blurred, Size(5.0, 5.0), 0.0)
                val lab = labOf(blurred)
                val diff = Mat(); Core.subtract(lab, refLab, diff)
                val sq = Mat(); Core.multiply(diff, diff, sq)
                val ch = ArrayList<Mat>(); Core.split(sq, ch)
                val sum = Mat(); Core.add(ch[0], ch[1], sum); Core.add(sum, ch[2], sum); Core.sqrt(sum, sum)
                Core.mean(sum, chroma).`val`[0].also { (ch + listOf(blurred, lab, diff, sq, sum)).forEach(Mat::release) }
            }
            results.getValue(filter) += R(row.id, c, c - base, dE, RealBench.blindScores(out, flatMasks))
            out.release()
        }
        // BENCH_STEPS=<file>: per photo, Auto's local contrast with the stage 2c steps off / glare only / show-through only,
        // and the glare probe (R224: which photos does glare alone make worse, and why).
        System.getenv("BENCH_STEPS")?.let { path ->
            if (hasInk) {
                val pr = com.example.scanpro.imaging.AutoEnhance.Probe()
                com.example.scanpro.imaging.AutoEnhance.apply(page.clone(), true, false, pr).release()
                val cs = listOf(false to false, true to false, false to true).map { (g, t) ->
                    val e = com.example.scanpro.imaging.AutoEnhance.apply(page.clone(), glare = g, showThrough = t)
                    val o = MatFilters.applyNamedFilter(e, PageFilter.AUTO, prep = if (com.example.scanpro.imaging.AutoEnhance.flattensCleanly(page)) MatFilters.Prep.FLATTENED else MatFilters.Prep.ENHANCED)
                    localContrast(o, ink).also { o.release() }
                }
                java.io.File(path).appendText("%s,%.2f,%.2f,%.2f,%d,%.3f,%.0f\n".format(java.util.Locale.ROOT, row.id, cs[0], cs[1], cs[2], pr.glareCells, pr.glareLift, pr.usualPaper))
            }
        }
        listOf(page, ref, refLab, chroma, ink).forEach(Mat::release)
        masks.release()
    }
    fun med(xs: List<Double>) = xs.filter { !it.isNaN() }.sorted().let { if (it.isEmpty()) Double.NaN else it[it.size / 2] }
    println("\nDocScanner dev split (${present.size} photos, ${colourPhotos} with coloured areas >= 0.5%), labelled corners, default look")
    println("filter | local contrast median | dC median | dC min | photos with lower contrast (dC < -0.5) | approx dE median | approx dE p90")
    ENHANCE_FILTERS.forEach { f ->
        val r = results.getValue(f)
        val dEs = r.map { it.dE }.filter { !it.isNaN() }.sorted()
        val valid = r.filter { !it.contrast.isNaN() }
        println("%-10s | %5.1f | %+5.1f | %+5.1f | %d/%d | %5.1f | %5.1f".format(f.name, med(valid.map { it.contrast }), med(valid.map { it.dC }),
            valid.minOf { it.dC }, valid.count { it.dC < -0.5 }, valid.size, med(dEs), if (dEs.isEmpty()) Double.NaN else dEs[(dEs.size * 9) / 10]))
    }
    println("real-photo blind measures (median / p90 over the photos; paper σL* lower is better, noise and sharp as t50)")
    fun q(xs: List<Double>, p: Double) = xs.filter { !it.isNaN() }.sorted().let { if (it.isEmpty()) Double.NaN else it[min(it.size - 1, (it.size * p).toInt())] }
    fun blindRow(name: String, b: List<BlindScores>) = println("%-10s | σL %5.2f / %5.2f | noise %5.2f / %5.2f | sharp %6.0f / %6.0f | cast %4.1f".format(name,
        q(b.map { it.paperSigmaL }, 0.5), q(b.map { it.paperSigmaL }, 0.9), q(b.map { it.noise }, 0.5), q(b.map { it.noise }, 0.9), q(b.map { it.sharp }, 0.5), q(b.map { it.sharp }, 0.9), q(b.map { it.cast }, 0.5)))
    blindRow("input", inputBlind)
    ENHANCE_FILTERS.forEach { f -> blindRow(f.name, results.getValue(f).map { it.blind }) }
    // BENCH_DUMP=<file>: one line per photo for Auto (id, contrast, dC, dE, paper σL, noise, sharp), to compare two runs photo by photo.
    System.getenv("BENCH_DUMP")?.let { path ->
        java.io.File(path).writeText(results.getValue(PageFilter.AUTO).joinToString("\n") {
            "%s,%.3f,%.3f,%.3f,%.3f,%.3f,%.0f".format(java.util.Locale.ROOT, it.id, it.contrast, it.dC, it.dE, it.blind.paperSigmaL, it.blind.noise, it.blind.sharp)
        } + "\n")
    }
    run {
        val auto = results.getValue(PageFilter.AUTO)
        println("worst paper σL with Auto (photo: input → output, noise): " + auto.indices.sortedByDescending { auto[it].blind.paperSigmaL }.take(6).joinToString { i ->
            "%s %.1f→%.1f n%.1f".format(auto[i].id, inputBlind[i].paperSigmaL, auto[i].blind.paperSigmaL, auto[i].blind.noise) })
    }
    ENHANCE_FILTERS.forEach { f ->
        val lower = results.getValue(f).filter { it.dC < -0.5 }
        if (lower.isNotEmpty()) println("lower contrast with ${f.name}: " + lower.joinToString { "%s (%+.1f)".format(it.id, it.dC) })
    }
}

// ---------------------------------------------------------------------------------------------------------------
// T50: auto-enhance after capture. The coordinator's measures, on the scenes the step must improve (dark room, hard
// shadow, colour cast, low contrast) and on the pages it must leave alone (clean, and the degradations above), for
// every named filter with the page's enhance switch off (today's pipeline) and on.
//
//   paperσL   σ of L* (0..100) over the paper: evenness of the white (lower is better)
//   contrast  paper L* minus ink L* (higher reads better)
//   clip%     share of the colour patches' and faint marks' pixels at L* ≥ 99 or ≤ 1: tones that should survive, lost to
//             clipping (paper turning pure white and ink pure black is what the document filters are for, so not counted)
//   cast      chroma √(a*² + b*²) of the paper's mean colour (0 = neutral white)
//   noise     σ of the luminance minus its 5×5 Gaussian blur, on the paper away from strokes (lower is cleaner)
//   sharp     variance of the Laplacian of the luminance around the text (higher is crisper; halos also raise it,
//             so read it with contrast and the eye)
//   ms/12MP   time of the whole look (enhance + filter) on the page scaled to 3000 × 4000, median of three runs
// ---------------------------------------------------------------------------------------------------------------

private fun t50Degrade(truth: Mat, name: String): Mat {
    if (name == "clean") return truth.clone()
    if (name in listOf("warm_cast", "side_ramp", "corner_shadow", "dim_noisy", "glare_sheen")) return degrade(truth, name)
    val f = Mat()
    truth.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
    val gain = Mat(PH, PW, CvType.CV_32FC3)
    val row = FloatArray(PW * 3)
    for (y in 0 until PH) {
        for (x in 0 until PW) {
            val fx = x.toDouble() / PW
            var r = 1.0; var g = 1.0; var b = 1.0
            when (name) {
                // A dim room under a warm bulb: a third of the light, tungsten-tinted, with sensor noise added below.
                "dark_room" -> { r = 0.36; g = 0.30; b = 0.22 }
                // A hard shadow (a phone or a hand) over the left part of the page, with a short soft edge.
                "hard_shadow" -> { val t = ((fx - 0.42) / 0.02).coerceIn(0.0, 1.0); val d = 0.45 + 0.55 * t; r = d; g = d; b = d * 0.97 }
                // A strong cast: green-blue office light.
                "colour_cast" -> { r = 0.80; g = 0.97; b = 0.90 }
            }
            row[x * 3] = r.toFloat(); row[x * 3 + 1] = g.toFloat(); row[x * 3 + 2] = b.toFloat()
        }
        gain.put(y, 0, row)
    }
    Core.multiply(f, gain, f)
    // Low contrast: a hazy, flat photo (tones squeezed between 35% and 85%), slightly soft.
    if (name == "low_contrast") Core.addWeighted(f, 0.5, f, 0.0, 0.35, f)
    Core.min(f, Scalar(1.0, 1.0, 1.0), f)
    val out = Mat()
    f.convertTo(out, CvType.CV_8UC3, 255.0)
    f.release(); gain.release()
    if (name == "dark_room") {
        val noise = Mat(PH, PW, CvType.CV_8UC3)
        Core.randn(noise, 0.0, 6.0)
        Core.add(out, noise, out)
        noise.release()
    }
    if (name == "low_contrast") Imgproc.GaussianBlur(out, out, Size(3.0, 3.0), 0.0)
    return out
}

private class T50Scores(val paperL: Double, val inkL: Double, val paperSigmaL: Double, val contrast: Double, val clip: Double, val cast: Double, val noise: Double, val sharp: Double)

private fun t50Score(image: Mat, truth: PageTruth, flatPaper: Mat, textArea: Mat): T50Scores {
    val rgb = Mat()
    if (image.channels() == 3) image.copyTo(rgb) else Imgproc.cvtColor(image, rgb, Imgproc.COLOR_GRAY2RGB)
    val lab8 = Mat(); Imgproc.cvtColor(rgb, lab8, Imgproc.COLOR_RGB2Lab)
    val lab = Mat(); lab8.convertTo(lab, CvType.CV_32FC3)
    val channels = ArrayList<Mat>(); Core.split(lab, channels)
    val l = channels[0]; Core.multiply(l, Scalar(100.0 / 255.0), l)
    val mean = MatOfDouble(); val std = MatOfDouble()
    Core.meanStdDev(l, mean, std, truth.paperMask)
    val paperL = mean.toArray()[0]
    val paperSigma = std.toArray()[0]
    val inkL = Core.mean(l, truth.inkMask).`val`[0]
    fun share(mask: Mat, threshold: Double, above: Boolean): Double {
        val t = Mat(); Imgproc.threshold(l, t, threshold, 255.0, if (above) Imgproc.THRESH_BINARY else Imgproc.THRESH_BINARY_INV)
        val t8 = Mat(); t.convertTo(t8, CvType.CV_8U)
        val on = Mat(); Core.bitwise_and(t8, mask, on)
        val n = Core.countNonZero(on).toDouble()
        t.release(); t8.release(); on.release()
        return n
    }
    val content = Mat.zeros(truth.paperMask.size(), CvType.CV_8U)
    truth.patches.forEach { Imgproc.rectangle(content, it.rect, Scalar(255.0), -1) }
    truth.faint.forEach { Imgproc.rectangle(content, it.rect, Scalar(255.0), -1) }
    val clip = (share(content, 99.0, true) + share(content, 1.0, false)) / max(1, Core.countNonZero(content))
    content.release()
    val a = Core.mean(channels[1], truth.paperMask).`val`[0] - 128.0
    val b = Core.mean(channels[2], truth.paperMask).`val`[0] - 128.0
    val gray = Mat(); Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
    val gf = Mat(); gray.convertTo(gf, CvType.CV_32F)
    val blur = Mat(); Imgproc.GaussianBlur(gf, blur, Size(5.0, 5.0), 0.0)
    val hp = Mat(); Core.subtract(gf, blur, hp)
    val nm = MatOfDouble(); val ns = MatOfDouble(); Core.meanStdDev(hp, nm, ns, flatPaper)
    val lap = Mat(); Imgproc.Laplacian(gf, lap, CvType.CV_32F)
    val lm = MatOfDouble(); val ls = MatOfDouble(); Core.meanStdDev(lap, lm, ls, textArea)
    val result = T50Scores(paperL, inkL, paperSigma, paperL - inkL, clip * 100, Math.hypot(a, b), ns.toArray()[0], ls.toArray()[0] * ls.toArray()[0])
    listOf(rgb, lab8, lab, gray, gf, blur, hp, lap).forEach { it.release() }
    channels.forEach { it.release() }
    listOf(mean, std, nm, ns, lm, ls).forEach { it.release() }
    return result
}

private fun t50TimeMs(input: Mat, filter: PageFilter, enhance: Boolean): Double {
    val big = Mat(); Imgproc.resize(input, big, Size(3000.0, 4000.0), 0.0, 0.0, Imgproc.INTER_LINEAR)
    val times = (0 until 3).map {
        val copy = big.clone()
        val t0 = System.nanoTime()
        val out = MatFilters.look(copy, filter, PageAdjustments(enhance = enhance))
        val ms = (System.nanoTime() - t0) / 1e6
        out.release()
        ms
    }.sorted()
    big.release()
    return times[1]
}

fun t50Bench(timing: Boolean, only: String?) {
    val truth = renderTruth()
    // Paper away from strokes (for noise) and the strokes with a margin (for sharpness).
    val flatPaper = Mat(); Imgproc.erode(truth.paperMask, flatPaper, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))
    val textArea = Mat(); Imgproc.dilate(truth.inkMask, textArea, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))
    val scenes = listOf("dark_room", "hard_shadow", "colour_cast", "low_contrast", "clean", "warm_cast", "side_ramp", "corner_shadow", "dim_noisy", "glare_sheen")
        .filter { only == null || it.contains(only) }
    val filters = listOf(PageFilter.ORIGINAL, PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)
    scenes.forEach { scene ->
        val input = t50Degrade(truth.rgb, scene)
        println("\n== $scene")
        println("%-10s %-3s | %7s | %8s | %6s | %5s | %5s | %7s%s".format("filter", "enh", "paperσL", "contrast", "clip%", "cast", "noise", "sharp", if (timing) " | ms/12MP" else ""))
        val base = t50Score(input, truth, flatPaper, textArea)
        println("%-10s %-3s | %7.2f | %8.1f | %6.2f | %5.1f | %5.2f | %7.0f".format("input", "", base.paperSigmaL, base.contrast, base.clip, base.cast, base.noise, base.sharp))
        run {
            val e = com.example.scanpro.imaging.AutoEnhance.apply(input.clone())
            val s = t50Score(e, truth, flatPaper, textArea)
            e.release()
            if (timing) {
                val big = Mat(); Imgproc.resize(input, big, Size(3000.0, 4000.0), 0.0, 0.0, Imgproc.INTER_LINEAR)
                val ms = (0 until 5).map { val c = big.clone(); val t0 = System.nanoTime(); com.example.scanpro.imaging.AutoEnhance.apply(c).release(); (System.nanoTime() - t0) / 1e6 }.sorted()[2]
                big.release()
                println("enhance alone: %.0f ms per 12 MP page (median of 5)".format(ms))
            }
            println("%-10s %-3s | %7.2f | %8.1f | %6.2f | %5.1f | %5.2f | %7.0f | L %4.1f/%4.1f".format("ENHANCED", "", s.paperSigmaL, s.contrast, s.clip, s.cast, s.noise, s.sharp, s.paperL, s.inkL))
        }
        filters.forEach { filter ->
            listOf(false, true).forEach { enhance ->
                if (filter == PageFilter.ORIGINAL && enhance) return@forEach
                val out = MatFilters.look(input.clone(), filter, PageAdjustments(enhance = enhance))
                val s = t50Score(out, truth, flatPaper, textArea)
                out.release()
                val ms = if (timing) " | %8.0f".format(t50TimeMs(input, filter, enhance)) else ""
                println("%-10s %-3s | %7.2f | %8.1f | %6.2f | %5.1f | %5.2f | %7.0f%s | L %4.1f/%4.1f".format(filter.name, if (enhance) "on" else "off", s.paperSigmaL, s.contrast, s.clip, s.cast, s.noise, s.sharp, ms, s.paperL, s.inkL))
            }
        }
        input.release()
    }
    flatPaper.release(); textArea.release()
}

// ====================================================================================================================
// T74: filter quality. Black and white on faint strokes, text-edge sharpening, and coloured paper.
// ====================================================================================================================

/** The truth page with weaker ink or tinted paper, same geometry, so the truth masks still apply. */
private fun t74Variant(truth: Mat, kind: String): Mat {
    if (kind == "normal") return truth.clone()
    val f = Mat(); truth.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
    val paper = doubleArrayOf(248.0 / 255, 247.0 / 255, 242.0 / 255)
    fun weaker(scale: Double, dropout: Double) {
        // ink contrast scaled towards the paper: pencil (0.42) or a nearly empty toner cartridge (0.62, with dropouts)
        val px = FloatArray(3)
        val random = Random(11)
        val gray = Mat(); Imgproc.cvtColor(truth, gray, Imgproc.COLOR_RGB2GRAY)
        val g = ByteArray(PW * PH); gray.get(0, 0, g); gray.release()
        val data = FloatArray(PW * PH * 3); f.get(0, 0, data)
        for (i in 0 until PW * PH) {
            val dark = (g[i].toInt() and 0xFF) < 200
            if (!dark) continue
            for (c in 0 until 3) data[i * 3 + c] = (paper[c] - (paper[c] - data[i * 3 + c]) * scale).toFloat()
            if (dropout > 0 && (g[i].toInt() and 0xFF) < 140 && random.nextDouble() < dropout) {
                for (c in 0 until 3) data[i * 3 + c] = (paper[c] - (paper[c] - data[i * 3 + c]) * 0.35).toFloat()
            }
        }
        f.put(0, 0, data)
        if (dropout > 0) Imgproc.GaussianBlur(f, f, Size(3.0, 3.0), 0.6)
    }
    fun tinted(r: Double, g: Double, b: Double) {
        Core.multiply(f, Scalar(r / 248.0, g / 247.0, b / 242.0), f)
    }
    // "pencil+yellow": weak ink first, then the coloured paper (stage 2d, F446).
    for (part in kind.split('+')) when (part) {
        "pencil" -> weaker(0.42, 0.0)
        "weak_printer" -> weaker(0.62, 0.10)
        "pencil_light" -> weaker(0.28, 0.0)
        "weak_soft" -> { weaker(0.62, 0.10); Imgproc.GaussianBlur(f, f, Size(0.0, 0.0), 1.3) }
        "yellow" -> tinted(252.0, 238.0, 158.0)
        "pink" -> tinted(250.0, 214.0, 226.0)
        "blue" -> tinted(186.0, 214.0, 250.0)
    }
    Core.min(f, Scalar(1.0, 1.0, 1.0), f)
    val out = Mat(); f.convertTo(out, CvType.CV_8UC3, 255.0); f.release()
    return out
}

private fun componentCount(binary: Mat): Int {
    val labels = Mat(); val n = Imgproc.connectedComponents(binary, labels) - 1; labels.release(); return n
}

private class BwScores(val inkKept: Double, val paperNoise: Double, val frag: Double)

private fun bwScore(out: Mat, truth: PageTruth, truthComponents: Int, textRegion: Mat): BwScores {
    val gray = Mat()
    if (out.channels() == 3) Imgproc.cvtColor(out, gray, Imgproc.COLOR_RGB2GRAY) else out.copyTo(gray)
    val ink = Mat(); Imgproc.threshold(gray, ink, 128.0, 255.0, Imgproc.THRESH_BINARY_INV)
    val kept = Mat(); Core.bitwise_and(ink, truth.inkMask, kept)
    val noise = Mat(); Core.bitwise_and(ink, truth.paperMask, noise)
    val inText = Mat(); Core.bitwise_and(ink, textRegion, inText)
    val result = BwScores(
        100.0 * Core.countNonZero(kept) / max(1, Core.countNonZero(truth.inkMask)),
        100.0 * Core.countNonZero(noise) / max(1, Core.countNonZero(truth.paperMask)),
        componentCount(inText).toDouble() / max(1, truthComponents)
    )
    listOf(gray, ink, kept, noise, inText).forEach(Mat::release)
    return result
}

private fun paperLabOf(image: Mat, truth: PageTruth): DoubleArray {
    val rgb = Mat()
    if (image.channels() == 3) image.copyTo(rgb) else Imgproc.cvtColor(image, rgb, Imgproc.COLOR_GRAY2RGB)
    val lab = Mat(); Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
    val m = Core.mean(lab, truth.paperMask).`val`
    rgb.release(); lab.release()
    return doubleArrayOf(m[0] * 100.0 / 255.0, m[1] - 128.0, m[2] - 128.0)
}

fun t74Bench(timing: Boolean, only: String?) {
    val truth = renderTruth()
    val flatPaper = Mat(); Imgproc.erode(truth.paperMask, flatPaper, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))
    val textArea = Mat(); Imgproc.dilate(truth.inkMask, textArea, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))
    val textRegion = Mat(); Imgproc.dilate(truth.inkMask, textRegion, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 15.0)))
    val truthComponents = componentCount(truth.inkMask)
    fun wanted(name: String) = only == null || name.contains(only)

    println("== 1. Black and white: ink kept %, paper noise % (black specks on paper), fragmentation (components / truth components, 1.00 ideal), truth components $truthComponents")
    bwRows(truth, listOf("normal", "pencil", "pencil_light", "weak_printer", "weak_soft"), truthComponents, textRegion, 13, ::wanted)

    println("\n== 2. Sharpening (enhance on, normal ink): halo = brightness overshoot above the paper beside strokes; sharp = Laplacian variance on the text; noise = paper high-pass sigma; paperσL")
    println("%-12s %-7s | %5s | %7s | %5s | %7s".format("scene", "filter", "halo", "sharp", "noise", "paperσL"))
    for (scene in listOf("clean", "dark_room", "hard_shadow", "low_contrast", "dim_noisy")) {
        if (!wanted("sharp$scene")) continue
        val input = t50Degrade(truth.rgb, scene)
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY)) {
            val out = MatFilters.look(input.clone(), filter, PageAdjustments(enhance = true))
            val s = t50Score(out, truth, flatPaper, textArea)
            val h = score(out, truth).halo
            out.release()
            println("%-12s %-7s | %5.1f | %7.0f | %5.2f | %7.2f".format(scene, filter.name, h, s.sharp, s.noise, s.paperSigmaL))
        }
        input.release()
    }

    println("\n== 2b. Sharpen candidates on the enhanced base scaled to 80% (headroom, so nothing clips): overshoot = mean brightness above the paper beside strokes (halo); gain = Laplacian variance relative to the unsharpened base; noise = paper high-pass sigma")
    println("%-12s %-22s | %9s | %6s | %5s".format("scene", "candidate", "overshoot", "gain", "noise"))
    for (scene in listOf("clean", "dark_room", "hard_shadow", "low_contrast", "dim_noisy")) {
        if (!wanted("sharp$scene")) continue
        val input = t50Degrade(truth.rgb, scene)
        val enhanced = com.example.scanpro.imaging.AutoEnhance.apply(input.clone())
        val base = Mat(); Core.multiply(enhanced, Scalar(0.80, 0.80, 0.80), base); enhanced.release()
        val baseScore = t50Score(base, truth, flatPaper, textArea)
        val basePaper = Core.mean(run { val g = Mat(); Imgproc.cvtColor(base, g, Imgproc.COLOR_RGB2GRAY); g }, truth.paperMask).`val`[0]
        for ((name, amount, guard) in listOf(Triple("none", 0.0, false), Triple("unsharp 0.35", 0.35, false), Triple("unsharp 0.60", 0.60, false), Triple("guarded 0.35", 0.35, true), Triple("guarded 0.60", 0.60, true), Triple("guarded 0.90", 0.90, true))) {
            val out = MatFilters.sharpenText(base.clone(), amount, guard)
            val s = t50Score(out, truth, flatPaper, textArea)
            val g = Mat(); Imgproc.cvtColor(out, g, Imgproc.COLOR_RGB2GRAY)
            val ring = Core.mean(g, truth.haloRing).`val`[0]; g.release()
            out.release()
            println("%-12s %-22s | %9.2f | %6.2f | %5.2f".format(scene, name, max(0.0, ring - basePaper), s.sharp / max(1.0, baseScore.sharp), s.noise))
        }
        base.release(); input.release()
    }

    println("\n== 3. Coloured paper: chroma kept = paper chroma in the output / paper chroma of the clean page (1.00 keeps the tint, 0.00 is white paper); hue shift in degrees; paper L")
    println("%-8s %-12s %-10s %-3s | %7s | %6s | %6s".format("paper", "scene", "filter", "enh", "chroma", "hue", "paperL"))
    for (variant in listOf("yellow", "pink", "blue", "normal")) {
        val page = t74Variant(truth.rgb, variant)
        val ref = paperLabOf(page, truth)
        val refChroma = Math.hypot(ref[1], ref[2])
        val scenes = if (variant == "normal") listOf("warm_cast", "dark_room", "colour_cast") else listOf("clean", "hard_shadow", "dark_room")
        for (scene in scenes) {
            if (!wanted("$variant$scene")) continue
            val input = t50Degrade(page, scene)
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.WHITEBOARD)) {
                val out = MatFilters.look(input.clone(), filter, PageAdjustments(enhance = true))
                val lab = paperLabOf(out, truth)
                out.release()
                val chroma = Math.hypot(lab[1], lab[2])
                var hue = Math.toDegrees(Math.atan2(lab[2], lab[1]) - Math.atan2(ref[2], ref[1]))
                while (hue > 180) hue -= 360; while (hue < -180) hue += 360
                println("%-8s %-12s %-10s %-3s | %7s | %6.0f | %6.1f".format(variant, scene, filter.name, "on",
                    if (refChroma < 3.0) "%.1f ab".format(chroma) else "%.2f".format(chroma / refChroma), if (chroma < 2.0) 0.0 else hue, lab[0]))
            }
            input.release()
        }
        page.release()
    }

    if (timing) {
        println("\n== 4. Time per 12 MP page (ms, median of 3)")
        val input = t50Degrade(truth.rgb, "hard_shadow")
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)) {
            println("%-10s off %6.0f | on %6.0f".format(filter.name, t50TimeMs(input, filter, false), t50TimeMs(input, filter, true)))
        }
        input.release()
    }
    // Last, so the rows above keep their noise (the scenes draw it from OpenCV's shared random generator).
    println("\n== 5. Black and white on coloured paper, and weak ink on it (stage 2d, F446): as section 1")
    bwRows(truth, listOf("yellow", "pink", "blue", "pencil+yellow", "pencil_light+blue", "weak_printer+pink", "weak_soft+yellow"), truthComponents, textRegion, 17, ::wanted)
    flatPaper.release(); textArea.release(); textRegion.release()
}

/** Section 1 rows of `t74`: Black and white with Enhance off and on, per ink variant and scene; [width] of the ink column. */
private fun bwRows(truth: PageTruth, variants: List<String>, truthComponents: Int, textRegion: Mat, width: Int, wanted: (String) -> Boolean) {
    println("%-${width}s %-12s %-3s | %7s | %9s | %6s".format("ink", "scene", "enh", "inkKept", "paperNoise", "frag"))
    for (variant in variants) {
        val page = t74Variant(truth.rgb, variant)
        for (scene in listOf("clean", "dark_room", "hard_shadow", "low_contrast", "side_ramp", "dim_noisy")) {
            if (!wanted("$variant$scene")) continue
            val input = t50Degrade(page, scene)
            for (enhance in listOf(false, true)) {
                val out = MatFilters.look(input.clone(), PageFilter.BW, PageAdjustments(enhance = enhance))
                val s = bwScore(out, truth, truthComponents, textRegion)
                out.release()
                println("%-${width}s %-12s %-3s | %7.1f | %9.2f | %6.2f".format(variant, scene, if (enhance) "on" else "off", s.inkKept, s.paperNoise, s.frag))
            }
            input.release()
        }
        page.release()
    }
}

// ====================================================================================================================
// T74b: marks on the page (R147 stains and fingers, R150 glare and show-through).
// ====================================================================================================================

private class MarkScene(val image: Mat, val mark: Mat)

/** The degraded page plus a mask of the marked area. The ink under a finger is lost for good, so the metrics skip it. */
private fun markScene(truth: PageTruth, name: String): MarkScene {
    val f = Mat(); truth.rgb.convertTo(f, CvType.CV_32FC3)
    val mark = Mat.zeros(PH, PW, CvType.CV_8U)
    val data = FloatArray(PW * PH * 3); f.get(0, 0, data)
    val alphaMap = FloatArray(PW * PH)
    fun smooth(t0: Double): Double { val t = t0.coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }
    for (y in 0 until PH) for (x in 0 until PW) {
        val i = y * PW + x
        var a = 0.0
        when (name) {
            "finger_edge" -> { val d = Math.hypot((x - 0.0) / 110.0, (y - 0.5 * PH) / 190.0); a = smooth((1.0 - d) / 0.08) }
            "coffee_stain" -> { val d = Math.hypot((x - 0.55 * PW) / 190.0, (y - 0.35 * PH) / 150.0); a = smooth((1.0 - d) / 0.55) * 0.55 }
            "glare_wash" -> { val d = Math.hypot((x - 0.65 * PW) / 210.0, (y - 0.3 * PH) / 120.0); a = Math.exp(-d * d * 1.6) }
        }
        alphaMap[i] = a.toFloat()
        for (c in 0 until 3) {
            val v = data[i * 3 + c]
            data[i * 3 + c] = when (name) {
                "finger_edge" -> { val skin = floatArrayOf(224f, 172f, 105f)[c] * (0.92f + 0.12f * (y % 40) / 40f); v + (skin - v) * a.toFloat() }
                "coffee_stain" -> v * (1f - a.toFloat() * floatArrayOf(0.30f, 0.52f, 0.78f)[c])
                "glare_wash" -> v + (255f - v) * (a.toFloat() * 0.72f)
                else -> v
            }
        }
    }
    if (name == "show_through") {
        // The reverse side's text, mirrored, soft and pale: about 12 % darker than the paper where it falls.
        val gray = Mat(); Imgproc.cvtColor(truth.rgb, gray, Imgproc.COLOR_RGB2GRAY)
        val ink = Mat(); Imgproc.threshold(gray, ink, 100.0, 1.0, Imgproc.THRESH_BINARY_INV)
        val inkF = Mat(); ink.convertTo(inkF, CvType.CV_32F); ink.release()
        Core.flip(inkF, inkF, 1)
        val shifted = Mat(); Core.copyMakeBorder(inkF.submat(Rect(0, 0, PW, PH - 14)), shifted, 14, 0, 0, 0, Core.BORDER_CONSTANT, Scalar(0.0))
        val soft = Mat(); Imgproc.GaussianBlur(shifted, soft, Size(0.0, 0.0), 1.6)
        val g = FloatArray(PW * PH); soft.get(0, 0, g)
        for (i in 0 until PW * PH) { for (c in 0 until 3) data[i * 3 + c] *= (1f - 0.13f * g[i]) }
        mark.setTo(Scalar(255.0))
        listOf(gray, inkF, shifted, soft).forEach(Mat::release)
    } else {
        val m = ByteArray(PW * PH) { if (alphaMap[it] > 0.25f) -1 else 0 }
        mark.put(0, 0, m)
    }
    f.put(0, 0, data)
    Core.min(f, Scalar(255.0, 255.0, 255.0), f)
    val out = Mat(); f.convertTo(out, CvType.CV_8UC3); f.release()
    return MarkScene(out, mark)
}

fun marksBench() {
    val truth = renderTruth()
    println("== marks: residual of each mark on the paper (lower is better), measured on the paper pixels inside the mark mask against the paper outside it")
    println("   dL = lightness difference (L*), dC = chroma difference (a*b* distance), inkC = ink contrast (paper L - ink L) inside the mark, 'page' = paper L overall")
    println("%-13s %-8s %-3s | %6s | %6s | %6s | %6s".format("scene", "filter", "enh", "dL", "dC", "inkC", "page"))
    for (scene in listOf("finger_edge", "coffee_stain", "glare_wash", "show_through")) {
        val sc = markScene(truth, scene)
        val markPaper = Mat(); Core.bitwise_and(sc.mark, truth.paperMask, markPaper)
        val markInk = Mat(); Core.bitwise_and(sc.mark, truth.inkMask, markInk)
        val outside = Mat(); Core.bitwise_not(sc.mark, outside); Core.bitwise_and(outside, truth.paperMask, outside)
        fun lab(image: Mat): Mat {
            val rgb = Mat(); if (image.channels() == 3) image.copyTo(rgb) else Imgproc.cvtColor(image, rgb, Imgproc.COLOR_GRAY2RGB)
            val l = Mat(); Imgproc.cvtColor(rgb, l, Imgproc.COLOR_RGB2Lab); rgb.release(); return l
        }
        fun report(label: String, enh: String, image: Mat) {
            val l = lab(image)
            val inM = Core.mean(l, markPaper).`val`; val outM = if (scene == "show_through") Core.mean(l, truth.paperMask).`val` else Core.mean(l, outside).`val`
            val inkL = Core.mean(l, markInk).`val`[0] * 100.0 / 255.0
            val pageL = Core.mean(l, truth.paperMask).`val`[0] * 100.0 / 255.0
            val dL = if (scene == "show_through") { // ghost: lightness spread of the paper itself
                val mean = MatOfDouble(); val std = MatOfDouble(); Core.meanStdDev(l, mean, std, truth.paperMask)
                val s = std.toArray()[0] * 100.0 / 255.0; mean.release(); std.release(); s
            } else Math.abs(inM[0] - outM[0]) * 100.0 / 255.0
            val dC = if (scene == "show_through") 0.0 else Math.hypot(inM[1] - outM[1], inM[2] - outM[2])
            println("%-13s %-8s %-3s | %6.2f | %6.2f | %6.1f | %6.1f".format(scene, label, enh, dL, dC, pageL - inkL, pageL))
            l.release()
        }
        report("input", "", sc.image)
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) for (enhance in listOf(false, true)) {
            val adj = PageAdjustments(enhance = enhance, removeFingers = scene == "finger_edge", removeShadows = false)
            val out = MatFilters.look(sc.image.clone(), filter, adj)
            report(filter.name, if (enhance) "on" else "off", out)
            out.release()
        }
        listOf(sc.image, sc.mark, markPaper, markInk, outside).forEach(Mat::release)
    }
}

// ====================================================================================================================
// Stage 2c (R150, F445): glare and show-through, each step off (the page as before) and on, then where they fire.
//
//   zoneC   text contrast inside the marked zone: paper L* minus ink L* on the original's masks (glare scenes)
//   ghost   how much darker the paper is under the back page's print than beside it, in L* (show-through; 0 = gone)
//   contrast, faint%, dE as in `enhance` (whole page; they must not get worse)
//
// Fires: the probe of AutoEnhance on every scene and on real photos cut out along their labelled corners (DocScanner
// dev, owner photos): a step that fires on a clean page is rejected (T74b).
// ====================================================================================================================

/** The page under an additive glare band (a window's reflection on a glossy page): exposed at 86 %, plus up to 115 levels of light along a diagonal band, clipped by the sensor, with sensor noise. */
private fun glareBand(truth: Mat): MarkScene {
    val f = Mat(); truth.convertTo(f, CvType.CV_32FC3, 0.86)
    val data = FloatArray(PW * PH * 3); f.get(0, 0, data)
    val mark = ByteArray(PW * PH)
    val dx = 0.45; val dy = 1.0; val len = Math.hypot(dx, dy)
    val random = Random(5)
    for (y in 0 until PH) for (x in 0 until PW) {
        val d = Math.abs((x - 0.55 * PW) * dy - (y - 0.45 * PH) * dx) / len
        val s = 115.0 * Math.exp(-(d / 75.0) * (d / 75.0))
        val i = y * PW + x
        if (s > 0.25 * 115.0) mark[i] = -1
        for (c in 0 until 3) data[i * 3 + c] = (data[i * 3 + c] + s + 2.5 * random.nextGaussian()).toFloat()
    }
    f.put(0, 0, data)
    Core.min(f, Scalar(255.0, 255.0, 255.0), f); Core.max(f, Scalar(0.0, 0.0, 0.0), f)
    val out = Mat(); f.convertTo(out, CvType.CV_8UC3); f.release()
    val m = Mat(PH, PW, CvType.CV_8U); m.put(0, 0, mark)
    return MarkScene(out, m)
}

/** The back page seen through thin paper: [truth]'s own print mirrored, 14 px lower, soft (σ 1.6) and [depth] darker; mark = where it falls (alpha over 0.35). */
private fun showThrough(truth: Mat, depth: Double): MarkScene {
    val gray = Mat(); Imgproc.cvtColor(truth, gray, Imgproc.COLOR_RGB2GRAY)
    val ink = Mat(); Imgproc.threshold(gray, ink, 100.0, 1.0, Imgproc.THRESH_BINARY_INV)
    val inkF = Mat(); ink.convertTo(inkF, CvType.CV_32F)
    Core.flip(inkF, inkF, 1)
    val shifted = Mat(); Core.copyMakeBorder(inkF.submat(Rect(0, 0, PW, PH - 14)), shifted, 14, 0, 0, 0, Core.BORDER_CONSTANT, Scalar(0.0))
    val soft = Mat(); Imgproc.GaussianBlur(shifted, soft, Size(0.0, 0.0), 1.6)
    val f = Mat(); truth.convertTo(f, CvType.CV_32FC3)
    val data = FloatArray(PW * PH * 3); f.get(0, 0, data)
    val a = FloatArray(PW * PH); soft.get(0, 0, a)
    val mark = ByteArray(PW * PH) { if (a[it] > 0.35f) -1 else 0 }
    for (i in 0 until PW * PH) for (c in 0 until 3) data[i * 3 + c] *= (1f - depth.toFloat() * a[i])
    f.put(0, 0, data)
    val out = Mat(); f.convertTo(out, CvType.CV_8UC3)
    listOf(gray, ink, inkF, shifted, soft, f).forEach(Mat::release)
    val m = Mat(PH, PW, CvType.CV_8U); m.put(0, 0, mark)
    return MarkScene(out, m)
}

private class Stage2Scores(val zoneC: Double, val ghost: Double, val f: FidelityScores)

private fun stage2Score(image: Mat, truth: PageTruth, truthLab: Mat, faintTruth: Double, zone: Mat): Stage2Scores {
    val l = lightness(image)
    val zPaper = Mat(); Core.bitwise_and(zone, truth.paperMask, zPaper)
    val zInk = Mat(); Core.bitwise_and(zone, truth.inkMask, zInk)
    val off = Mat(); Core.bitwise_not(zone, off); Core.bitwise_and(off, truth.paperMask, off)
    val zoneC = Core.mean(l, zPaper).`val`[0] - Core.mean(l, zInk).`val`[0]
    val ghost = if (Core.countNonZero(off) < 1000) Double.NaN else Core.mean(l, off).`val`[0] - Core.mean(l, zPaper).`val`[0]
    listOf(l, zPaper, zInk, off).forEach(Mat::release)
    return Stage2Scores(zoneC, ghost, fidelity(image, truth, truthLab, faintTruth))
}

/** The default look (enhance on, as `MatFilters.look` with default adjustments) with the stage 2c steps on or off. */
private fun lookWith(input: Mat, filter: PageFilter, steps: Boolean): Mat =
    MatFilters.applyNamedFilter(
        com.example.scanpro.imaging.AutoEnhance.apply(input.clone(), glare = steps, showThrough = steps), filter,
        // As the app's style does (F636, F639): the filter is told Enhance ran, and whether it flattened the page cleanly.
        prep = if (com.example.scanpro.imaging.AutoEnhance.flattensCleanly(input)) MatFilters.Prep.FLATTENED else MatFilters.Prep.ENHANCED
    )

private fun probeOf(input: Mat): com.example.scanpro.imaging.AutoEnhance.Probe {
    val p = com.example.scanpro.imaging.AutoEnhance.Probe()
    com.example.scanpro.imaging.AutoEnhance.apply(input.clone(), glare = true, showThrough = true, probe = p).release()
    return p
}

private fun probeText(p: com.example.scanpro.imaging.AutoEnhance.Probe) =
    "page %-5s | glare cells %2d lift %.2f paper %.0f | ghost share %5.3f depth %5.3f step %.1f paper %.2f lifted %s".format(p.page, p.glareCells, p.glareLift, p.usualPaper, p.ghostShare, p.ghostDepth, p.ghostStep, p.paperShare, p.ghostLifted)

fun stage2Bench(timing: Boolean, runs: Int = 5, timeOnly: String? = null) {
    val truth = renderTruth()
    val truthLab = labOf(truth.rgb)
    val faintTruth = run { val lab = labOf(truth.rgb); val paper = Core.mean(lab, truth.paperMask).`val`; truth.faint.map { dist(Core.mean(lab.submat(it.rect)).`val`, paper) }.average().also { lab.release() } }
    val pencilLight = t74Variant(truth.rgb, "pencil_light")
    val scenes = listOf(
        "glare_band" to glareBand(truth.rgb),
        "glare_wash" to markScene(truth, "glare_wash"),
        "show_through" to showThrough(truth.rgb, 0.13),
        "show_through_light" to showThrough(truth.rgb, 0.07),
        "show_through_pencil" to showThrough(pencilLight, 0.13),
    )
    if (timeOnly == null) stage2Scenes(scenes, truth, truthLab, faintTruth)
    if (timing) stage2Timing(truth, scenes[0].second.image, scenes[2].second.image, runs, timeOnly)
    scenes.forEach { (_, sc) -> sc.image.release(); sc.mark.release() }
    pencilLight.release(); truthLab.release()
}

private fun stage2Scenes(scenes: List<Pair<String, MarkScene>>, truth: PageTruth, truthLab: Mat, faintTruth: Double) {
    println("stage 2c bench (R150, F445): default look, stage 2c steps off / on; zoneC and ghost in L*")
    for ((name, sc) in scenes) {
        println("\n== $name   probe: ${probeText(probeOf(sc.image))}")
        println("%-10s %-3s | %6s | %6s | %8s | %6s | %5s".format("filter", "2c", "zoneC", "ghost", "contrast", "faint%", "dE"))
        val base = stage2Score(sc.image, truth, truthLab, faintTruth, sc.mark)
        println("%-10s %-3s | %6.1f | %6.2f | %8.1f | %6.0f | %5.1f".format("input", "", base.zoneC, base.ghost, base.f.contrast, base.f.faint, base.f.dE))
        for (filter in ENHANCE_FILTERS) for (steps in listOf(false, true)) {
            val out = lookWith(sc.image, filter, steps)
            val s = stage2Score(out, truth, truthLab, faintTruth, sc.mark)
            out.release()
            println("%-10s %-3s | %6.1f | %6.2f | %8.1f | %6.0f | %5.1f".format(filter.name, if (steps) "on" else "off", s.zoneC, s.ghost, s.f.contrast, s.f.faint, s.f.dE))
        }
    }
    println("\n== fires on the bench scenes without glare or show-through (must be none)")
    for (name in ENHANCE_SCENES) { val input = t50Degrade(truth.rgb, name); println("%-14s %s".format(name, probeText(probeOf(input)))); input.release() }
    for (variant in listOf("pencil", "pencil_light", "weak_printer", "weak_soft", "yellow", "pink", "blue", "pencil+yellow", "pencil_light+blue", "weak_printer+pink", "weak_soft+yellow")) {
        val page = t74Variant(truth.rgb, variant); println("%-14s %s".format(variant, probeText(probeOf(page)))); page.release()
    }
    stage2RealFires()
}

/** The probe on the real photos (DocScanner dev, owner's own), each cut out along its labelled corners. */
private fun stage2RealFires() {
    val manifest = DatasetManifest.check(DatasetManifest.defaultFile().readText())
    val rows = manifest.rows.filter { (it.source.startsWith("huggingface:Prj2-DocScanner/DocScanner") && it.split == "val") || it.source.startsWith("owner's own") }
        .filter { java.io.File("datasets", it.file).isFile && it.polygon != null }
    var glare = 0; var ghost = 0; var pages = 0
    val shares = ArrayList<Double>(); val fired = ArrayList<String>()
    rows.forEach { row ->
        val f = java.io.File("datasets", row.file)
        require(DatasetManifest.sha256(f) == row.sha256) { "${row.id}: file differs from the manifest" }
        val bgr = RealBench.loadUpright(f)
        val page = RealBench.cutOut(bgr, requireNotNull(row.polygon).map { P(it.x, it.y) })
        bgr.release()
        val p = probeOf(page)
        // STAGE2_DUMP=<dir> STAGE2_IDS=<regex>: the photo, Auto with the steps off and on, side by side, 480 px high.
        System.getenv("STAGE2_DUMP")?.let { dir -> if (Regex(System.getenv("STAGE2_IDS") ?: "x").containsMatchIn(row.id)) {
            val parts = listOf(page.clone(), lookWith(page, PageFilter.AUTO, false), lookWith(page, PageFilter.AUTO, true)).map { m ->
                val k = 480.0 / m.rows(); val s = Mat(); Imgproc.resize(m, s, Size(m.cols() * k, 480.0), 0.0, 0.0, Imgproc.INTER_AREA); m.release(); s }
            val joined = Mat(); Core.hconcat(parts, joined); Imgproc.cvtColor(joined, joined, Imgproc.COLOR_RGB2BGR)
            Imgcodecs.imwrite("$dir/${row.id}.jpg", joined); joined.release(); parts.forEach(Mat::release) } }
        page.release()
        if (p.page) pages++
        if (p.glareCells > 0) { glare++; fired += "%s glare %d cells lift %.2f paper %.0f".format(row.id.removePrefix("docscanner-"), p.glareCells, p.glareLift, p.usualPaper) }
        if (p.ghostLifted) { ghost++; fired += "%s ghost %.3f depth %.3f paper %.2f print %.2f".format(row.id.removePrefix("docscanner-"), p.ghostShare, p.ghostDepth, p.paperShare, p.printDepth) }
        shares += p.ghostShare
    }
    val sorted = shares.sorted()
    println("\n== fires on real photos: ${rows.size} photos (DocScanner dev and owner's own), $pages taken for pages")
    println("glare fired on $glare/${rows.size}, show-through lifted on $ghost/${rows.size}; ghost share median %.3f p90 %.3f max %.3f".format(
        sorted[sorted.size / 2], sorted[(sorted.size * 9) / 10], sorted.last()))
    if (fired.isNotEmpty()) println("fired: " + fired.joinToString())
}

/**
 * Time per 12 MP page (ms, median of [runs], steps off and on interleaved): the enhance step alone and the whole look per
 * filter; [only] keeps the inputs whose name contains it (`stage2 time runs=11 only=glare` skips the scenes).
 */
private fun stage2Timing(truth: PageTruth, glare: Mat, ghost: Mat, runs: Int, only: String?) {
    println("\n== time per 12 MP page, ms (median of $runs; off / on interleaved)")
    val inputs = listOf("clean" to truth.rgb, "hard_shadow" to t50Degrade(truth.rgb, "hard_shadow"), "glare_band" to glare, "show_through" to ghost)
    fun time(block: () -> Mat): Double { val t0 = System.nanoTime(); block().release(); return (System.nanoTime() - t0) / 1e6 }
    for ((name, input) in inputs) {
        if (only != null && !name.contains(only)) continue
        val big = Mat(); Imgproc.resize(input, big, Size(3000.0, 4000.0), 0.0, 0.0, Imgproc.INTER_LINEAR)
        val row = StringBuilder("%-12s".format(name))
        val enhanceOff = ArrayList<Double>(); val enhanceOn = ArrayList<Double>()
        repeat(runs) {
            enhanceOff += time { com.example.scanpro.imaging.AutoEnhance.apply(big.clone(), glare = false, showThrough = false) }
            enhanceOn += time { com.example.scanpro.imaging.AutoEnhance.apply(big.clone()) }
        }
        row.append(" | enhance %5.0f / %5.0f".format(enhanceOff.sorted()[runs / 2], enhanceOn.sorted()[runs / 2]))
        for (filter in ENHANCE_FILTERS) {
            val off = ArrayList<Double>(); val on = ArrayList<Double>()
            repeat(runs) { off += time { lookWith(big, filter, false) }; on += time { lookWith(big, filter, true) } }
            val a = off.sorted()[runs / 2]; val b = on.sorted()[runs / 2]
            row.append(" | %s %4.0f / %4.0f (%+.0f%%)".format(filter.name.take(5), a, b, 100.0 * (b - a) / a))
        }
        println(row)
        big.release()
    }
    inputs[1].second.release()
}


/**
 * F530: Whiteboard auto-detect on the real document photos, cut out along their labelled corners. None of them is a
 * whiteboard, so every "yes" is a false alarm; dev and owner's photos were used to set the limits, test is held out.
 */
fun whiteboardFires() {
    val manifest = DatasetManifest.check(DatasetManifest.defaultFile().readText())
    fun run(label: String, pick: (ManifestRow) -> Boolean) {
        val rows = manifest.rows.filter(pick).filter { java.io.File("datasets", it.file).isFile && it.polygon != null }
        val yes = ArrayList<String>(); val near = ArrayList<String>()
        rows.forEach { row ->
            val f = java.io.File("datasets", row.file)
            require(DatasetManifest.sha256(f) == row.sha256) { "${row.id}: file differs from the manifest" }
            val bgr = RealBench.loadUpright(f)
            val page = RealBench.cutOut(bgr, requireNotNull(row.polygon).map { P(it.x, it.y) })
            bgr.release()
            val m = com.example.scanpro.imaging.WhiteboardLook.measure(page)
            page.release()
            if (m == null) return@forEach
            if (m.isWhiteboard) yes += "${row.id} $m"
            else if (m.aspect >= com.example.scanpro.imaging.WhiteboardLook.MIN_ASPECT) near += "${row.id} $m"
        }
        println("whiteboard on $label: ${yes.size}/${rows.size} called whiteboard (all false alarms); wide pages not called: ${near.size}")
        yes.forEach { println("  YES $it") }
        if (System.getenv("WB_VERBOSE") != null) near.forEach { println("  near $it") }
    }
    run("DocScanner dev + owner's own") { (it.source.startsWith("huggingface:Prj2-DocScanner/DocScanner") && it.split == "val") || it.source.startsWith("owner's own") }
    run("DocScanner test (held out)") { it.source.startsWith("huggingface:Prj2-DocScanner/DocScanner") && it.split == "test" }
}
