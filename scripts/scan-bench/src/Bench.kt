/*
 * Desktop port of the device benchmark (app/src/androidTest/.../ScanDetectionBenchmarkTest.kt), drawn with Java2D and
 * OpenCV instead of android.graphics, so detection can be measured without a phone. Pixel output differs slightly from
 * the device scenes; on 2026-11-17 the two agreed to within 0.3 percentage points of corner error on every scene.
 *
 * Arguments: "extra" adds shadow cases (x_) and scenes with no page (n_); "only=<text>" filters scenes by name;
 * "dump=<dir>" writes each scene with the true outline (green) and the detected one (red); "time" prints detection time;
 * "colour" also runs every scene with its colour map, as the app does for a captured photo (the live camera has none),
 * and prints that result on a second line (F175). "fold" adds the book-fold scenes (f_, FoldScenes.kt): flat pages that
 * must not be cut and open books that must be cut at the fold, with the fold finder's own verdict on each.
 */
import com.example.scanpro.imaging.OpenCvRuntime
import com.example.scanpro.scanner.DocumentEdgeDetector
import com.example.scanpro.scanner.DocumentDetection
import org.opencv.core.*
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.awt.*
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.util.Random
import kotlin.math.*

const val W = 1280
const val H = 960

class P(val x: Double, val y: Double)
class Scene(val name: String, val gray: Mat, val color: Mat, val truth: List<P>)
enum class Desk { WOOD, DARK, GREY, WHITE, MAT, CREAM, GREEN }
/** A shadow band: start point offset from TL, direction vector, alpha, whether clipped to the page. */
class Shadow(val dx0: Double, val dy0: Double, val vx: Double, val vy: Double, val alpha: Int = 150, val pageOnly: Boolean = true, val soft: Float = 0.15f)

fun quad(vararg v: Double) = listOf(P(v[0], v[1]), P(v[2], v[3]), P(v[4], v[5]), P(v[6], v[7]))
fun rotated(cx: Double, cy: Double, w: Double, h: Double, deg: Double): List<P> {
    val r = Math.toRadians(deg); val c = cos(r); val s = sin(r)
    return listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2).map { (x, y) -> P(cx + x * c - y * s, cy + x * s + y * c) }
}

fun bufToMat(img: BufferedImage): Mat {
    val px = (img.raster.dataBuffer as DataBufferInt).data
    val bytes = ByteArray(px.size * 3)
    for (i in px.indices) { val p = px[i]; bytes[i * 3] = (p and 255).toByte(); bytes[i * 3 + 1] = (p shr 8 and 255).toByte(); bytes[i * 3 + 2] = (p shr 16 and 255).toByte() }
    return Mat(img.height, img.width, CvType.CV_8UC3).also { it.put(0, 0, bytes) } // BGR
}
fun matToBuf(m: Mat): BufferedImage {
    val img = BufferedImage(m.cols(), m.rows(), BufferedImage.TYPE_INT_RGB)
    val bytes = ByteArray(m.cols() * m.rows() * 3); m.get(0, 0, bytes)
    val px = (img.raster.dataBuffer as DataBufferInt).data
    for (i in px.indices) px[i] = ((bytes[i * 3 + 2].toInt() and 255) shl 16) or ((bytes[i * 3 + 1].toInt() and 255) shl 8) or (bytes[i * 3].toInt() and 255)
    return img
}
fun path(t: List<P>) = Path2D.Double().apply { moveTo(t[0].x, t[0].y); for (i in 1..3) lineTo(t[i].x, t[i].y); closePath() }

fun scene(name: String, desk: Desk, truth: List<P>, pageColor: Color = Color(248, 247, 242), receipt: Boolean = false,
          shadow: Shadow? = null, noisy: Boolean = false, spread: Boolean = false, dim: Boolean = false, noPage: Boolean = false,
          photo: Boolean = false, warm: Boolean = false, objects: List<(Graphics2D) -> Unit> = emptyList(),
          border: Int = 0, borderInset: Int = 0, card: Boolean = false): Scene {
    val random = Random(name.hashCode().toLong())
    var img = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)
    val g = img.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    drawDesk(g, desk, random)
    objects.forEach { it(g) }
    g.dispose()
    var bgr = bufToMat(img)
    if (noPage) { if (warm) warmCast(bgr); val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY); return Scene(name, gray, bgr, truth) }
    // Soft drop shadow under the page.
    run {
        val mask = Mat.zeros(H, W, CvType.CV_32F)
        Imgproc.fillPoly(mask, listOf(MatOfPoint(*truth.map { Point(it.x + 7, it.y + 9) }.toTypedArray())), Scalar(110.0 / 255.0), Imgproc.LINE_AA)
        Imgproc.GaussianBlur(mask, mask, Size(0.0, 0.0), 8.5)
        val f = Mat(); bgr.convertTo(f, CvType.CV_32FC3)
        val inv = Mat(); Core.subtract(Mat.ones(H, W, CvType.CV_32F), mask, inv)
        val inv3 = Mat(); Core.merge(listOf(inv, inv, inv), inv3)
        Core.multiply(f, inv3, f); f.convertTo(bgr, CvType.CV_8UC3)
    }
    // Page, flat then warped.
    val fw = if (card) 856 else if (receipt) 360 else if (spread) 1400 else 800
    val fh = if (card) 540 else if (receipt) 1500 else if (spread) 1000 else 1131
    val flat = BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB)
    val pg = flat.createGraphics(); pg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    if (card) drawCard(pg, fw, fh, pageColor, random) else drawPage(pg, fw, fh, pageColor, receipt, spread, random)
    if (border > 0) {
        // A printed dark frame (a certificate, a form): [border] px thick, [borderInset] px in from the paper's edge.
        pg.color = Color(28, 28, 34)
        pg.fillRect(borderInset, borderInset, fw - 2 * borderInset, border); pg.fillRect(borderInset, fh - borderInset - border, fw - 2 * borderInset, border)
        pg.fillRect(borderInset, borderInset, border, fh - 2 * borderInset); pg.fillRect(fw - borderInset - border, borderInset, border, fh - 2 * borderInset)
    }
    if (photo) {
        // A large colour photo on the page (a brochure or a printed form with a picture): a strong colour region inside it.
        pg.paint = GradientPaint(120f, 380f, Color(200, 40, 40), 680f, 760f, Color(40, 150, 60)); pg.fillRect(120, 380, 560, 380)
    }
    pg.dispose()
    val src = MatOfPoint2f(Point(0.0, 0.0), Point(fw.toDouble(), 0.0), Point(fw.toDouble(), fh.toDouble()), Point(0.0, fh.toDouble()))
    val dst = MatOfPoint2f(*truth.map { Point(it.x, it.y) }.toTypedArray())
    val hm = Imgproc.getPerspectiveTransform(src, dst)
    val warped = Mat(); Imgproc.warpPerspective(bufToMat(flat), warped, hm, Size(W.toDouble(), H.toDouble()), Imgproc.INTER_LINEAR)
    val pmask = Mat.zeros(H, W, CvType.CV_8U)
    if (card) {
        // A plastic card has rounded corners (radius about 3.2 mm of 85.6 mm): the mask is a rounded rectangle warped like the card.
        val flatMask = BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB); val mg = flatMask.createGraphics()
        mg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        mg.color = Color.WHITE; mg.fillRoundRect(0, 0, fw, fh, 64, 64); mg.dispose()
        val warpedMask = Mat(); Imgproc.warpPerspective(bufToMat(flatMask), warpedMask, hm, Size(W.toDouble(), H.toDouble()), Imgproc.INTER_LINEAR)
        Imgproc.cvtColor(warpedMask, pmask, Imgproc.COLOR_BGR2GRAY)
    } else Imgproc.fillPoly(pmask, listOf(MatOfPoint(*truth.map { Point(it.x, it.y) }.toTypedArray())), Scalar(255.0), Imgproc.LINE_AA)
    run {
        val a = Mat(); pmask.convertTo(a, CvType.CV_32F, 1 / 255.0); val a3 = Mat(); Core.merge(listOf(a, a, a), a3)
        val inv3 = Mat(); Core.subtract(Mat(H, W, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0)), a3, inv3)
        val fb = Mat(); bgr.convertTo(fb, CvType.CV_32FC3); val fp = Mat(); warped.convertTo(fp, CvType.CV_32FC3)
        Core.multiply(fb, inv3, fb); Core.multiply(fp, a3, fp); Core.add(fb, fp, fb); fb.convertTo(bgr, CvType.CV_8UC3)
    }
    if (shadow != null) {
        img = matToBuf(bgr)
        val g2 = img.createGraphics()
        if (shadow.pageOnly) g2.clip = path(truth)
        val x0 = truth[0].x + shadow.dx0; val y0 = truth[0].y + shadow.dy0
        val c0 = Color(0, 0, 0, 0); val c1 = Color(20, 20, 25, shadow.alpha)
        g2.paint = LinearGradientPaint(x0.toFloat(), y0.toFloat(), (x0 + shadow.vx).toFloat(), (y0 + shadow.vy).toFloat(),
            floatArrayOf(0f, shadow.soft, 1f - shadow.soft, 1f), arrayOf(c0, c1, c1, c0))
        g2.fillRect(0, 0, W, H); g2.dispose()
        bgr = bufToMat(img)
    }
    if (noisy) {
        val small = Mat(); Imgproc.resize(bgr, small, Size(W / 3.0, H / 3.0), 0.0, 0.0, Imgproc.INTER_LINEAR)
        Imgproc.resize(small, bgr, Size(W.toDouble(), H.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
        addNoise(bgr, random, 16.0, 1.0)
    }
    if (dim) addNoise(bgr, random, 5.0, 0.32)
    if (warm) warmCast(bgr)
    val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
    return Scene(name, gray, bgr, truth)
}

/** A warm lamp: blue down and red up a little over the whole picture, so white paper looks cream. */
fun warmCast(bgr: Mat) { Core.multiply(bgr, Scalar(0.72, 0.92, 1.0), bgr); Core.add(bgr, Scalar(0.0, 0.0, 12.0), bgr) }

fun addNoise(bgr: Mat, random: Random, sd: Double, gain: Double) {
    val bytes = ByteArray(W * H * 3); bgr.get(0, 0, bytes)
    for (i in 0 until W * H) { val n = random.nextGaussian() * sd; for (c in 0..2) { val v = (bytes[i * 3 + c].toInt() and 255) * gain + n; bytes[i * 3 + c] = v.toInt().coerceIn(0, 255).toByte() } }
    bgr.put(0, 0, bytes)
}

fun drawDesk(g: Graphics2D, desk: Desk, random: Random) {
    g.color = when (desk) { Desk.WOOD -> Color(142, 98, 62); Desk.DARK -> Color(34, 34, 38); Desk.GREY -> Color(205, 205, 200); Desk.WHITE -> Color(238, 238, 236); Desk.MAT -> Color(205, 150, 60); Desk.CREAM -> Color(236, 222, 180); Desk.GREEN -> Color(52, 120, 78) }
    g.fillRect(0, 0, W, H)
    when (desk) {
        Desk.WOOD -> repeat(70) {
            val y = random.nextInt(H)
            g.color = Color(if (random.nextBoolean()) 70 else 190, 50, 30, 40 + random.nextInt(40))
            g.stroke = BasicStroke(1f + random.nextInt(4)); g.drawLine(0, y, W, y + random.nextInt(30) - 15)
        }
        Desk.MAT -> {
            g.color = Color(20, 40, 150); g.stroke = BasicStroke(26f)
            var x = -200; while (x < W + 200) { g.drawLine(x, 0, x + 260, H); x += 130 }
            var y = -200; while (y < H + 200) { g.drawLine(0, y, W, y + 120); y += 120 }
        }
        else -> Unit
    }
}

fun drawPage(g: Graphics2D, w: Int, h: Int, pageColor: Color, receipt: Boolean, spread: Boolean, random: Random) {
    g.color = pageColor; g.fillRect(0, 0, w, h)
    val margin = if (receipt) 24f else 70f
    var y = margin + 20f
    val words = listOf("Invoice", "Total", "ScanPro", "Quantity", "Amount", "Payment", "Reference", "Tax", "Subtotal", "Date", "Customer", "Balance")
    fun line(size: Float, bold: Boolean, x: Float, maxX: Float) {
        g.font = Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, size.toInt()); g.color = Color(30, 30, 34)
        val text = StringBuilder()
        while (g.fontMetrics.stringWidth(text.toString()) < (maxX - x) * (0.55f + random.nextFloat() * 0.45f)) text.append(words[random.nextInt(words.size)]).append(' ')
        g.drawString(text.toString().trim(), x, y); y += size * 1.55f
    }
    val columns = if (spread) listOf(margin to w / 2f - 40f, w / 2f + 40f to w - margin) else listOf(margin to w - margin)
    columns.forEach { (x0, x1) ->
        y = margin + 20f
        line(if (receipt) 34f else 48f, true, x0, x1); y += 12f
        while (y < h - margin - 40f) {
            val small = random.nextInt(4) == 0
            line(if (receipt) 24f else if (small) 17f else 26f, false, x0, x1)
            if (random.nextInt(9) == 0) { g.stroke = BasicStroke(2f); g.drawLine(x0.toInt(), (y - 18).toInt(), x1.toInt(), (y - 18).toInt()) }
        }
    }
    if (spread) {
        g.paint = LinearGradientPaint(w / 2f - 70f, 0f, w / 2f + 70f, 0f, floatArrayOf(0f, .5f, 1f), arrayOf(Color(0, 0, 0, 0), Color(0, 0, 0, 120), Color(0, 0, 0, 0)))
        g.fillRect((w / 2f - 70f).toInt(), 0, 140, h)
    }
}

/** An ID-1 card: a tinted face with a darker header band, a portrait, a chip and a few lines of small print. */
fun drawCard(g: Graphics2D, w: Int, h: Int, cardColor: Color, random: Random) {
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.paint = GradientPaint(0f, 0f, cardColor, w.toFloat(), h.toFloat(), cardColor.darker()); g.fillRect(0, 0, w, h)
    g.color = Color(cardColor.red / 2, cardColor.green / 2, (cardColor.blue * 3 / 4).coerceAtMost(255)); g.fillRect(0, 0, w, 86)
    g.color = Color(245, 245, 242); g.font = Font(Font.SANS_SERIF, Font.BOLD, 40); g.drawString("IDENTITY CARD", 40, 60)
    g.color = Color(215, 190, 160); g.fillRect(48, 130, 230, 300)
    g.color = Color(120, 90, 70); g.fillOval(100, 160, 125, 140); g.fillRoundRect(80, 300, 165, 150, 60, 60)
    g.color = Color(214, 178, 90); g.fillRoundRect(640, 150, 110, 84, 14, 14)
    g.color = Color(30, 30, 36); g.font = Font(Font.SANS_SERIF, Font.PLAIN, 24)
    val lines = listOf("SURNAME  SAMPLE", "GIVEN NAMES  ALEX", "DATE OF BIRTH  01 01 1990", "NUMBER  ${random.nextInt(900000) + 100000}", "EXPIRES  01 01 2030")
    lines.forEachIndexed { i, text -> g.drawString(text, 320, 160 + i * 52) }
    g.color = Color(60, 60, 66); g.font = Font(Font.MONOSPACED, Font.PLAIN, 30); g.drawString("ID<<SAMPLE<<ALEX<<<<<<<<<<<<<<<", 40, 500)
}

/** Desk clutter for the no-page scenes: things a page detector must not take for a page. */
fun laptop(g: Graphics2D) { g.color = Color(58, 58, 62); g.fillRoundRect(250, 180, 760, 520, 24, 24); g.color = Color(30, 34, 44); g.fillRect(280, 205, 700, 440)
    g.color = Color(200, 210, 225); g.fillRect(320, 240, 620, 360) }
fun keyboard(g: Graphics2D) { g.color = Color(40, 40, 44); g.fillRoundRect(200, 330, 880, 300, 20, 20); g.color = Color(225, 225, 228)
    for (r in 0 until 5) for (c in 0 until 15) g.fillRoundRect(222 + c * 57, 352 + r * 54, 48, 44, 6, 6) }
fun phone(g: Graphics2D) { g.color = Color(15, 15, 18); g.fillRoundRect(560, 260, 200, 400, 40, 40); g.color = Color(225, 230, 240); g.fillRoundRect(572, 285, 176, 350, 20, 20) }
fun mugAndPen(g: Graphics2D) { g.color = Color(235, 235, 232); g.fillOval(300, 300, 260, 260); g.color = Color(150, 60, 40); g.fillOval(340, 340, 180, 180)
    g.color = Color(20, 40, 160); g.stroke = BasicStroke(14f); g.drawLine(700, 300, 1000, 650) }
/** A silver laptop on a dark desk: its rim is lighter than the desk, so it is not "framed" (F177's blind spot). */
fun silverLaptop(g: Graphics2D) { g.color = Color(176, 178, 182); g.fillRoundRect(250, 180, 760, 520, 24, 24); g.color = Color(30, 34, 44); g.fillRect(280, 205, 700, 440)
    g.color = Color(200, 210, 225); g.fillRect(320, 240, 620, 360) }
/** A tablet showing a document: a black bezel round a white page with lines of text. */
fun tabletWithPage(g: Graphics2D) { g.color = Color(14, 14, 16); g.fillRoundRect(360, 110, 560, 760, 40, 40); g.color = Color(246, 246, 244); g.fillRect(392, 150, 496, 680)
    g.color = Color(40, 40, 44); for (r in 0 until 24) g.fillRect(420, 190 + r * 26, 260 + (r * 53 % 160), 8) }
/**
 * T97 review (F411): small light objects at 5 to 12% of the frame, the size the far-page crop gate now accepts. None is
 * a page; each must not become a photo's crop. Group `s_`, run with `smallobj`, summarised on its own line.
 */
fun stickyNote(g: Graphics2D) { g.color = Color(246, 230, 112); g.fillRect(520, 360, 250, 250) }
fun blankCard(g: Graphics2D) { g.color = Color(242, 242, 238); g.fillRect(470, 380, 340, 200) }
fun printedCard(g: Graphics2D) { g.color = Color(244, 244, 240); g.fillRect(450, 360, 380, 230)
    g.color = Color(30, 30, 34); g.fillRect(480, 395, 200, 22); g.color = Color(80, 80, 86); for (r in 0 until 4) g.fillRect(480, 450 + r * 28, 150 + r * 23 % 90, 9)
    g.color = Color(20, 60, 150); g.fillOval(720, 390, 70, 70) }
fun envelope(g: Graphics2D) { g.color = Color(240, 238, 230); g.fillRect(380, 340, 520, 280)
    g.color = Color(200, 198, 190); g.stroke = BasicStroke(3f); g.drawLine(380, 340, 640, 500); g.drawLine(900, 340, 640, 500)
    g.color = Color(60, 60, 66); for (r in 0 until 3) g.fillRect(560, 540 + r * 18, 170, 7); g.color = Color(190, 40, 40); g.fillRect(820, 360, 56, 66) }
fun switchPlate(g: Graphics2D) { g.color = Color(236, 234, 226); g.fillRoundRect(535, 315, 210, 330, 14, 14)
    g.color = Color(205, 203, 196); g.fillRect(605, 415, 70, 130); g.color = Color(150, 150, 150); g.fillOval(633, 340, 14, 14); g.fillOval(633, 605, 14, 14) }
/** A light phone lying face down: white back with rounded corners and a camera bump. */
fun lightPhone(g: Graphics2D) { g.color = Color(236, 236, 232); g.fillRoundRect(560, 300, 180, 360, 36, 36)
    g.color = Color(60, 60, 64); g.fillRoundRect(580, 320, 60, 90, 18, 18) }
/**
 * T96 review of F415: a flat page (the A4 outline) with a printed rule along its long left side, at [inset] of the width
 * in; [ink] the rule's grey (or red), [text] a few text lines. A margin rule is not a book's fold: nothing may be cut off.
 */
fun ruledPage(inset: Double, rule: Color, text: Boolean, width: Float = 2f): (Graphics2D) -> Unit = { g ->
    val xs = A4.map { it.x.toInt() }.toIntArray(); val ys = A4.map { it.y.toInt() }.toIntArray()
    g.color = Color(246, 245, 240); g.fillPolygon(xs, ys, 4)
    fun along(a: P, b: P, t: Double) = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    val top = along(A4[0], A4[1], inset); val bottom = along(A4[3], A4[2], inset)
    g.color = rule; g.stroke = BasicStroke(width); g.drawLine(top.x.toInt(), top.y.toInt(), bottom.x.toInt(), bottom.y.toInt())
    if (text) { g.color = Color(50, 50, 55); for (r in 0 until 18) g.fillRect(480, 170 + r * 36, 250 + (r * 47 % 140), 8) }
}
/** T96 final review of F415: a shadow over the page's left edge (a hand or a phone), [alpha] its darkness, [soft] a blurred edge. */
fun edgeShadow(alpha: Int, soft: Boolean): (Graphics2D) -> Unit = { g ->
    val x0 = A4[0].x.toInt() - 60; val x1 = A4[0].x.toInt() + 70
    if (soft) for (k in 0 until 20) { g.color = Color(0, 0, 0, alpha / 20); g.fillRect(x0, 0, x1 - x0 + k * 4, H) }
    else { g.color = Color(0, 0, 0, alpha); g.fillRect(x0, 0, x1 - x0, H) }
}
/** A printed tinted band between the page's left edge and its margin rule at [inset]. */
fun tintedMargin(inset: Double): (Graphics2D) -> Unit = { g ->
    fun along(a: P, b: P, t: Double) = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    val t0 = along(A4[0], A4[1], inset); val b0 = along(A4[3], A4[2], inset)
    g.color = Color(214, 226, 240)
    g.fillPolygon(intArrayOf(A4[0].x.toInt(), t0.x.toInt(), b0.x.toInt(), A4[3].x.toInt()), intArrayOf(A4[0].y.toInt(), t0.y.toInt(), b0.y.toInt(), A4[3].y.toInt()), 4)
    g.color = Color(60, 60, 64); g.stroke = BasicStroke(2f); g.drawLine(t0.x.toInt(), t0.y.toInt(), b0.x.toInt(), b0.y.toInt())
}
fun marginRuleScenes(): List<Scene> = listOf(
    scene("m_hard_shadow_rule_8pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.08, Color(60, 60, 64), true), edgeShadow(90, false))),
    scene("m_hard_shadow_rule_14pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.14, Color(60, 60, 64), true), edgeShadow(90, false))),
    scene("m_soft_shadow_rule_14pct_wood", Desk.WOOD, A4, noPage = true, objects = listOf(ruledPage(0.14, Color(60, 60, 64), true), edgeShadow(40, true))),
    scene("m_tinted_margin_8pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.08, Color(60, 60, 64), true), tintedMargin(0.08))),
    scene("m_tinted_margin_14pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.14, Color(60, 60, 64), true), tintedMargin(0.14))),
    scene("m_blank_rule_8pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.08, Color(60, 60, 64), false))),
    scene("m_blank_rule_14pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.14, Color(60, 60, 64), false))),
    scene("m_blank_red_rule_8pct_wood", Desk.WOOD, A4, noPage = true, objects = listOf(ruledPage(0.08, Color(200, 60, 60), false))),
    scene("m_text_rule_10pct_grey", Desk.GREY, A4, noPage = true, objects = listOf(ruledPage(0.10, Color(60, 60, 64), true))),
    scene("m_blank_rule_10pct_dark", Desk.DARK, A4, noPage = true, objects = listOf(ruledPage(0.10, Color(40, 40, 44), false, 3f))),
)
fun smallObjectScenes(): List<Scene> = listOf(
    scene("s_light_phone_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::lightPhone)),
    scene("s_sticky_note_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::stickyNote)),
    scene("s_blank_card_dark", Desk.DARK, A4, noPage = true, objects = listOf(::blankCard)),
    scene("s_blank_card_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::blankCard)),
    scene("s_printed_card_grey", Desk.GREY, A4, noPage = true, objects = listOf(::printedCard)),
    scene("s_envelope_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::envelope)),
    scene("s_switch_plate_grey_wall", Desk.GREY, A4, noPage = true, objects = listOf(::switchPlate)),
)
fun notebookCover(g: Graphics2D) { g.color = Color(180, 30, 40); g.fillRect(380, 150, 520, 680) }

val A4 = quad(370.0, 100.0, 910.0, 110.0, 900.0, 860.0, 380.0, 850.0)
val BENCH_SHADOW = Shadow(0.0, 200.0, 400.0, 130.0)

fun scenes(extra: Boolean): List<Scene> = listOf(
    scene("clean_a4_desk", Desk.WOOD, A4),
    scene("strong_perspective", Desk.WOOD, quad(420.0, 90.0, 860.0, 120.0, 1010.0, 880.0, 250.0, 840.0)),
    scene("rotated_20deg", Desk.WOOD, rotated(640.0, 480.0, 520.0, 720.0, 20.0)),
    scene("page_near_frame_edge", Desk.WOOD, quad(24.0, 18.0, 760.0, 22.0, 750.0, 930.0, 30.0, 925.0)),
    scene("receipt_dark_desk", Desk.DARK, quad(520.0, 40.0, 760.0, 44.0, 750.0, 920.0, 530.0, 915.0), pageColor = Color(246, 246, 240), receipt = true),
    scene("low_contrast_grey_desk", Desk.GREY, A4, pageColor = Color(226, 226, 222)),
    scene("white_page_white_table", Desk.WHITE, A4, pageColor = Color(250, 250, 248)),
    scene("busy_patterned_mat", Desk.MAT, A4),
    scene("hard_shadow_across_page", Desk.WOOD, A4, shadow = BENCH_SHADOW),
    scene("noisy_and_soft", Desk.WOOD, A4, noisy = true),
    scene("book_spread", Desk.WOOD, quad(190.0, 170.0, 1090.0, 150.0, 1110.0, 800.0, 170.0, 820.0), spread = true),
    scene("dim_light", Desk.WOOD, A4, dim = true)
) + if (!extra) emptyList() else listOf(
    // Extra shadow cases, not in the device benchmark, so the fix is not tuned to one picture.
    scene("x_shadow_band_lower_half", Desk.WOOD, A4, shadow = Shadow(0.0, 250.0, 60.0, 320.0)),
    scene("x_shadow_corner_wedge", Desk.WOOD, A4, shadow = Shadow(-100.0, -100.0, 420.0, 420.0, soft = 0.1f)),
    scene("x_shadow_on_desk_too", Desk.WOOD, A4, shadow = Shadow(0.0, 200.0, 400.0, 130.0, pageOnly = false)),
    scene("x_shadow_grey_desk", Desk.GREY, A4, shadow = BENCH_SHADOW),
    scene("x_shadow_white_desk", Desk.WHITE, A4, shadow = BENCH_SHADOW),
    scene("x_shadow_dark_desk", Desk.DARK, A4, shadow = BENCH_SHADOW),
    scene("x_shadow_mat", Desk.MAT, A4, shadow = BENCH_SHADOW),
    scene("x_shadow_rotated", Desk.WOOD, rotated(640.0, 480.0, 520.0, 720.0, 20.0), shadow = Shadow(-50.0, 250.0, 380.0, 160.0)),
    scene("x_shadow_light", Desk.WOOD, A4, shadow = Shadow(0.0, 200.0, 400.0, 130.0, alpha = 90)),
    scene("x_shadow_two_sides", Desk.WOOD, A4, shadow = Shadow(-150.0, 400.0, 700.0, 40.0, soft = 0.08f)),
    scene("x_shadow_on_tilted_page", Desk.WOOD, quad(420.0, 90.0, 860.0, 120.0, 1010.0, 880.0, 250.0, 840.0), shadow = Shadow(100.0, 150.0, 380.0, 200.0)),
    scene("x_shadow_noisy", Desk.WOOD, A4, shadow = BENCH_SHADOW, noisy = true),
    scene("x_shadow_sharp", Desk.WOOD, A4, shadow = Shadow(0.0, 200.0, 400.0, 130.0, soft = 0.01f)),
    scene("x_shadow_sharp_band", Desk.WOOD, A4, shadow = Shadow(0.0, 250.0, 60.0, 320.0, soft = 0.02f)),
    scene("x_shadow_sharp_desk_too", Desk.WOOD, A4, shadow = Shadow(0.0, 200.0, 400.0, 130.0, pageOnly = false, soft = 0.01f)),
    scene("x_shadow_sharp_grey", Desk.GREY, A4, shadow = Shadow(0.0, 200.0, 400.0, 130.0, soft = 0.01f)),
    // F175: a shadow over most of one side (the failing case recorded as R56): the page's own edge is dark on that side.
    scene("x_shadow_most_of_left", Desk.WOOD, A4, shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    scene("x_shadow_most_of_top", Desk.WOOD, A4, shadow = Shadow(0.0, -40.0, 0.0, 520.0)),
    scene("x_shadow_most_of_right_sharp", Desk.WOOD, A4, shadow = Shadow(160.0, 0.0, 420.0, 0.0, soft = 0.02f)),
    scene("x_shadow_most_of_left_grey", Desk.GREY, A4, shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    scene("x_shadow_most_of_bottom_white", Desk.WHITE, A4, shadow = Shadow(0.0, 220.0, 0.0, 560.0)),
    // Colour cases for F175's colour source (c_): coloured paper, a colour photo on the page, a warm lamp, a desk the
    // colour of the paper and a coloured desk, with and without a shadow over most of one side.
    scene("c_yellow_paper_wood", Desk.WOOD, A4, pageColor = Color(250, 236, 140)),
    scene("c_blue_paper_wood", Desk.WOOD, A4, pageColor = Color(170, 200, 235)),
    scene("c_yellow_paper_shadow_left", Desk.WOOD, A4, pageColor = Color(250, 236, 140), shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    scene("c_photo_on_page_grey", Desk.GREY, A4, photo = true),
    scene("c_photo_on_page_wood", Desk.WOOD, A4, photo = true),
    scene("c_photo_on_page_white", Desk.WHITE, A4, photo = true, pageColor = Color(250, 250, 248)),
    scene("c_warm_lamp_wood", Desk.WOOD, A4, warm = true),
    scene("c_warm_lamp_grey", Desk.GREY, A4, warm = true),
    scene("c_warm_lamp_shadow_left", Desk.WOOD, A4, warm = true, shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    scene("c_cream_paper_cream_desk", Desk.CREAM, A4, pageColor = Color(244, 232, 196)),
    scene("c_white_page_green_desk", Desk.GREEN, A4),
    scene("c_green_desk_shadow_left", Desk.GREEN, A4, shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    scene("c_page_beside_phone", Desk.WOOD, quad(240.0, 100.0, 780.0, 110.0, 770.0, 860.0, 250.0, 850.0), objects = listOf { g -> g.color = Color(15, 15, 18); g.fillRoundRect(900, 300, 200, 400, 40, 40) }),
    // F178: pages with a printed dark frame, which F177's framed-object check must still take for pages.
    scene("c_dark_border_at_edge", Desk.WOOD, A4, border = 34),
    scene("c_dark_border_inset", Desk.WOOD, A4, border = 26, borderInset = 22),
    scene("c_dark_border_white_desk", Desk.WHITE, A4, border = 34, pageColor = Color(250, 250, 248)),
    scene("c_dark_border_shadow_left", Desk.WOOD, A4, border = 34, shadow = Shadow(-40.0, 0.0, 420.0, 0.0)),
    // ID cards (2026-11-19): small, tinted, rounded corners, a portrait and a chip; the live camera and ID card mode must outline them.
    scene("k_card_blue_wood", Desk.WOOD, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(196, 214, 236), card = true),
    scene("k_card_white_grey", Desk.GREY, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(242, 242, 238), card = true),
    scene("k_card_green_dark", Desk.DARK, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(190, 220, 190), card = true),
    scene("k_card_blue_white", Desk.WHITE, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(196, 214, 236), card = true),
    scene("k_card_far_wood", Desk.WOOD, quad(470.0, 350.0, 830.0, 346.0, 834.0, 580.0, 466.0, 584.0), pageColor = Color(196, 214, 236), card = true),
    scene("k_card_tilted_wood", Desk.WOOD, rotated(640.0, 480.0, 640.0, 404.0, 14.0), pageColor = Color(196, 214, 236), card = true),
    scene("k_card_in_guide_wood", Desk.WOOD, quad(90.0, 150.0, 1190.0, 145.0, 1195.0, 840.0, 85.0, 845.0), pageColor = Color(196, 214, 236), card = true),
    scene("k_card_shadow_wood", Desk.WOOD, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(196, 214, 236), card = true, shadow = Shadow(-80.0, -80.0, 300.0, 300.0, soft = 0.1f)),
    scene("k_card_warm_wood", Desk.WOOD, quad(330.0, 290.0, 960.0, 285.0, 965.0, 690.0, 325.0, 695.0), pageColor = Color(196, 214, 236), card = true, warm = true),
    scene("n_wood_only", Desk.WOOD, A4, noPage = true),
    scene("n_mat_only", Desk.MAT, A4, noPage = true),
    scene("n_white_only", Desk.WHITE, A4, noPage = true),
    scene("n_dark_only", Desk.DARK, A4, noPage = true),
    scene("n_laptop_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::laptop)),
    scene("n_keyboard_grey", Desk.GREY, A4, noPage = true, objects = listOf(::keyboard)),
    scene("n_phone_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::phone)),
    scene("n_mug_pen_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::mugAndPen)),
    scene("n_notebook_cover_wood", Desk.WOOD, A4, noPage = true, objects = listOf(::notebookCover)),
    scene("n_laptop_warm", Desk.WOOD, A4, noPage = true, warm = true, objects = listOf(::laptop)),
    scene("n_silver_laptop_dark_desk", Desk.DARK, A4, noPage = true, objects = listOf(::silverLaptop)),
    scene("n_tablet_showing_page", Desk.WOOD, A4, noPage = true, objects = listOf(::tabletWithPage))
)

fun iou(a: List<P>, b: List<P>): Double {
    fun mask(p: List<P>) = Mat.zeros(H / 4, W / 4, CvType.CV_8U).also { Imgproc.fillPoly(it, listOf(MatOfPoint(*p.map { q -> Point(q.x / 4, q.y / 4) }.toTypedArray())), Scalar(255.0)) }
    val x = mask(a); val y = mask(b); val i = Mat(); val u = Mat()
    Core.bitwise_and(x, y, i); Core.bitwise_or(x, y, u)
    return Core.countNonZero(i).toDouble() / max(1, Core.countNonZero(u))
}

/** T82: `model=<file>` picks the segmentation model; by default v2 from scripts/ml-detector/models (not shipped, R106), or the app's v1 asset. */
var benchModelPath: String? = null

/** `net=<file>`: the learned page finder ([com.example.scanpro.scanner.PageNet]) the photos are also shown to; none by default. */
var benchNet: TfliteFormat.ParsedModel? = null

fun learnedFor(gray: Mat, planes: Mat?): com.example.scanpro.scanner.PageNet.Found? = benchNet?.let { net ->
    val p = com.example.scanpro.scanner.PageNet
    p.read(net.run(p.write(gray, planes, FloatArray(p.INPUT_FLOATS))), gray.cols(), gray.rows())
}

fun loadBenchTflite(noml: Boolean): TfliteFormat.ParsedModel? {
    if (noml) return null
    val f = benchModelPath?.let { java.io.File(it) }
        ?: java.io.File("../ml-detector/models/scanpro_doc_seg_v2.tflite").takeIf { it.exists() }
        ?: java.io.File("../ml-detector/models/scanpro_doc_seg_v1.tflite")
    return if (f.exists()) TfliteFormat.ParsedModel(f.readBytes()).also { System.err.println("segmentation model: ${f.name}") } else null
}

/**
 * T82: `modelcheck image=<photo> out=<prefix>` writes MlPreprocess's input (`<prefix>.in`, float32 LE) for the photo
 * (grey plus colour planes at a quarter size, as the live camera) and the model's output (`<prefix>.out`), so
 * `scripts/ml-detector/train_seg.py check` can compare them with its own preprocessing and TensorFlow Lite.
 */
fun modelCheck(args: Array<String>) {
    val img = org.opencv.imgcodecs.Imgcodecs.imread(args.first { it.startsWith("image=") }.removePrefix("image="))
    val prefix = args.first { it.startsWith("out=") }.removePrefix("out=")
    val gray = Mat(); Imgproc.cvtColor(img, gray, Imgproc.COLOR_BGR2GRAY)
    val small = Mat(); Imgproc.resize(img, small, org.opencv.core.Size(img.cols() / 4.0, img.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
    val rgba = Mat(); Imgproc.cvtColor(small, rgba, Imgproc.COLOR_BGR2RGBA)
    val planes = DocumentEdgeDetector.colourPlanes(rgba)
    val inp = com.example.scanpro.scanner.MlPreprocess.buildInput(gray, planes)
    val out = loadBenchTflite(false)!!.run(inp)
    fun write(name: String, a: FloatArray) = java.io.File(name).writeBytes(java.nio.ByteBuffer.allocate(a.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).also { b -> a.forEach { b.putFloat(it) } }.array())
    write("$prefix.in", inp); write("$prefix.out", out)
    println("modelcheck: ${inp.size} input floats, ${out.size} output floats -> $prefix.in/.out")
}

fun inferBenchSeg(model: TfliteFormat.ParsedModel?, gray: Mat, planes: Mat? = null): com.example.scanpro.scanner.MlSegmentation? {
    if (model == null) return null
    val inp = com.example.scanpro.scanner.MlPreprocess.buildInput(gray, planes)
    val raw = model.run(inp)
    val n = com.example.scanpro.scanner.MlPreprocess.MODEL_W * com.example.scanpro.scanner.MlPreprocess.MODEL_H
    val p = FloatArray(n); val b = FloatArray(n)
    for (i in 0 until n) { p[i] = raw[i * 2]; b[i] = raw[i * 2 + 1] }
    return com.example.scanpro.scanner.MlSegmentation(p, b, com.example.scanpro.scanner.MlPreprocess.MODEL_W, com.example.scanpro.scanner.MlPreprocess.MODEL_H)
}

fun main(args: Array<String>) {
    OpenCvRuntime.ensureLoaded()
    benchModelPath = args.firstOrNull { it.startsWith("model=") }?.removePrefix("model=")
    benchNet = args.firstOrNull { it.startsWith("net=") }?.let { TfliteFormat.ParsedModel(java.io.File(it.removePrefix("net=")).readBytes()) }
    if ("folder" in args) { FolderBench.run(args); return }
    if ("modelcheck" in args) { modelCheck(args); return }
    if ("look" in args) { AbLook.run(args); return }
    if ("natural" in args) { NaturalBench.run(args); return }
    if ("fidelity" in args) { FidelityBench.run(args); return }
    if ("real" in args) { RealBench.run(args); return }
    if ("dataset" in args) { DatasetManifest.run(args); return }
    if ("docscanner" in args) { DocScannerBench.run(args); return }
    if ("smartdoc" in args) { SmartDocBench.run(args); return }
    if ("livevideo" in args) { LiveVideoBench.run(args); return }
    if ("livegate" in args) { LiveGateBench.run(args); return }
    if ("timing" in args) { TimingBench.run(args); return }
    if ("train" in args) { MlTrainer.run(args); return }
    if ("train-scorer" in args) { CandidateScorerTrainer.run(args); return }
    if ("marks" in args) { marksBench(); return }
    if ("cleanup" in args) { CleanupBench.run(args); return }
    if ("photo" in args) { PhotoBench.run(args); return }
    if ("enlarge" in args) { EnlargeBench.run(args); return }
    if ("whiteboard" in args) { whiteboardFires(); return }
    if ("stage2" in args) {
        fun arg(key: String) = args.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
        stage2Bench("time" in args, arg("runs")?.toInt() ?: 5, arg("only")); return
    }
    if ("t74" in args) { t74Bench("time" in args, args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")); return }
    if ("t78" in args) { t78Bench(args.firstOrNull { it.startsWith("only=") }?.removePrefix("only="), "time" in args); return }
    if ("t50" in args) { t50Bench("time" in args, args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")); return }
    val outFile = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=")?.let { java.io.File(it).apply { parentFile?.mkdirs(); writeText("") } }
    fun log(s: String) {
        println(s)
        outFile?.appendText(s + "\n")
    }
    val benchModel = loadBenchTflite("noml" in args)
    if ("time" in args) {
        val list = scenes(false)
        repeat(3) { list.forEach { s -> repeat(5) { DocumentEdgeDetector.detect(s.gray) } } }
        val medOpenCv = list.map { s -> List(40) { val t = System.nanoTime(); DocumentEdgeDetector.detect(s.gray); (System.nanoTime() - t) / 1e6 }.sorted()[20] }
        log("time (OpenCV + FallbackML): median-of-scenes %.2f ms, mean %.2f ms, max %.2f".format(medOpenCv.sorted()[medOpenCv.size / 2], medOpenCv.average(), medOpenCv.max()))
        if (benchModel != null) {
            val preMed = list.map { s -> List(20) { val t = System.nanoTime(); com.example.scanpro.scanner.MlPreprocess.buildInput(s.gray, null); (System.nanoTime() - t) / 1e6 }.sorted()[10] }
            log("time (MlPreprocess only): median %.2f ms, mean %.2f ms".format(preMed.sorted()[preMed.size / 2], preMed.average()))
        }
        return
    }
    if ("jitter" in args) { jitterBench("extra" in args, args.firstOrNull { it.startsWith("only=") }?.removePrefix("only="), benchModel, ::log, args.toList()); return }
    if ("quality" in args) { QualityBench.run(args); return }
    if ("enhance" in args) { enhanceBench(args.firstOrNull { it.startsWith("dump=") }?.removePrefix("dump=")); return }
    args.firstOrNull { it.startsWith("images=") }?.let { dir ->
        predictImages(dir.removePrefix("images="), args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=") ?: "classical.jsonl")
        return
    }
    val extra = "extra" in args
    val colour = "colour" in args
    // "live": the colour map at a quarter of the frame's size, as the live camera makes it (LiveChroma), not full size.
    val live = "live" in args
    fun quarter(full: Mat): Mat {
        if (!live) return full
        val small = Mat()
        Imgproc.resize(full, small, org.opencv.core.Size(full.cols() / 4.0, full.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
        full.release()
        return small
    }
    // R102: as the app does for a captured photo, the maps come from a copy at the detector's analysis size ("fullmaps" = the old full-size maps).
    val fullMaps = "fullmaps" in args
    fun mapsFrom(rgba: Mat, make: (Mat) -> Mat): Mat {
        val small = if (fullMaps) null else DocumentEdgeDetector.downscaledForMaps(rgba)
        try { return make(small ?: rgba) } finally { small?.release() }
    }
    fun chromaOf(rgba: Mat): Mat = quarter(mapsFrom(rgba) { DocumentEdgeDetector.chromaMap(it) })
    fun planesOf(rgba: Mat): Mat = quarter(mapsFrom(rgba) { DocumentEdgeDetector.colourPlanes(it) })
    val dump = args.firstOrNull { it.startsWith("dump=") }?.removePrefix("dump=")
    val only = args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")
    log("scene | found | err% | IoU | ms | conf | mlPage")
    class Gate { var total = 0; var kept = 0; var keptBefore = 0 }
    val gatePages = Gate(); val gateCards = Gate(); val gateNegatives = Gate(); val gateHard = Gate(); val gateSmall = Gate(); val gateMargin = Gate(); val gateStack = Gate(); val gateFold = Gate()
    val foldFinder = mutableMapOf<String, Boolean>()
    val rows = mutableListOf<Triple<String, Double, Double>>()
    val colourRows = mutableListOf<Triple<String, Double, Double>>()
    // T72: "hard" adds the r_ scenes (HardScenes.kt), counted on their own.
    (scenes(extra) + (if ("hard" in args) hardScenes() else emptyList()) + (if ("smallobj" in args) smallObjectScenes() else emptyList()) + (if ("marginrule" in args) marginRuleScenes() else emptyList()) + (if ("stack" in args) stackScenes() else emptyList()) + (if ("fold" in args) foldScenes() else emptyList())).filter { only == null || only in it.name }.forEach { s ->
        val segGrey = inferBenchSeg(benchModel, s.gray, null)
        // T70: ID-card scenes (k_) run in ID-card mode, as the camera does; "docmode" runs them in document mode (the old numbers).
        // T96 review of F414: `mode=RECEIPT` (BOOK, WHITEBOARD, TEXT, DOCUMENT) runs every scene but the ID cards in that mode.
        val otherMode = args.firstOrNull { it.startsWith("mode=") }?.removePrefix("mode=")?.let { com.example.scanpro.model.ScanMode.valueOf(it) } ?: com.example.scanpro.model.ScanMode.DOCUMENT
        val sceneMode = if ("idall" in args || ("docmode" !in args && s.name.startsWith("k_"))) com.example.scanpro.model.ScanMode.ID_CARD else otherMode
        DocumentEdgeDetector.detect(s.gray, segmentation = segGrey, mode = sceneMode)
        var det = DocumentEdgeDetector.detect(s.gray, segmentation = segGrey, mode = sceneMode)
        val times = List(7) { val t = System.nanoTime(); det = DocumentEdgeDetector.detect(s.gray, segmentation = segGrey, mode = sceneMode); (System.nanoTime() - t) / 1e6 }.sorted()
        val q = det.quad
        // The post-capture gate (OpenCvScanProcessor): is this scene's outline used as the crop of a photo?
        val gate = when {
            s.name.startsWith("n_") -> gateNegatives
            s.name.startsWith("s_") -> gateSmall
            s.name.startsWith("m_") -> gateMargin
            s.name.startsWith("k_") -> gateCards
            s.name.startsWith("r_") -> gateHard
            s.name.startsWith("t_") -> gateStack
            s.name.startsWith("f_") -> gateFold
            else -> gatePages
        }
        gate.total++
        if ((if (s.name.startsWith("k_") || "area0" in args || "idall" in args) 0f else DocumentDetection.MIN_PAGE_AREA).let { a -> RealBench.scoringFrom(args); RealBench.counts(det, a) }) gate.kept++ else log("GATE-FAIL ${s.name} conf ${"%.2f".format(det.confidence)} area ${"%.2f".format(det.areaRatio)} fills ${det.fillsFrame} framed ${det.framedSides}")
        if (det.quad != null && det.confidence >= DocumentDetection.MIN_OUTLINE_CONFIDENCE) gate.keptBefore++
        if (q == null) { log("${s.name} | false | - | 0 | ${"%.1f".format(times[3])} | 0 | ${"%.2f".format(det.mlPageScore)}"); rows += Triple(s.name, 100.0, 0.0); return@forEach }
        val found = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).map { P(it.x * W.toDouble(), it.y * H.toDouble()) }
        val err = s.truth.indices.map { hypot(found[it].x - s.truth[it].x, found[it].y - s.truth[it].y) }.average() / hypot(W.toDouble(), H.toDouble()) * 100
        val o = iou(s.truth, found)
        rows += Triple(s.name, err, o)
        if (s.name.startsWith("n_") && colour) {
            val rgba = Mat(); Imgproc.cvtColor(s.color, rgba, Imgproc.COLOR_BGR2RGBA)
            val planes = planesOf(rgba); val chroma = chromaOf(rgba)
            val segCol = inferBenchSeg(benchModel, s.gray, planes)
            val c = DocumentEdgeDetector.detect(s.gray, chroma, planes, segCol, sceneMode, learnedFor(s.gray, planes))
            log("    colour: NEG usable ${c.isUsableOutline()} conf ${"%.2f".format(c.confidence)} convincing ${c.isConvincingPage} mlPage ${"%.2f".format(c.mlPageScore)} area ${"%.2f".format(c.areaRatio)} framed ${c.framedSides}")
        }
        if (s.name.startsWith("s_")) { log("${s.name} | SMALL conf ${"%.2f".format(det.confidence)} area ${"%.3f".format(det.areaRatio)} object ${det.looksLikeObject} framed ${det.framedSides} usable ${det.isUsableOutline()}"); return@forEach }
        if (s.name.startsWith("n_")) { log("${s.name} | NEG conf ${"%.2f".format(det.confidence)} convincing ${det.isConvincingPage} mlPage ${"%.2f".format(det.mlPageScore)} area ${"%.2f".format(det.areaRatio)} framed ${det.framedSides}"); return@forEach }
        log("${s.name} | true | ${"%.2f".format(err)} | ${"%.3f".format(o)} | ${"%.1f".format(times[3])} | ${"%.2f".format(det.confidence)} | framed ${det.framedSides} | mlPage ${"%.2f".format(det.mlPageScore)}${if (det.looksLikeObject) " | OBJECT" else ""}")
        if (s.name.startsWith("f_")) {
            // The fold finder alone, on the scene's outline before any cut, at the detector's working size (900 px, 5 x 5 blur).
            val scale = 900.0 / max(W, H)
            val work = Mat(); Imgproc.resize(s.gray, work, Size(W * scale, H * scale), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.GaussianBlur(work, work, Size(5.0, 5.0), 0.0)
            val bytes = ByteArray(work.cols() * work.rows()).also { work.get(0, 0, it) }
            val whole = foldWholes.getValue(s.name).map { Point(it.x * scale, it.y * scale) }
            val measured = com.example.scanpro.scanner.BookFoldCut.measure(whole, work.cols(), work.rows()) { bytes }
            val cut = com.example.scanpro.scanner.BookFoldCut.find(whole, work.cols(), work.rows()) { bytes }
            val cutErr = cut?.let { c -> s.truth.indices.map { hypot(c.points[it].x / scale - s.truth[it].x, c.points[it].y / scale - s.truth[it].y) }.average() / hypot(W.toDouble(), H.toDouble()) * 100 }
            foldFinder[s.name] = if (s.name.startsWith("f_cut_")) cutErr != null && cutErr < 2.0 else cut == null
            log("    fold finder on the outline before the cut: ${if (cut == null) "no cut" else "cut, err ${"%.2f".format(cutErr)}"}" + measured.joinToString("") { c -> val e = c.evidence
                " | side ${e.side}${if (e.onBorder) " (frame)" else ""} at ${"%.3f..%.3f".format(e.insetStart, e.insetEnd)} line ${"%.1f".format(e.lineScore)} valley ${e.valley} ramp ${e.ramp} inkFree ${e.inkFree} shade ${"%.1f".format(e.shade)} kink ${"%.1f".format(e.kink)}" })
            work.release()
        }
        var colourFound: List<P>? = null
        if (colour) {
            val rgba = Mat(); Imgproc.cvtColor(s.color, rgba, Imgproc.COLOR_BGR2RGBA)
            val chroma = chromaOf(rgba)
            val planes = planesOf(rgba)
            val segCol = inferBenchSeg(benchModel, s.gray, planes)
            val learned = learnedFor(s.gray, planes)
            DocumentEdgeDetector.detect(s.gray, chroma, planes, segCol, sceneMode, learned)
            var cdet = DocumentEdgeDetector.detect(s.gray, chroma, planes, segCol, sceneMode, learned)
            val ctimes = List(7) { val t = System.nanoTime(); cdet = DocumentEdgeDetector.detect(s.gray, chroma, planes, segCol, sceneMode, learned); (System.nanoTime() - t) / 1e6 }.sorted()
            val cq = cdet.quad
            if (cq == null) { log("    colour: not found"); colourRows += Triple(s.name, 100.0, 0.0) } else {
                val cf = listOf(cq.topLeft, cq.topRight, cq.bottomRight, cq.bottomLeft).map { P(it.x * W.toDouble(), it.y * H.toDouble()) }
                val cerr = s.truth.indices.map { hypot(cf[it].x - s.truth[it].x, cf[it].y - s.truth[it].y) }.average() / hypot(W.toDouble(), H.toDouble()) * 100
                val co = iou(s.truth, cf)
                colourFound = cf
                colourRows += Triple(s.name, cerr, co)
                log("    colour: err ${"%.2f".format(cerr)} | IoU ${"%.3f".format(co)} | ${"%.1f".format(ctimes[3])} ms | conf ${"%.2f".format(cdet.confidence)} | framed ${cdet.framedSides} | mlPage ${"%.2f".format(cdet.mlPageScore)}${if (cdet.looksLikeObject) " | OBJECT" else ""}")
            }
        }
        if (dump != null) {
            val out = s.color.clone()
            Imgproc.polylines(out, listOf(MatOfPoint(*s.truth.map { Point(it.x, it.y) }.toTypedArray())), true, Scalar(0.0, 200.0, 0.0), 2)
            Imgproc.polylines(out, listOf(MatOfPoint(*found.map { Point(it.x, it.y) }.toTypedArray())), true, Scalar(0.0, 0.0, 255.0), 3)
            // With colour: the colour result in blue, over the grey-only one in red.
            colourFound?.let { cf -> Imgproc.polylines(out, listOf(MatOfPoint(*cf.map { Point(it.x, it.y) }.toTypedArray())), true, Scalar(255.0, 60.0, 0.0), 3) }
            Imgcodecs.imwrite("$dump/${s.name}.jpg", out)
        }
    }
    val kRows = rows.filter { it.first.startsWith("k_") }
    if (kRows.isNotEmpty()) log("card cases (grey-only): mean IoU ${"%.3f".format(kRows.map { it.third }.average())}, under 2% err: ${kRows.count { it.second < 2.0 }}/${kRows.size}")
    if (colour) { val kc = colourRows.filter { it.first.startsWith("k_") }; if (kc.isNotEmpty()) log("card cases (colour): mean IoU ${"%.3f".format(kc.map { it.third }.average())}, under 2% err: ${kc.count { it.second < 2.0 }}/${kc.size}") }
    val rRows = rows.filter { it.first.startsWith("r_") }
    if (rRows.isNotEmpty()) log("hard cases (T72): mean IoU ${"%.3f".format(rRows.map { it.third }.average())}, under 2% err: ${rRows.count { it.second < 2.0 }}/${rRows.size}, cropped ${gateHard.kept}/${gateHard.total}")
    val mRows = rows.filter { it.first.startsWith("m_") }
    if (mRows.isNotEmpty()) log("flat pages with a margin rule (F415 review): under 2% err: ${mRows.count { it.second < 2.0 }}/${mRows.size}, mean IoU ${"%.3f".format(mRows.map { it.third }.average())}, cropped ${gateMargin.kept}/${gateMargin.total}")
    if (gateSmall.total > 0) log("small light objects (T97, no page, 5-12% of the frame): cropped ${gateSmall.kept}/${gateSmall.total} (confidence only: ${gateSmall.keptBefore})")
    val tRows = rows.filter { it.first.startsWith("t_") }
    if (tRows.isNotEmpty()) log("stack scenes (T120): under 2% err: ${tRows.count { it.second < 2.0 }}/${tRows.size}, mean IoU ${"%.3f".format(tRows.map { it.third }.average())}, cropped ${gateStack.kept}/${gateStack.total}")
    val fRows = rows.filter { it.first.startsWith("f_") }
    if (fRows.isNotEmpty()) {
        val keep = fRows.filter { it.first.startsWith("f_keep_") }; val cutRows = fRows.filter { it.first.startsWith("f_cut_") }
        log("book fold scenes (BookFoldCut): must not be cut, whole (under 2% err): ${keep.count { it.second < 2.0 }}/${keep.size} (finder alone, no cut: ${keep.count { foldFinder[it.first] == true }}/${keep.size}); " +
            "must be cut at the fold (under 2% err): ${cutRows.count { it.second < 2.0 }}/${cutRows.size} (finder alone: ${cutRows.count { foldFinder[it.first] == true }}/${cutRows.size}); cropped ${gateFold.kept}/${gateFold.total}")
    }
    val bench = rows.filter { it.first.take(2) !in listOf("x_", "n_", "c_", "k_", "r_", "s_", "m_", "t_", "f_") }
    if (bench.isEmpty()) return
    log("post-capture gate (area >= ${DocumentDetection.MIN_PAGE_AREA}, cards 0): pages cropped ${gatePages.kept}/${gatePages.total} (confidence only: ${gatePages.keptBefore}), cards cropped ${gateCards.kept}/${gateCards.total} (${gateCards.keptBefore}), no-page scenes cropped ${gateNegatives.kept}/${gateNegatives.total} (${gateNegatives.keptBefore})")
    log("bench: mean IoU ${"%.3f".format(bench.map { it.third }.average())}, worst err ${"%.2f".format(bench.maxOf { it.second })}")
    val cRows = rows.filter { it.first.startsWith("c_") }
    if (cRows.isNotEmpty()) log("colour cases (grey-only): mean IoU ${"%.3f".format(cRows.map { it.third }.average())}, under 2% err: ${cRows.count { it.second < 2.0 }}/${cRows.size}")
    if (colour) {
        val cc = colourRows.filter { it.first.startsWith("c_") }
        if (cc.isNotEmpty()) log("colour cases (colour): mean IoU ${"%.3f".format(cc.map { it.third }.average())}, under 2% err: ${cc.count { it.second < 2.0 }}/${cc.size}")
        val cb = colourRows.filter { it.first.take(2) !in listOf("x_", "n_", "c_", "k_", "r_", "s_", "m_", "f_") }
        val cx = colourRows.filter { it.first.startsWith("x_") }
        log("colour bench: mean IoU ${"%.3f".format(cb.map { it.third }.average())}, worst err ${"%.2f".format(cb.maxOf { it.second })}")
        if (cx.isNotEmpty()) log("colour extra: mean IoU ${"%.3f".format(cx.map { it.third }.average())}, under 2% err: ${cx.count { it.second < 2.0 }}/${cx.size}")
    }
    val x = rows.filter { it.first.startsWith("x_") }
    if (x.isNotEmpty()) log("extra: mean IoU ${"%.3f".format(x.map { it.third }.average())}, under 2% err: ${x.count { it.second < 2.0 }}/${x.size}")
}

/**
 * How steady the outline is from frame to frame (2026-11-19): each scene is turned into 24 "camera frames" (sensor
 * noise and a small exposure flicker, the page not moving) and detected with colour as the live camera does. Counted
 * for the detector's own outlines and for what [OutlineTracker] draws from them: frames with no outline, jumps (a
 * corner more than [OutlineTracker.JUMP] from where it was in the previous frame) and trembling (mean corner movement between frames,
 * in thousandths of the frame).
 */
fun jitterBench(extra: Boolean, only: String?, benchModel: TfliteFormat.ParsedModel?, log: (String) -> Unit = ::println, args: List<String> = emptyList()) {
    val frames = 24
    var rawMissing = 0; var rawJumps = 0; var shownMissing = 0; var shownJumps = 0
    val rawTremble = mutableListOf<Double>(); val shownTremble = mutableListOf<Double>()
    log("scene | raw: missing jumps tremble | shown: missing jumps tremble")
    scenes(extra).filter { !it.name.startsWith("n_") && (only == null || only in it.name) }.forEach { s ->
        val random = Random(s.name.hashCode().toLong() + 7)
        val tracker = com.example.scanpro.scanner.OutlineTracker()
        var previousRaw: com.example.scanpro.model.CropQuad? = null
        var previousShown: com.example.scanpro.model.CropQuad? = null
        var rm = 0; var rj = 0; var sm = 0; var sj = 0
        val rt = mutableListOf<Double>(); val st = mutableListOf<Double>()
        repeat(frames) { i ->
            val frame = s.color.clone()
            addNoise(frame, random, 5.0, 0.97 + random.nextDouble() * 0.06)
            val gray = Mat(); Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY)
            val rgba = Mat(); Imgproc.cvtColor(frame, rgba, Imgproc.COLOR_BGR2RGBA)
            fun quarter(full: Mat): Mat { val small = Mat(); Imgproc.resize(full, small, Size(full.cols() / 4.0, full.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA); full.release(); return small }
            val chroma = quarter(DocumentEdgeDetector.chromaMap(rgba)); val planes = quarter(DocumentEdgeDetector.colourPlanes(rgba))
            val seg = inferBenchSeg(benchModel, gray, planes)
            val sceneMode = if ("idall" in args || ("docmode" !in args && s.name.startsWith("k_"))) com.example.scanpro.model.ScanMode.ID_CARD else com.example.scanpro.model.ScanMode.DOCUMENT
            val raw = DocumentEdgeDetector.detect(gray, chroma, planes, seg, sceneMode, learnedFor(gray, planes)).quad
            frame.release(); gray.release(); rgba.release(); chroma.release(); planes.release()
            val shown = tracker.update(raw, i * 66L)
            if (raw == null) rm++ else previousRaw?.let { p -> val d = com.example.scanpro.scanner.OutlineTracker.cornerDistance(p, raw).toDouble(); if (com.example.scanpro.scanner.OutlineTracker.farthestCorner(p, raw) > com.example.scanpro.scanner.OutlineTracker.JUMP) rj++ else rt += d * 1000 }
            if (shown == null) sm++ else previousShown?.let { p -> val d = com.example.scanpro.scanner.OutlineTracker.cornerDistance(p, shown).toDouble(); if (com.example.scanpro.scanner.OutlineTracker.farthestCorner(p, shown) > com.example.scanpro.scanner.OutlineTracker.JUMP) sj++ else st += d * 1000 }
            if (raw != null) previousRaw = raw
            if (shown != null) previousShown = shown
        }
        log("${s.name} | $rm $rj ${"%.2f".format(rt.average())} | $sm $sj ${"%.2f".format(st.average())}")
        rawMissing += rm; rawJumps += rj; shownMissing += sm; shownJumps += sj; rawTremble += rt; shownTremble += st
    }
    log("jitter raw: missing $rawMissing, jumps $rawJumps, tremble ${"%.2f".format(rawTremble.average())} (worst ${"%.2f".format(rawTremble.maxOrNull() ?: 0.0)})")
    log("jitter shown: missing $shownMissing, jumps $shownJumps, tremble ${"%.2f".format(shownTremble.average())} (worst ${"%.2f".format(shownTremble.maxOrNull() ?: 0.0)})")
}

/**
 * Baseline for the ML detector (ML_DETECTION_PLAN.md, Phase 0 step 5): runs [DocumentEdgeDetector] on every photo of a
 * folder, the way the app treats a captured photo (grey plus colour maps, the post-capture outline gate), and writes one
 * JSON line per photo in the format of scripts/ml-detector/labels.py, for scripts/ml-detector/score.py. Photos are
 * scaled so the longer side is 1280 px (the benchmark's frame size); corners are written in the photo's own pixels.
 * The classical detector has no classes, so every outline is reported as "page".
 */
fun predictImages(dir: String, outPath: String) {
    val folder = java.io.File(dir)
    val labels = folder.resolve("labels.jsonl")
    val names = if (labels.exists()) labels.readLines().mapNotNull { Regex("\"file\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
    else folder.list()!!.filter { it.lowercase().let { n -> n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") } }.sorted()
    val out = StringBuilder()
    val times = mutableListOf<Double>()
    for (name in names) {
        val bgr = Imgcodecs.imread(folder.resolve(name).path, Imgcodecs.IMREAD_COLOR)
        if (bgr.empty()) { println("skipped (unreadable): $name"); continue }
        val w = bgr.cols(); val h = bgr.rows()
        val scale = 1280.0 / max(w, h)
        val small = Mat(); Imgproc.resize(bgr, small, Size(w * scale, h * scale), 0.0, 0.0, Imgproc.INTER_AREA)
        val gray = Mat(); Imgproc.cvtColor(small, gray, Imgproc.COLOR_BGR2GRAY)
        val rgba = Mat(); Imgproc.cvtColor(small, rgba, Imgproc.COLOR_BGR2RGBA)
        val t = System.nanoTime()
        val det = DocumentEdgeDetector.detect(gray, DocumentEdgeDetector.chromaMap(rgba), DocumentEdgeDetector.colourPlanes(rgba))
        times += (System.nanoTime() - t) / 1e6
        val q = det.quad
        val usable = q != null && det.isUsableOutline(DocumentDetection.MIN_PAGE_AREA)
        val corners = if (usable) listOf(q!!.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
            .joinToString(",", "[", "]") { "[%.2f,%.2f]".format(java.util.Locale.ROOT, it.x * w, it.y * h) } else "null"
        out.append("{\"file\":\"$name\",\"cls\":\"${if (usable) "page" else "none"}\",\"corners\":$corners,\"spine\":null,")
            .append("\"score\":%.4f,\"ms\":%.2f,\"w\":$w,\"h\":$h}\n".format(java.util.Locale.ROOT, det.confidence, times.last()))
        listOf(bgr, small, gray, rgba).forEach { it.release() }
    }
    java.io.File(outPath).writeText(out.toString())
    println("${times.size} photos, median ${"%.1f".format(times.sorted().getOrElse(times.size / 2) { 0.0 })} ms per photo (this computer) -> $outPath")
}
