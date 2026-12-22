// Room scenes with no page in them, for the `livegate` bench: what the live camera sees when it is pointed at a door, a
// window, a cupboard, wall tiles, a screen, curtains or a picture frame. Drawn in code (no photo is needed or kept), in
// portrait at the camera's analysis size, at angles, with patches of light and shadows, some cut off by the frame edge.
import org.opencv.core.*
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import java.awt.*
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.util.Random

class NonPage(val name: String, val kind: String, val cut: Boolean, val bgr: Mat)

object NonPageScenes {
    private const val W = 960
    private const val H = 1280

    private class Kind(val name: String, val w: Int, val h: Int, val draw: (Graphics2D, Int, Int, Random) -> Unit)

    private fun shade(c: Color, f: Double) = Color((c.red * f).toInt().coerceIn(0, 255), (c.green * f).toInt().coerceIn(0, 255), (c.blue * f).toInt().coerceIn(0, 255))
    private fun pick(r: Random, vararg c: Color) = c[r.nextInt(c.size)]
    private val paint = arrayOf(Color(176, 92, 140), Color(150, 74, 60), Color(70, 110, 150), Color(96, 140, 96), Color(236, 234, 228), Color(214, 200, 172), Color(120, 78, 48), Color(60, 60, 66))

    /** A sunk or raised panel: a groove with a dark side and a lit side, as a moulding has. */
    private fun panel(g: Graphics2D, x: Int, y: Int, w: Int, h: Int, base: Color, r: Random) {
        val t = 5 + r.nextInt(8)
        g.color = shade(base, 0.62); g.fillRect(x, y, w, h)
        g.color = shade(base, 1.18); g.fillRect(x + t, y + t, w - t, h - t)
        g.color = shade(base, 0.95 + r.nextDouble() * 0.1); g.fillRect(x + t, y + t, w - 2 * t, h - 2 * t)
        if (r.nextBoolean()) { val m = 4 * t; g.stroke = BasicStroke(3f); g.color = shade(base, 0.75); g.drawRect(x + m, y + m, w - 2 * m, h - 2 * m) }
    }

    private fun handle(g: Graphics2D, x: Int, y: Int, r: Random) {
        g.color = pick(r, Color(190, 185, 170), Color(60, 58, 55), Color(180, 150, 80)); g.fillRoundRect(x, y, 26, 110, 12, 12)
        g.fillRoundRect(x - 40, y + 40, 90, 22, 10, 10)
    }

    private fun door(g: Graphics2D, w: Int, h: Int, r: Random, rows: Int, cols: Int) {
        val base = paint[r.nextInt(paint.size)]
        g.color = base; g.fillRect(0, 0, w, h)
        val mx = w / 9; val my = h / 22
        val pw = (w - mx * (cols + 1)) / cols; val ph = (h - my * (rows + 1)) / rows
        for (i in 0 until rows) for (j in 0 until cols) panel(g, mx + j * (pw + mx), my + i * (ph + my), pw, ph, base, r)
        handle(g, w - mx + 8, h / 2, r)
    }

    private val kinds = listOf(
        Kind("door4", 800, 1700) { g, w, h, r -> door(g, w, h, r, 4, 1) },
        Kind("door6", 800, 1700) { g, w, h, r -> door(g, w, h, r, 3, 2) },
        Kind("plaindoor", 800, 1600) { g, w, h, r -> g.color = paint[r.nextInt(paint.size)]; g.fillRect(0, 0, w, h); handle(g, w - 80, h / 2, r) },
        Kind("cupboard", 1200, 1500) { g, w, h, r ->
            val base = paint[r.nextInt(paint.size)]
            g.color = base; g.fillRect(0, 0, w, h)
            for (j in 0..1) panel(g, 40 + j * w / 2, 40, w / 2 - 80, h - 80, base, r)
            g.color = shade(base, 0.4); g.fillRect(w / 2 - 3, 0, 6, h); handle(g, w / 2 - 50, h / 2, r); handle(g, w / 2 + 30, h / 2, r)
        },
        Kind("drawers", 1200, 1300) { g, w, h, r ->
            val base = paint[r.nextInt(paint.size)]
            g.color = base; g.fillRect(0, 0, w, h)
            for (i in 0..3) { panel(g, 30, 24 + i * h / 4, w - 60, h / 4 - 40, base, r); g.color = shade(base, 0.4); g.fillOval(w / 2 - 22, i * h / 4 + h / 8 - 22, 44, 44) }
        },
        Kind("window", 1100, 1400) { g, w, h, r ->
            g.color = pick(r, Color(240, 240, 236), Color(110, 74, 46), Color(80, 84, 90)); g.fillRect(0, 0, w, h)
            val sky = r.nextInt(3)
            for (i in 0..1) for (j in 0..1) {
                val x = 50 + j * (w / 2 - 10); val y = 50 + i * (h / 2 - 10); val pw = w / 2 - 80; val ph = h / 2 - 80
                g.paint = when (sky) {
                    0 -> GradientPaint(0f, y.toFloat(), Color(196, 220, 244), 0f, (y + ph).toFloat(), Color(236, 242, 246))
                    1 -> GradientPaint(0f, y.toFloat(), Color(90, 120, 90), 0f, (y + ph).toFloat(), Color(150, 170, 120))
                    else -> GradientPaint(0f, y.toFloat(), Color(24, 26, 34), 0f, (y + ph).toFloat(), Color(50, 52, 60))
                }
                g.fillRect(x, y, pw, ph)
                if (sky == 1) repeat(60) { g.color = shade(Color(80, 130, 70), 0.5 + r.nextDouble()); g.fillOval(x + r.nextInt(pw - 40), y + r.nextInt(ph - 40), 40, 30) }
            }
        },
        Kind("tiles", 1400, 1700) { g, w, h, r ->
            val base = pick(r, Color(232, 230, 224), Color(170, 200, 210), Color(200, 170, 150), Color(150, 90, 80))
            val n = 4 + r.nextInt(5); val tw = w / n
            for (y in 0..h / tw) for (x in 0..n) { g.color = shade(base, 0.93 + r.nextDouble() * 0.12); g.fillRect(x * tw, y * tw, tw, tw) }
            g.color = shade(base, if (r.nextBoolean()) 0.6 else 1.15); g.stroke = BasicStroke(5f)
            for (x in 0..n) g.drawLine(x * tw, 0, x * tw, h); for (y in 0..h / tw) g.drawLine(0, y * tw, w, y * tw)
        },
        Kind("screen", 1600, 950) { g, w, h, r ->
            g.color = Color(18, 18, 20); g.fillRect(0, 0, w, h)
            val m = 26 + r.nextInt(30)
            when (r.nextInt(3)) {
                0 -> { g.color = Color(30, 32, 38); g.fillRect(m, m, w - 2 * m, h - 2 * m) }
                1 -> { g.paint = GradientPaint(0f, 0f, Color(40, 90, 170), w.toFloat(), h.toFloat(), Color(200, 120, 60)); g.fillRect(m, m, w - 2 * m, h - 2 * m)
                    repeat(12) { g.color = Color(r.nextInt(256), r.nextInt(256), r.nextInt(256)); g.fillOval(m + r.nextInt(w - 300), m + r.nextInt(h - 300), 240, 200) } }
                else -> { g.color = Color(225, 232, 244); g.fillRect(m, m, w - 2 * m, h - 2 * m); g.color = Color(60, 120, 210); g.fillRect(m, m, w - 2 * m, 90)
                    repeat(4) { g.color = Color(r.nextInt(256), r.nextInt(256), r.nextInt(256)); g.fillRect(m + 60 + it * 370, 260, 320, 420) } }
            }
        },
        Kind("curtain", 1200, 1700) { g, w, h, r ->
            val base = pick(r, Color(150, 60, 90), Color(200, 190, 170), Color(70, 90, 130), Color(170, 140, 60))
            var x = 0
            while (x < w) { val s = 30 + r.nextInt(50); g.paint = GradientPaint(x.toFloat(), 0f, shade(base, 0.6), (x + s / 2).toFloat(), 0f, shade(base, 1.15), true); g.fillRect(x, 0, s, h); x += s }
            if (r.nextBoolean()) repeat(70) { // printed leaves
                g.color = shade(base, if (r.nextBoolean()) 0.45 else 1.5); val o = g.transform; g.rotate(r.nextDouble() * 6, r.nextInt(w).toDouble(), r.nextInt(h).toDouble())
                g.fillOval(r.nextInt(w), r.nextInt(h), 110, 44); g.transform = o }
        },
        Kind("picture", 1000, 1250) { g, w, h, r ->
            g.color = pick(r, Color(70, 44, 26), Color(24, 24, 26), Color(170, 136, 60), Color(238, 236, 230)); g.fillRect(0, 0, w, h)
            val m = 50 + r.nextInt(40)
            if (r.nextBoolean()) { g.color = Color(240, 238, 232); g.fillRect(m, m, w - 2 * m, h - 2 * m) }
            val k = m * 2
            g.paint = GradientPaint(0f, k.toFloat(), pick(r, Color(120, 160, 210), Color(220, 150, 90), Color(70, 80, 90)), 0f, (h - k).toFloat(), pick(r, Color(60, 90, 50), Color(120, 90, 60), Color(30, 40, 70)))
            g.fillRect(k, k, w - 2 * k, h - 2 * k)
            repeat(14) { g.color = Color(r.nextInt(220), r.nextInt(220), r.nextInt(220), 160); g.fillOval(k + r.nextInt(w - 2 * k - 160), k + r.nextInt(h - 2 * k - 160), 60 + r.nextInt(100), 60 + r.nextInt(100)) }
        },
        Kind("cabinet_glass", 1000, 1500) { g, w, h, r ->
            val base = paint[r.nextInt(paint.size)]
            g.color = base; g.fillRect(0, 0, w, h); g.color = Color(46, 44, 42); g.fillRect(60, 60, w - 120, h - 120)
            for (i in 1..4) { val y = 60 + i * (h - 120) / 5; g.color = shade(base, 0.8); g.fillRect(60, y, w - 120, 18)
                var x = 80; while (x < w - 160) { val bw = 40 + r.nextInt(70); val bh = 90 + r.nextInt(110); g.color = Color(r.nextInt(230), r.nextInt(230), r.nextInt(230)); g.fillRoundRect(x, y - bh, bw, bh, 14, 14); x += bw + 12 + r.nextInt(30) } }
        },
        // Speckled and busy surfaces: marks in both directions, but not writing.
        Kind("carpet", 1200, 1500) { g, w, h, r ->
            val base = pick(r, Color(150, 60, 60), Color(120, 120, 124), Color(200, 180, 150), Color(60, 80, 120)); g.color = base; g.fillRect(0, 0, w, h)
            repeat(60000) { g.color = shade(base, 0.6 + r.nextDouble() * 0.8); g.fillRect(r.nextInt(w), r.nextInt(h), 3 + r.nextInt(5), 3 + r.nextInt(5)) }
        },
        Kind("granite", 1200, 1500) { g, w, h, r ->
            val base = pick(r, Color(210, 206, 200), Color(150, 146, 144), Color(196, 160, 140)); g.color = base; g.fillRect(0, 0, w, h)
            repeat(9000) { g.color = shade(base, if (r.nextInt(3) == 0) 1.2 else 0.35 + r.nextDouble() * 0.6); val s = 4 + r.nextInt(16); g.fillOval(r.nextInt(w), r.nextInt(h), s, 3 + r.nextInt(12)) }
        },
        Kind("bricks", 1300, 1500) { g, w, h, r ->
            val base = pick(r, Color(170, 84, 62), Color(222, 216, 206), Color(140, 110, 90)); g.color = shade(base, if (r.nextBoolean()) 1.25 else 0.55); g.fillRect(0, 0, w, h)
            val bh = 60 + r.nextInt(40); val bw = bh * 5 / 2
            for (y in 0..h / bh) for (x in -1..w / bw) { g.color = shade(base, 0.85 + r.nextDouble() * 0.3); g.fillRect(x * bw + (if (y % 2 == 0) 0 else bw / 2) + 4, y * bh + 4, bw - 8, bh - 8) }
            repeat(4000) { g.color = shade(base, 0.6 + r.nextDouble() * 0.6); g.fillRect(r.nextInt(w), r.nextInt(h), 3, 3) }
        },
        Kind("leaves", 1200, 1500) { g, w, h, r ->
            g.color = Color(40, 60, 34); g.fillRect(0, 0, w, h)
            repeat(3500) { g.color = Color(40 + r.nextInt(80), 90 + r.nextInt(110), 30 + r.nextInt(50)); val o = g.transform; val x = r.nextInt(w).toDouble(); val y = r.nextInt(h).toDouble(); g.rotate(r.nextDouble() * 6, x, y)
                g.fillOval(x.toInt(), y.toInt(), 30 + r.nextInt(50), 10 + r.nextInt(16)); g.transform = o }
        },
        Kind("woven", 1200, 1400) { g, w, h, r ->
            val base = pick(r, Color(190, 150, 96), Color(110, 76, 50), Color(214, 206, 190)); val s = 18 + r.nextInt(22)
            for (y in 0..h / s) for (x in 0..w / s) { val along = (x + y) % 2 == 0; g.color = shade(base, 0.8 + r.nextDouble() * 0.3); g.fillRect(x * s, y * s, s, s)
                g.color = shade(base, 0.5); if (along) { g.fillRect(x * s, y * s, s, 3) } else { g.fillRect(x * s, y * s, 3, s) } }
        },
        Kind("keyboard", 1600, 700) { g, w, h, r ->
            val dark = r.nextBoolean(); g.color = if (dark) Color(50, 50, 54) else Color(205, 206, 210); g.fillRect(0, 0, w, h)
            for (y in 0..4) for (x in 0..13) { g.color = if (dark) Color(20, 20, 22) else Color(240, 240, 242); g.fillRoundRect(20 + x * 112, 30 + y * 130, 100, 116, 14, 14)
                g.color = if (dark) Color(220, 220, 220) else Color(60, 60, 60); g.font = Font("SansSerif", Font.PLAIN, 40); g.drawString(('A' + r.nextInt(26)).toString(), 40 + x * 112, 90 + y * 130) }
        },
        Kind("bedsheet", 1300, 1500) { g, w, h, r ->
            val base = pick(r, Color(210, 120, 130), Color(130, 160, 200), Color(230, 220, 200), Color(110, 150, 110))
            g.color = base; g.fillRect(0, 0, w, h); val s = 90 + r.nextInt(90)
            g.color = Color(255, 255, 255, 90); var x = 0; while (x < w) { g.fillRect(x, 0, s / 2, h); x += s }
            g.color = Color(30, 30, 60, 60); var y = 0; while (y < h) { g.fillRect(0, y, w, s / 2); y += s }
        },
    )

    /** [per] scenes of every kind; a scene's name never changes, so half of them can be kept for checking. */
    fun all(per: Int = 12): List<NonPage> = kinds.flatMap { k -> (0 until per).map { i -> make(k, i) } }

    private fun make(kind: Kind, index: Int): NonPage {
        val r = Random(kind.name.hashCode() * 131L + index)
        // The room: a wall over a floor, with a skirting line.
        val room = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)
        val g = room.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val wall = pick(r, Color(190, 150, 130), Color(224, 220, 210), Color(150, 170, 160), Color(110, 112, 120), Color(206, 196, 160))
        val floor = pick(r, Color(196, 194, 188), Color(140, 100, 66), Color(100, 96, 92))
        val floorY = 820 + r.nextInt(380)
        g.paint = GradientPaint(0f, 0f, shade(wall, 0.7 + r.nextDouble() * 0.4), W.toFloat(), H.toFloat(), shade(wall, 0.7 + r.nextDouble() * 0.4)); g.fillRect(0, 0, W, H)
        g.color = floor; g.fillPolygon(intArrayOf(0, W, W, 0), intArrayOf(floorY, floorY + r.nextInt(120) - 60, H, H), 4)
        g.dispose()
        val bgr = bufToMat(room)
        // The thing itself, warped onto the wall.
        val flat = BufferedImage(kind.w, kind.h, BufferedImage.TYPE_INT_RGB)
        val fg = flat.createGraphics(); fg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        kind.draw(fg, kind.w, kind.h, r); fg.dispose()
        val cut = index % 3 == 2
        val share = (if (cut) 1.02 else 0.62) + r.nextDouble() * 0.24
        val scale = minOf(W * share / kind.w, H * share / kind.h).let { if (cut) maxOf(W * 0.75 / kind.w, it) else it }
        val hw = kind.w * scale / 2; val hh = kind.h * scale / 2
        val cx = W / 2 + (r.nextDouble() - 0.5) * (if (cut) 260 else 60); val cy = H / 2 + (r.nextDouble() - 0.5) * (if (cut) 420 else 60)
        val a = Math.toRadians((r.nextDouble() - 0.5) * 16); val skew = 0.16
        val q = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (sx, sy) ->
            val x = sx * hw * (1 - r.nextDouble() * skew); val y = sy * hh * (1 - r.nextDouble() * skew)
            Point(cx + x * Math.cos(a) - y * Math.sin(a), cy + x * Math.sin(a) + y * Math.cos(a)) }
        val hm = Imgproc.getPerspectiveTransform(MatOfPoint2f(Point(0.0, 0.0), Point(kind.w.toDouble(), 0.0), Point(kind.w.toDouble(), kind.h.toDouble()), Point(0.0, kind.h.toDouble())), MatOfPoint2f(*q.toTypedArray()))
        val warped = Mat(); Imgproc.warpPerspective(bufToMat(flat), warped, hm, Size(W.toDouble(), H.toDouble()), Imgproc.INTER_AREA)
        val mask = Mat.zeros(H, W, CvType.CV_8U); Imgproc.fillPoly(mask, listOf(MatOfPoint(*q.toTypedArray())), Scalar(255.0))
        warped.copyTo(bgr, mask)
        // Wear and grain, so the surface is as sharp as a real one: fine scratches and specks.
        val worn = matToBuf(bgr); val sg = worn.createGraphics(); sg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        repeat(260) { val x = r.nextInt(W); val y = r.nextInt(H); val c = if (r.nextBoolean()) 255 else 0; sg.color = Color(c, c, c, 40 + r.nextInt(90)); sg.stroke = BasicStroke(1f + r.nextFloat())
            sg.drawLine(x, y, x + r.nextInt(31) - 15, y + r.nextInt(31) - 15) }
        sg.dispose(); bufToMat(worn).copyTo(bgr)
        // Light: a patch of sun, a shadow, a ramp over the frame; then a slightly soft lens and sensor noise.
        val light = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB); val lg = light.createGraphics()
        val level = 120 + r.nextInt(50)
        lg.paint = GradientPaint(0f, 0f, Color(level, level, level), W * r.nextFloat(), H.toFloat(), Color((level * 0.7).toInt(), (level * 0.68).toInt(), (level * 0.66).toInt())); lg.fillRect(0, 0, W, H)
        fun blob(c: Color) { val x = r.nextInt(W - 200); val y = r.nextInt(H - 300); lg.color = c
            lg.fill(Path2D.Double().apply { moveTo(x.toDouble(), y.toDouble()); lineTo(x + 160.0 + r.nextInt(260), y - 60.0 + r.nextInt(120)); lineTo(x + 100.0 + r.nextInt(320), y + 200.0 + r.nextInt(260)); lineTo(x - 80.0, y + 160.0 + r.nextInt(260)); closePath() }) }
        if (index % 2 == 0) blob(Color(238, 236, 228))
        if (index % 4 < 2) blob(Color((level * 0.55).toInt(), (level * 0.55).toInt(), (level * 0.6).toInt()))
        lg.dispose()
        val lm = bufToMat(light); Imgproc.GaussianBlur(lm, lm, Size(0.0, 0.0), 4.0)
        Core.multiply(bgr, lm, bgr, 1 / 150.0)
        Imgproc.GaussianBlur(bgr, bgr, Size(0.0, 0.0), 0.5)
        addNoise(bgr, r, 3.0, 1.0)
        return NonPage("${kind.name}_%02d".format(index), kind.name, cut, bgr)
    }
}
