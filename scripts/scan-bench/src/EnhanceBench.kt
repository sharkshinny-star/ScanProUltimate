import com.example.scanpro.data.PageAdjustments
import com.example.scanpro.data.PageFilter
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

fun enhanceBench(dump: String?) {
    val truth = renderTruth()
    val degradations = listOf("warm_cast", "side_ramp", "corner_shadow", "dim_noisy", "glare_sheen")
    val filters = listOf(PageFilter.ORIGINAL, PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)
    val faintTruth = faintDistinctness(truth.rgb, truth)
    val clean = score(truth.rgb, truth, faintTruth)
    println("clean original: contrast %.0f bgStd %.1f blown %.1f%% halo %.1f faint %.0f%%".format(clean.contrast, clean.bgStd, clean.blown * 100, clean.halo, clean.faint))
    degradations.forEach { name ->
        val input = degrade(truth.rgb, name)
        println("\n== $name")
        println("%-10s | %8s | %5s | %6s | %8s | %4s | %5s | %6s".format("filter", "contrast", "bgStd", "blown%", "crushed%", "halo", "dE", "faint%"))
        val base = score(input, truth, faintTruth)
        println("%-10s | %8.0f | %5.1f | %6.2f | %8.2f | %4.1f | %5.1f | %6.0f".format("input", base.contrast, base.bgStd, base.blown * 100, base.crushed * 100, base.halo, base.dE, base.faint))
        filters.forEach { filter ->
            val out = MatFilters.look(input.clone(), filter, PageAdjustments.DEFAULT)
            val s = score(out, truth, faintTruth)
            println("%-10s | %8.0f | %5.1f | %6.2f | %8.2f | %4.1f | %5.1f | %6.0f".format(filter.name, s.contrast, s.bgStd, s.blown * 100, s.crushed * 100, s.halo, s.dE, s.faint))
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
    when (kind) {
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
    println("%-13s %-12s %-3s | %7s | %9s | %6s".format("ink", "scene", "enh", "inkKept", "paperNoise", "frag"))
    for (variant in listOf("normal", "pencil", "pencil_light", "weak_printer", "weak_soft")) {
        val page = t74Variant(truth.rgb, variant)
        for (scene in listOf("clean", "dark_room", "hard_shadow", "low_contrast", "side_ramp", "dim_noisy")) {
            if (!wanted("$variant$scene")) continue
            val input = t50Degrade(page, scene)
            for (enhance in listOf(false, true)) {
                val out = MatFilters.look(input.clone(), PageFilter.BW, PageAdjustments(enhance = enhance))
                val s = bwScore(out, truth, truthComponents, textRegion)
                out.release()
                println("%-13s %-12s %-3s | %7.1f | %9.2f | %6.2f".format(variant, scene, if (enhance) "on" else "off", s.inkKept, s.paperNoise, s.frag))
            }
            input.release()
        }
        page.release()
    }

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
    flatPaper.release(); textArea.release(); textRegion.release()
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
