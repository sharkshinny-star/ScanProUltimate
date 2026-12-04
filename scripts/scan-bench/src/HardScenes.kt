/*
 * T72 (F374): hard page-detection scenes, prefix "r_", added with the "hard" argument (gradle -q run --args="extra noml hard").
 * Kept apart from the standard set so the document numbers (50/50 pages, 21/21 extra, 6/12 no-page) stay comparable:
 * r_ rows are counted and summarised on their own.
 *
 * - finger: a finger (skin-toned capsule with a nail) from the frame edge over a page corner or edge; the truth is the
 *   page's real corners under the finger.
 * - cut: the page runs past the frame; the truth is clamped to the frame (what a crop of this photo can contain).
 * - white: a white page on a white desk with uneven light.
 * - glare: a glossy page with a bright highlight band crossing its edge.
 * - busy: a page on a busy pattern (printed newsprint, coloured blocks).
 * - dark: low light, strong sensor noise.
 */
import org.opencv.imgproc.Imgproc
import org.opencv.core.Mat
import java.awt.*
import java.awt.geom.AffineTransform
import java.awt.geom.RoundRectangle2D
import java.util.Random

/** Draws [draw] over a finished scene (on top of the page) and rebuilds its grey picture. */
fun overlay(s: Scene, draw: (Graphics2D) -> Unit): Scene {
    val img = matToBuf(s.color)
    val g = img.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    draw(g); g.dispose()
    val bgr = bufToMat(img); val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
    return Scene(s.name, gray, bgr, s.truth)
}

/** A finger entering from ([fromX], [fromY]) with its tip at ([tipX], [tipY]), [width] px wide. */
fun finger(g: Graphics2D, fromX: Double, fromY: Double, tipX: Double, tipY: Double, width: Double = 120.0) {
    val len = Math.hypot(tipX - fromX, tipY - fromY)
    val old = g.transform
    g.transform(AffineTransform.getTranslateInstance(fromX, fromY))
    g.transform(AffineTransform.getRotateInstance(Math.atan2(tipY - fromY, tipX - fromX)))
    // Shading across the finger: darker at the sides, as a rounded object lit from above.
    g.paint = GradientPaint(0f, (-width / 2).toFloat(), Color(150, 100, 80), 0f, (width / 2).toFloat(), Color(120, 78, 62))
    g.fill(RoundRectangle2D.Double(-40.0, -width / 2, len + 40.0, width, width, width))
    g.paint = GradientPaint(0f, (-width / 4).toFloat(), Color(214, 164, 140), 0f, (width / 4).toFloat(), Color(190, 140, 118))
    g.fill(RoundRectangle2D.Double(-40.0, -width / 2 + 10, len + 30.0, width - 20, width - 20, width - 20))
    g.color = Color(232, 200, 190) // nail
    g.fill(RoundRectangle2D.Double(len - width * 0.75, -width * 0.28, width * 0.6, width * 0.56, 30.0, 30.0))
    g.transform = old
}

/** A bright specular band, [width] px wide, along the line from (x0, y0) to (x1, y1), clipped to the page. */
fun glareBand(g: Graphics2D, page: java.awt.Shape, x0: Double, y0: Double, x1: Double, y1: Double, width: Double, spill: Boolean) {
    val old = g.clip
    if (!spill) g.clip = page
    val dx = x1 - x0; val dy = y1 - y0; val len = Math.hypot(dx, dy); val nx = -dy / len; val ny = dx / len
    val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
    g.paint = LinearGradientPaint((cx - nx * width).toFloat(), (cy - ny * width).toFloat(), (cx + nx * width).toFloat(), (cy + ny * width).toFloat(),
        floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
        arrayOf(Color(255, 255, 255, 0), Color(255, 255, 255, 170), Color(255, 255, 255, 250), Color(255, 255, 255, 170), Color(255, 255, 255, 0)))
    g.fillRect(0, 0, W, H)
    g.clip = old
}

/** Uneven room light: a brightness ramp over the whole frame, from [from] to [to] (multipliers) left to right and down. */
fun lightRamp(s: Scene, from: Double, to: Double): Scene {
    val bytes = ByteArray(W * H * 3); s.color.get(0, 0, bytes)
    for (y in 0 until H) for (x in 0 until W) {
        val t = (x.toDouble() / W * 0.6 + y.toDouble() / H * 0.4)
        val k = from + (to - from) * t
        for (c in 0..2) { val i = (y * W + x) * 3 + c; bytes[i] = ((bytes[i].toInt() and 255) * k).toInt().coerceIn(0, 255).toByte() }
    }
    val bgr = s.color.clone(); bgr.put(0, 0, bytes)
    val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
    return Scene(s.name, gray, bgr, s.truth)
}

/** Newsprint and coloured blocks: many straight edges and text-like texture round the page. */
fun busyDesk(g: Graphics2D) {
    val r = Random(72)
    g.color = Color(214, 210, 198); g.fillRect(0, 0, W, H)
    g.font = Font(Font.SERIF, Font.PLAIN, 16)
    for (col in 0 until 9) for (row in 0 until 44) {
        g.color = Color(40, 40, 44, 200)
        g.drawString("news ".repeat(3 + r.nextInt(3)) + "report", 10 + col * 145, 18 + row * 22)
    }
    repeat(14) {
        g.color = Color(r.nextInt(220), r.nextInt(220), r.nextInt(220))
        g.fillRect(r.nextInt(W), r.nextInt(H), 60 + r.nextInt(220), 40 + r.nextInt(160))
    }
    g.color = Color(20, 20, 24); g.stroke = BasicStroke(5f)
    repeat(10) { g.drawLine(r.nextInt(W), r.nextInt(H), r.nextInt(W), r.nextInt(H)) }
}

fun clampToFrame(t: List<P>) = t.map { P(it.x.coerceIn(0.0, W - 1.0), it.y.coerceIn(0.0, H - 1.0)) }

fun hardScenes(): List<Scene> {
    val tilted = quad(420.0, 90.0, 860.0, 120.0, 1010.0, 880.0, 250.0, 840.0)
    val bigCut = quad(-60.0, 60.0, 900.0, 40.0, 930.0, 1040.0, -40.0, 1010.0)
    val cutOne = quad(340.0, -70.0, 900.0, 60.0, 880.0, 860.0, 330.0, 850.0)
    return listOf(
        overlay(scene("r_finger_corner", Desk.WOOD, A4)) { finger(it, 1220.0, -80.0, 800.0, 230.0, 140.0) },
        overlay(scene("r_finger_edge", Desk.WOOD, tilted)) { finger(it, -20.0, 600.0, 380.0, 520.0) },
        overlay(scene("r_finger_corner_white", Desk.WHITE, A4, pageColor = Color(250, 250, 248))) { finger(it, 140.0, 1010.0, 490.0, 750.0, 140.0) },
        scene("r_cut_one_corner", Desk.WOOD, cutOne).let { Scene(it.name, it.gray, it.color, clampToFrame(it.truth)) },
        scene("r_cut_two_corners", Desk.DARK, bigCut).let { Scene(it.name, it.gray, it.color, clampToFrame(it.truth)) },
        lightRamp(scene("r_white_on_white", Desk.WHITE, A4, pageColor = Color(244, 244, 241)), 1.04, 0.86),
        lightRamp(scene("r_white_on_white_tilted", Desk.WHITE, tilted, pageColor = Color(246, 246, 243)), 0.88, 1.03),
        scene("r_glare_across_edge", Desk.GREY, A4).let { s -> overlay(s) { glareBand(it, path(s.truth), 300.0, 80.0, 980.0, 520.0, 130.0, spill = true) } },
        scene("r_glare_on_page", Desk.WOOD, tilted).let { s -> overlay(s) { glareBand(it, path(s.truth), 200.0, 260.0, 1100.0, 480.0, 160.0, spill = false) } },
        scene("r_busy_newsprint", Desk.GREY, A4, objects = listOf(::busyDesk)),
        scene("r_low_light_noisy", Desk.WOOD, A4, noisy = true).let { s -> lightRamp(s, 0.35, 0.28) }.also { addNoise(it.color, Random(7), 9.0, 1.0); Imgproc.cvtColor(it.color, it.gray, Imgproc.COLOR_BGR2GRAY) },
        scene("r_low_light_tilted", Desk.DARK, tilted, dim = true).also { addNoise(it.color, Random(8), 12.0, 0.8); Imgproc.cvtColor(it.color, it.gray, Imgproc.COLOR_BGR2GRAY) }
    )
}
