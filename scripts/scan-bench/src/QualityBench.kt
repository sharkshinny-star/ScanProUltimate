import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * `quality` (2026-12-22): what the other modes are blind to, on drawn A4 pages at the size a phone photo gives them
 * (2,480 x 3,508), photographed under a known light with noise and JPEG, so the truth of every mark is known:
 *
 * - faint: pencil and pale ink of several strengths. `kept` is how far a stroke stands from the paper (CIE76) as a share
 *   of how far it does on the page itself (Black and white: the share of the stroke that came out black).
 * - marks: stamps, signatures and pens in colour. `kept` as above, `chroma` the share of their colour that is left, `hue`
 *   how many degrees it turned.
 * - paper: coloured and low-contrast paper. `ink` is the text's contrast (L*), `even` the paper's unevenness (sigma of L*).
 * - picture: pages with a photo over a growing share of them, and dark blocks. `err` is the mean L* error of the photo,
 *   `clip` its share at pure black or white, `mottle` the unevenness of a flat dark block, `block` its L* (drawn: about 25).
 * - shadow: hard and soft shadow edges. `dirty` is the share of the paper left visibly grey (L* under 94), `edge` the same
 *   within a band along the shadow's edge, `ink` the text's contrast inside the shadow.
 * - fills: table headers at 80, 88 and 94 % of the paper's light, a pale blue one, a tinted column and box, a pale grey
 *   drawing, in even light and half in a shadow. `kept` as above, `mottle` how uneven the fill came out (sigma of L*).
 * - all scenes: `grain` (sigma of the fine high-pass on paper), `halo` (paper beside strokes darker or lighter than the
 *   rest), `prev` (mean grey difference between the preview made at 1,280 px and the saved page shrunk to it).
 *
 * `pages=<folder>`: the same looks on real pages already cut out flat (one image each; the group is the name up to `_`).
 * There is no truth, so everything is measured against the photo itself, on masks read from it: `shade` the share of the
 * paper left grey (L* under 92), `text` the contrast of the ink, `faint` how far strokes only 15-30 % darker than
 * their paper stand out (read on their centre lines) against the photo, `grain` of the paper, `pclip` the share of broad mid-tone areas (photos, blocks) sent
 * to pure black or white, `corr` how well the tones inside them still follow the photo's (1: the same picture), `chroma`
 * the colour coloured pixels keep. Medians per group.
 *
 * `dump=<dir>` writes input and outputs, `only=<text>` picks scenes. Everything is drawn here: nothing is downloaded.
 */
object QualityBench {
    private const val W = 2480
    private const val H = 3508
    private val FILTERS = listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW)

    /** As the app saves a page: Enhance off (F707). The bench's stub still has it on by default, which `enhance` measures. */
    private val LOOK = PageAdjustments(enhance = false)

    private class Mark(val name: String, val mask: Mat)
    class Scene(val name: String, val page: Mat, val photo: Mat, private val marks: List<Any>, val shadowEdge: Mat? = null, val shade: Mat? = null) {
        internal fun marks() = marks
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    private class Canvas(paper: Color) {
        val image = BufferedImage(W, H, BufferedImage.TYPE_3BYTE_BGR)
        val g: Graphics2D = pen(image)
        val marks = ArrayList<Mark>()
        init { g.color = paper; g.fillRect(0, 0, W, H) }
        fun pen(on: BufferedImage): Graphics2D = on.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        }
        /** Draws with [draw] on the page and, in white, on a mask of its own. */
        fun mark(name: String, color: Color, draw: (Graphics2D) -> Unit) {
            g.color = color; draw(g)
            val m = BufferedImage(W, H, BufferedImage.TYPE_BYTE_GRAY); val mg = pen(m); mg.color = Color.WHITE; draw(mg); mg.dispose()
            val mat = Mat(H, W, CvType.CV_8U); mat.put(0, 0, (m.raster.dataBuffer as DataBufferByte).data)
            Imgproc.threshold(mat, mat, 200.0, 255.0, Imgproc.THRESH_BINARY)
            marks.firstOrNull { it.name == name }?.let { Core.bitwise_or(it.mask, mat, it.mask); mat.release(); return }
            marks += Mark(name, mat)
        }
        fun mat(): Mat {
            g.dispose()
            val bgr = Mat(H, W, CvType.CV_8UC3); bgr.put(0, 0, (image.raster.dataBuffer as DataBufferByte).data)
            Imgproc.cvtColor(bgr, bgr, Imgproc.COLOR_BGR2RGB)
            return bgr
        }
    }

    private val WORDS = "the ledger of repairs lists each room by number and gives the date on which work was agreed paid and signed for in full by the tenant".split(" ")

    private fun text(c: Canvas, ink: Color, top: Int, bottom: Int, left: Int = 220, right: Int = W - 220, size: Int = 42, name: String = "print") {
        val font = Font("Liberation Serif", Font.PLAIN, size); var y = top; var k = 0
        c.mark(name, ink) { g ->
            g.font = font; y = top; k = 0
            while (y < bottom) {
                val line = StringBuilder()
                while (g.fontMetrics.stringWidth(line.toString() + WORDS[k % WORDS.size]) < right - left) { line.append(WORDS[k % WORDS.size]).append(' '); k++ }
                g.drawString(line.toString(), left, y); y += (size * 1.55).toInt()
            }
        }
    }

    /** A line of joined-up "handwriting": loops of varying height, the pen [width] px wide. */
    private fun scribble(g: Graphics2D, x0: Int, y: Int, x1: Int, width: Float, seed: Long, height: Double = 34.0) {
        val r = Random(seed); val path = Path2D.Double(); path.moveTo(x0.toDouble(), y.toDouble()); var x = x0.toDouble()
        while (x < x1) {
            if (r.nextInt(7) == 0) { x += 34; path.moveTo(x, y.toDouble()); continue }
            val h = height * (0.5 + r.nextDouble() * (if (r.nextInt(5) == 0) 1.6 else 0.6)); val w = 20 + r.nextDouble() * 14
            path.curveTo(x + w * 0.9, y - h * 0.2, x + w * 0.9, y - h, x + w * 0.45, y - h); path.curveTo(x, y - h, x + w * 0.3, y + 3.0, x + w, y.toDouble()); x += w
        }
        g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(path)
    }

    private fun stamp(g: Graphics2D, cx: Int, cy: Int, label: String) {
        g.stroke = BasicStroke(9f); g.drawOval(cx - 210, cy - 210, 420, 420); g.stroke = BasicStroke(4f); g.drawOval(cx - 180, cy - 180, 360, 360)
        g.font = Font("Liberation Sans", Font.BOLD, 74); g.drawString(label, cx - g.fontMetrics.stringWidth(label) / 2, cy + 26)
    }

    /** A drawn "photograph": hills, sky, a face-like oval, texture and deep shade, tones from about 8 to 248. */
    private fun photo(w: Int, h: Int, seed: Long, grey: Boolean): Mat {
        val r = Random(seed); val out = Mat(h, w, CvType.CV_8UC3); val row = ByteArray(w * 3)
        val rough = Mat(h / 6 + 1, w / 6 + 1, CvType.CV_32F); Core.setRNGSeed(seed.toInt()); Core.randn(rough, 0.0, 26.0)
        Imgproc.GaussianBlur(rough, rough, Size(0.0, 0.0), 1.2); Imgproc.resize(rough, rough, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_CUBIC)
        val tex = FloatArray(w * h); rough.get(0, 0, tex); rough.release(); val phase = r.nextDouble() * 6
        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toDouble() / w; val v = y.toDouble() / h
                val hill = 0.45 + 0.12 * sin(u * 7 + phase) + 0.05 * sin(u * 19)
                var red: Double; var green: Double; var blue: Double
                if (v < hill) { val t = v / hill; red = 120 + 110 * t; green = 160 + 80 * t; blue = 222 + 20 * t }
                else { val t = ((v - hill) / (1 - hill)).coerceIn(0.0, 1.0); red = 120 - 100 * t; green = 132 - 104 * t; blue = 60 - 40 * t
                    val n = tex[y * w + x] * (1 - 0.6 * t); red += n; green += n; blue += n * 0.6 }
                val face = hypot((u - 0.68) / 0.13, (v - 0.55) / 0.24)
                if (face < 1) { val s = 1 - 0.35 * face - 0.35 * (u - 0.60); red = 226 * s; green = 178 * s; blue = 150 * s }
                if (grey) { val y0 = 0.3 * red + 0.59 * green + 0.11 * blue; red = y0; green = y0; blue = y0 }
                row[x * 3] = red.coerceIn(8.0, 248.0).toInt().toByte(); row[x * 3 + 1] = green.coerceIn(8.0, 248.0).toInt().toByte(); row[x * 3 + 2] = blue.coerceIn(8.0, 248.0).toInt().toByte()
            }
            out.put(y, 0, row)
        }
        return out
    }

    // ---- the camera ----------------------------------------------------------------------------------------------

    /** The light on the page: 1 is full light. */
    private fun gradient(x: Double, y: Double) = 0.80 + 0.17 * x - 0.10 * y

    private fun shoot(page: Mat, noise: Double, seed: Int, tint: DoubleArray = doubleArrayOf(1.0, 0.985, 0.95), blur: Double = 0.9, light: (Double, Double) -> Double = ::gradient): Mat {
        val small = Mat(H / 4, W / 4, CvType.CV_32FC3); val row = FloatArray(W / 4 * 3)
        for (y in 0 until H / 4) { for (x in 0 until W / 4) { val l = light(x / (W / 4.0), y / (H / 4.0)); for (c in 0..2) row[x * 3 + c] = (l * tint[c]).toFloat() }; small.put(y, 0, row) }
        val field = Mat(); Imgproc.resize(small, field, page.size(), 0.0, 0.0, Imgproc.INTER_LINEAR); small.release()
        val f = Mat(); page.convertTo(f, CvType.CV_32FC3); Core.multiply(f, field, f); field.release()
        Imgproc.GaussianBlur(f, f, Size(0.0, 0.0), blur)
        // Sensor grain after a phone's own noise reduction: a little wider than a pixel, a third of it in colour.
        Core.setRNGSeed(seed); val n1 = Mat(H, W, CvType.CV_32F); Core.randn(n1, 0.0, noise * 1.9); Imgproc.GaussianBlur(n1, n1, Size(0.0, 0.0), 0.7)
        val n3 = Mat(); Core.merge(listOf(n1, n1, n1), n3); Core.add(f, n3, f); n1.release()
        Core.randn(n3, 0.0, noise * 0.9); Imgproc.GaussianBlur(n3, n3, Size(0.0, 0.0), 0.9); Core.add(f, n3, f); n3.release()
        val out = Mat(); f.convertTo(out, CvType.CV_8UC3); f.release()
        val buf = org.opencv.core.MatOfByte(); Imgcodecs.imencode(".jpg", out, buf, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 96)); out.release()
        return Imgcodecs.imdecode(buf, Imgcodecs.IMREAD_COLOR).also { buf.release() }
    }

    private val WHITE = Color(244, 243, 240)
    private fun pencil(level: Double, paper: Color = WHITE) = Color((paper.red * level).toInt(), (paper.green * level).toInt(), (paper.blue * level).toInt())

    private fun faint(noise: Double, name: String, dim: Double = 1.0): () -> Scene = {
        val c = Canvas(WHITE); text(c, Color(48, 48, 50), 260, 900)
        // Pencil at 92, 84, 72 and 58 % of the paper: a whisper, a hard pencil, a soft one, a weak printer.
        for ((i, level) in listOf(0.92, 0.85, 0.74, 0.60).withIndex()) for (k in 0 until 4) {
            val y = 1080 + i * 560 + k * 120
            c.mark("pencil%.0f".format(level * 100), pencil(level)) { scribble(it, 240, y, W - 240, if (k % 2 == 0) 3.2f else 5f, (i * 10 + k).toLong()) }
        }
        val marks = c.marks; val page = c.mat()
        Scene(name, page, shoot(page, noise, 11) { x, y -> gradient(x, y) * dim }, marks)
    }

    /** Print from the back shining through (blurred, pale) and a crease: neither is ink, both should go white. */
    private fun backside(): Scene {
        val c = Canvas(WHITE); text(c, Color(48, 48, 50), 260, 3200); val marks = ArrayList(c.marks); val page = c.mat()
        val b = Canvas(Color.WHITE); text(b, Color(222, 222, 222), 290, 3230, size = 46, name = "through"); val back = b.mat(); Core.flip(back, back, 1); Imgproc.GaussianBlur(back, back, Size(0.0, 0.0), 5.0)
        val through = b.marks[0].mask; Core.flip(through, through, 1); val front = marks[0] as Mark; val near = Mat()
        Imgproc.dilate(front.mask, near, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(25.0, 25.0))); Core.subtract(through, near, through); near.release()
        marks += Mark("through", through)
        val seen = Mat(); Core.multiply(page, back, seen, 1 / 255.0); back.release()
        return Scene("faint_backside", page, shoot(seen, 2.0, 12) { x, y -> gradient(x, y) * (1 - 0.07 * exp(-((y - 0.5) * 60).let { it * it })) }, marks).also { seen.release() }
    }

    private fun marks(noise: Double, name: String, tint: DoubleArray): () -> Scene = {
        val c = Canvas(WHITE); text(c, Color(40, 40, 42), 260, 1000)
        c.mark("stamp-red", Color(222, 96, 92)) { stamp(it, 520, 1400, "PAID") }
        c.mark("stamp-pale", Color(236, 176, 172)) { stamp(it, 1140, 1400, "COPY") }
        c.mark("stamp-blue", Color(150, 166, 224)) { stamp(it, 1760, 1400, "SEEN") }
        for ((i, pen) in listOf("pen-blue" to Color(52, 66, 168), "pen-red" to Color(206, 54, 56), "pen-green" to Color(48, 140, 82), "pen-yellow" to Color(238, 214, 96), "pen-lemon" to Color(250, 238, 140), "pen-pink" to Color(238, 150, 186), "pen-sky" to Color(130, 190, 236)).withIndex())
            c.mark(pen.first, pen.second) { g -> scribble(g, 240, 1780 + i * 138, 1200, 5f, 50L + i); scribble(g, 1300, 1780 + i * 138, W - 240, 3.4f, 70L + i) }
        c.mark("highlighter", Color(250, 238, 110)) { it.fillRect(230, 2790, 1500, 62) }
        text(c, Color(40, 40, 42), 2840, 3200)
        val marks = c.marks; val page = c.mat(); Scene(name, page, shoot(page, noise, 13, tint), marks)
    }

    private fun paper(name: String, colour: Color, ink: Color = Color(44, 42, 44), bright: Double = 1.0): () -> Scene = {
        val c = Canvas(colour); text(c, ink, 260, 3200)
        val marks = c.marks; val page = c.mat(); Scene("paper_$name", page, shoot(page, 2.0, 14) { x, y -> gradient(x, y) * bright }, marks)
    }

    /** A page whose photos cover [share] of it, with a dark table head and white letters on it. */
    private fun picture(share: Double, grey: Boolean = false): () -> Scene = {
        val c = Canvas(WHITE); val top = 700; val height = (share * H).toInt()
        c.mark("block", Color(58, 60, 66)) { it.fillRect(220, 220, W - 440, 170) }
        c.g.color = Color(240, 240, 240); c.g.font = Font("Liberation Sans", Font.BOLD, 64); c.g.drawString("Schedule of works", 900, 330)
        c.mark("navy", Color(30, 50, 110)) { it.fillRect(220, 460, 900, 110) }
        c.mark("midgrey", Color(128, 128, 130)) { it.fillRect(1240, 460, 1000, 110) }
        text(c, Color(44, 42, 44), top + height + 90, 3300)
        val x0 = if (share > 0.45) 0 else 150
        val page = c.mat(); val pic = photo(W - 2 * x0, height, 5, grey); val at = page.submat(top, top + height, x0, W - x0); pic.copyTo(at); at.release(); pic.release()
        val m = Mat.zeros(H, W, CvType.CV_8U); val on = m.submat(top + 12, top + height - 12, x0 + 12, W - x0 - 12); on.setTo(org.opencv.core.Scalar(255.0)); on.release()
        c.marks += Mark("photo", m)
        Scene("picture_%s%.0f".format(if (grey) "grey" else "", share * 100), page, shoot(page, 2.0, 15), c.marks)
    }

    /**
     * Forms: ruled tables whose header cells are 80, 88 and 94 % of the paper, one table with a tinted column, a tinted
     * panel with print on it, a pale tinted header in colour, and flat pale grey drawings. [shade]: a soft shadow over a part.
     */
    private fun fills(name: String, noise: Double, shade: Boolean): () -> Scene = {
        val c = Canvas(WHITE); val dark = Color(44, 42, 44); val font = Font("Liberation Sans", Font.BOLD, 40)
        fun table(name: String, fill: Color, x: Int, y: Int, w: Int) {
            c.mark(name, fill) { it.fillRect(x, y, w, 96) }
            c.g.color = dark; c.g.stroke = BasicStroke(3f); for (k in 0..5) c.g.drawLine(x, y + k * 96, x + w, y + k * 96); for (k in 0..3) c.g.drawLine(x + k * w / 3, y, x + k * w / 3, y + 480)
            c.g.font = font; for (k in 0..2) c.g.drawString(listOf("Item", "Room", "Cost")[k], x + k * w / 3 + 30, y + 62)
            c.g.font = Font("Liberation Serif", Font.PLAIN, 40); for (r in 1..4) for (k in 0..2) c.g.drawString(listOf("boiler", "attic", "12.50")[k], x + k * w / 3 + 30, y + r * 96 + 62)
        }
        table("fill80", pencil(0.80), 220, 220, 2040); table("fill88", pencil(0.88), 220, 780, 2040); table("fill94", pencil(0.94), 220, 1340, 2040)
        table("fillblue", Color(206, 222, 240), 220, 1900, 980)
        c.mark("column", pencil(0.88)) { it.fillRect(1700, 1900, 300, 480) }; c.g.color = dark; c.g.stroke = BasicStroke(3f); c.g.drawRect(1300, 1900, 960, 480); c.g.drawLine(1700, 1900, 1700, 2380); c.g.drawLine(2000, 1900, 2000, 2380)
        c.mark("panel", pencil(0.88)) { it.fillRect(220, 2480, 1100, 760) }
        c.mark("drawing", pencil(0.82)) { it.fillOval(1480, 2560, 330, 300); it.fillRect(1620, 2820, 50, 300); it.fillOval(1880, 2640, 300, 260); it.fillRect(2005, 2860, 50, 260) }
        text(c, dark, 2560, 3200, 270, 1270)
        val print = c.marks.first { it.name == "print" }.mask; val near = Mat(); Imgproc.dilate(print, near, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))
        val marks = c.marks; val page = c.mat(); val ink = Mat(); Imgproc.cvtColor(page, ink, Imgproc.COLOR_RGB2GRAY); Imgproc.threshold(ink, ink, 170.0, 255.0, Imgproc.THRESH_BINARY_INV); Imgproc.dilate(ink, ink, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(11.0, 11.0)))
        for (m in marks) if (m.name != "print") { Core.subtract(m.mask, near, m.mask); Core.subtract(m.mask, ink, m.mask); Imgproc.erode(m.mask, m.mask, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))) }
        // The rest of what is drawn is a mark too, so the paper measured is bare.
        val rest = Mat(); Core.subtract(ink, print, rest); marks += Mark("ruled", rest); near.release(); ink.release()
        Scene(name, page, shoot(page, noise, 17) { x, y -> gradient(x, y) * if (!shade) 1.0 else 1 - 0.42 / (1 + exp((hypot(x - 1.0, (y - 0.55) * 1.3) - 0.62) * 45)) }, marks)
    }

    /** A shadow: [level] of the light left inside it, its edge [soft] of the page wide; [distance] below 0 is inside. */
    private fun shadow(name: String, level: Double, soft: Double, distance: (Double, Double) -> Double): () -> Scene = {
        val c = Canvas(WHITE); text(c, Color(44, 42, 44), 260, 1700)
        for (k in 0 until 6) c.mark("pencil74", pencil(0.74)) { scribble(it, 240, 1900 + k * 150, W - 240, 5f, 90L + k) }
        text(c, Color(44, 42, 44), 2900, 3300)
        val marks = c.marks; val page = c.mat(); val edge = Mat.zeros(H / 4, W / 4, CvType.CV_8U); val inside = Mat.zeros(H / 4, W / 4, CvType.CV_8U)
        val row = ByteArray(W / 4); val row2 = ByteArray(W / 4)
        for (y in 0 until H / 4) { for (x in 0 until W / 4) { val d = distance(x / (W / 4.0), y / (H / 4.0)); row[x] = if (abs(d) < 0.03) -1 else 0; row2[x] = if (d < -0.03) -1 else 0 }; edge.put(y, 0, row); inside.put(y, 0, row2) }
        for (m in listOf(edge, inside)) Imgproc.resize(m, m, page.size(), 0.0, 0.0, Imgproc.INTER_NEAREST)
        Scene("shadow_$name", page, shoot(page, 2.0, 16) { x, y -> val t = ((distance(x, y) / soft) + 0.5).coerceIn(0.0, 1.0); gradient(x, y) * (level + (1 - level) * t * t * (3 - 2 * t)) }, marks, edge, inside)
    }

    private fun scenes(): List<Pair<String, () -> Scene>> = listOf(
        "faint_clean" to faint(1.2, "faint_clean"), "faint_noisy" to faint(3.2, "faint_noisy"), "faint_dim" to faint(3.0, "faint_dim", 0.5), "faint_backside" to ::backside,
        "marks_day" to marks(1.6, "marks_day", doubleArrayOf(1.0, 0.99, 0.97)), "marks_lamp" to marks(2.6, "marks_lamp", doubleArrayOf(1.0, 0.92, 0.74)),
        "paper_yellow" to paper("yellow", Color(250, 236, 150)), "paper_pink" to paper("pink", Color(246, 190, 204)), "paper_blue" to paper("blue", Color(170, 206, 238)),
        "paper_green" to paper("green", Color(150, 214, 160)), "paper_kraft" to paper("kraft", Color(196, 160, 118)), "paper_strong" to paper("strong", Color(244, 196, 40)),
        "paper_lowcontrast" to paper("lowcontrast", Color(206, 200, 190), Color(132, 126, 120)),
        "picture_25" to picture(0.25), "picture_40" to picture(0.40), "picture_50" to picture(0.50), "picture_55" to picture(0.55), "picture_65" to picture(0.65), "picture_grey40" to picture(0.40, grey = true),
        "fills_day" to fills("fills_day", 1.6, false), "fills_shade" to fills("fills_shade", 2.6, true),
        // A phone held over the lower half, its edge sharp; a hand's soft one; a book's gutter; a sheet's thin, hard shadow.
        "shadow_phone" to shadow("phone", 0.55, 0.012) { x, y -> max(abs(x - 0.45) - 0.28, 0.42 - y) },
        "shadow_hand" to shadow("hand", 0.62, 0.05) { x, y -> hypot(x - 1.0, (y - 0.9) * 1.3) - 0.62 },
        "shadow_gutter" to shadow("gutter", 0.35, 0.16) { x, _ -> x - 0.05 },
        "shadow_corner" to shadow("corner", 0.45, 0.006) { x, y -> (x * 0.8 + y * 0.6) - 0.42 },
    )

    // ---- measures ------------------------------------------------------------------------------------------------

    private fun lab(rgb: Mat): Mat { val f = Mat(); rgb.convertTo(f, CvType.CV_32FC3, 1 / 255.0); Imgproc.cvtColor(f, f, Imgproc.COLOR_RGB2Lab); return f }
    private fun mean(m: Mat, mask: Mat) = Core.mean(m, mask).`val`
    private fun sigma(m: Mat, mask: Mat): Double { val a = MatOfDouble(); val b = MatOfDouble(); Core.meanStdDev(m, a, b, mask); return b[0, 0][0].also { a.release(); b.release() } }
    private fun share(m: Mat, mask: Mat, below: Double): Double {
        val t = Mat(); Imgproc.threshold(m, t, below, 255.0, Imgproc.THRESH_BINARY_INV); t.convertTo(t, CvType.CV_8U); Core.bitwise_and(t, mask, t)
        return (100.0 * Core.countNonZero(t) / max(1, Core.countNonZero(mask))).also { t.release() }
    }
    private fun dE(a: DoubleArray, b: DoubleArray) = Math.sqrt((0..2).sumOf { (a[it] - b[it]) * (a[it] - b[it]) })
    private fun hue(a: DoubleArray) = Math.toDegrees(Math.atan2(a[2], a[1]))

    private fun previewGap(photo: Mat, full: Mat, filter: PageFilter, k: Double = 1280.0 / H): Double {
        val small = Mat(); Imgproc.resize(photo, small, Size(photo.cols() * k, photo.rows() * k), 0.0, 0.0, Imgproc.INTER_AREA)
        val prev = MatFilters.look(small, filter, LOOK, preview = true); val shrunk = Mat(); Imgproc.resize(full, shrunk, prev.size(), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(shrunk, shrunk, Size(0.0, 0.0), 1.0); Imgproc.GaussianBlur(prev, prev, Size(0.0, 0.0), 1.0)
        Core.absdiff(shrunk, prev, prev); return Core.mean(prev).`val`.take(3).average().also { shrunk.release(); prev.release() }
    }

    private class Blind(val shade: Double, val text: Double, val faint: Double?, val grain: Double, val pclip: Double?, val corr: Double?, val chroma: Double?)

    /** What the measures below look at, read from the photo: 0 nothing, 1 paper, 2 ink, 3 faint strokes, 4 broad mid tones. */
    private fun classes(photo: Mat): ByteArray {
        val w = photo.cols(); val h = photo.rows(); val n = w * h; val long = max(w, h)
        val g = Mat(); Imgproc.cvtColor(photo, g, Imgproc.COLOR_RGB2GRAY); val soft = Mat(); Imgproc.GaussianBlur(g, soft, Size(0.0, 0.0), max(0.6, long / 1800.0))
        fun closed(size: Int): Mat { val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size((size or 1).toDouble(), (size or 1).toDouble())); val m = Mat(); Imgproc.morphologyEx(soft, m, Imgproc.MORPH_CLOSE, k); k.release(); return m }
        val near = closed(long / 60); val broad = closed(long / 8); val a = ByteArray(n).also { soft.get(0, 0, it) }; val b = ByteArray(n).also { near.get(0, 0, it) }; val c = ByteArray(n).also { broad.get(0, 0, it) }
        val out = ByteArray(n); val rim = long / 60
        for (y in rim until h - rim) for (x in rim until w - rim) {
            val i = y * w + x; val v = a[i].toInt() and 255; val nv = max(1, b[i].toInt() and 255); val bv = max(1, c[i].toInt() and 255); val r = v.toDouble() / nv
            out[i] = when { nv < 0.80 * bv -> 4; r > 0.965 -> 1; r < 0.62 -> 2; else -> 0 }
        }
        faintLines(a, closed(max(7, long / 110)), b, c, w, h, out)
        listOf(g, soft, near, broad).forEach(Mat::release); return out
    }

    /**
     * Marks in [out] (3) the centre lines of faint strokes in [soft]: darker than both sides two pixels away, 15-30 % darker
     * than the paper right [beside] them, and long enough for a letter. Only the centre line counts: until 2026-12-22 every
     * pixel 7-22 % darker than its paper did, and four in five of those were the soft sides of black letters and the
     * bare paper between blurred lines of print, so the figure fell when that paper became white, with no stroke weaker.
     */
    private fun faintLines(soft: ByteArray, beside: Mat, near: ByteArray, broad: ByteArray, w: Int, h: Int, out: ByteArray) {
        val paper = ByteArray(w * h).also { beside.get(0, 0, it) }; beside.release(); val rim = max(w, h) / 50; val line = ByteArray(w * h)
        fun at(b: ByteArray, i: Int) = (b[i].toInt() and 255).toDouble()
        for (y in rim until h - rim) for (x in rim until w - rim) {
            val i = y * w + x; val v = at(soft, i)
            if (at(near, i) < 0.93 * at(broad, i) || v / max(1.0, at(paper, i)) !in 0.70..0.85) continue
            if (intArrayOf(2, 2 * w, 2 * w + 2, 2 * w - 2).any { v <= 0.985 * at(soft, i - it) && v <= 0.985 * at(soft, i + it) }) line[i] = -1
        }
        val m = Mat(h, w, CvType.CV_8U); m.put(0, 0, line); val labels = Mat(); val stats = Mat(); val centres = Mat()
        val count = Imgproc.connectedComponentsWithStats(m, labels, stats, centres, 8, CvType.CV_32S); val of = IntArray(w * h).also { labels.get(0, 0, it) }
        val row = IntArray(5); val long = BooleanArray(count) { k -> stats.get(k, 0, row); k > 0 && max(row[2], row[3]) >= max(6, max(w, h) / 150) }
        for (i in of.indices) if (long[of[i]]) out[i] = 3
        listOf(m, labels, stats, centres).forEach(Mat::release)
    }

    private fun blind(photo: Mat, out: Mat, kind: ByteArray, filter: PageFilter): Blind {
        val n = kind.size; val lo = lab(photo); val lf = lab(out); val a = FloatArray(n * 3).also { lo.get(0, 0, it) }; val b = FloatArray(n * 3).also { lf.get(0, 0, it) }; lo.release(); lf.release()
        fun mask(k: Int) = Mat(photo.size(), CvType.CV_8U).also { m -> m.put(0, 0, ByteArray(n) { if (kind[it].toInt() == k) -1 else 0 }) }
        var paper = 0; var grey = 0; val sums = DoubleArray(5); val counts = DoubleArray(5); var clipped = 0; var mids = 0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        val g = Mat(); Imgproc.cvtColor(out, g, Imgproc.COLOR_RGB2GRAY); val gb = ByteArray(n).also { g.get(0, 0, it) }; g.release()
        // The photo's own paper colour: colours are compared after it is taken off.
        for (i in 0 until n) { val k = kind[i].toInt(); sums[k] += a[i * 3].toDouble(); counts[k]++ ; if (k == 1) { paper++; if (b[i * 3] < 92f) grey++ } }
        val after = DoubleArray(5); val pa = DoubleArray(3); val pb = DoubleArray(3)
        for (i in 0 until n) { val k = kind[i].toInt(); after[k] += b[i * 3].toDouble(); if (k == 1) for (c in 0..2) { pa[c] += a[i * 3 + c].toDouble() / counts[1]; pb[c] += b[i * 3 + c].toDouble() / counts[1] }
            if (k == 4) { mids++; val v = gb[i].toInt() and 255; if (v == 0 || v == 255) clipped++; val x = a[i * 3].toDouble(); val y = b[i * 3].toDouble(); sx += x; sy += y; sxx += x * x; syy += y * y; sxy += x * y } }
        fun gap(k: Int) = (after[1] / counts[1] - after[k] / counts[k]) to (sums[1] / counts[1] - sums[k] / counts[k])
        var ca = 0.0; var cb = 0.0; var cn = 0
        for (i in 0 until n) { val x = hypot(a[i * 3 + 1] - pa[1], a[i * 3 + 2] - pa[2]); if (x > 22) { ca += x; cb += hypot(b[i * 3 + 1] - pb[1], b[i * 3 + 2] - pb[2]); cn++ } }
        val l = Mat(photo.size(), CvType.CV_32F).also { m -> m.put(0, 0, FloatArray(n) { b[it * 3] }) }; val soft = Mat(); Imgproc.GaussianBlur(l, soft, Size(5.0, 5.0), 0.0); Core.subtract(l, soft, l)
        val pm = mask(1); val eroded = Mat(); Imgproc.erode(pm, eroded, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))); val grain = sigma(l, eroded); listOf(l, soft, pm, eroded).forEach(Mat::release)
        val enough = n / 100; val m = mids.toDouble()
        val spread = Math.sqrt(max(1e-6, (sxx - sx * sx / max(1.0, m)) * (syy - sy * sy / max(1.0, m))))
        return Blind(100.0 * grey / max(1, paper), if (counts[2] < 50) 0.0 else gap(2).first, if (counts[3] < 60) null else gap(3).let { it.first / max(1.0, it.second) }, grain,
            if (mids < enough) null else 100.0 * clipped / mids, if (mids < enough) null else (sxy - sx * sy / m) / spread, if (cn < n / 300 || filter == PageFilter.GRAY || filter == PageFilter.BW) null else cb / ca)
    }

    private fun pages(folder: File, only: List<String>?, dump: File?, perPage: Boolean) {
        println("== quality on real pages (medians per group; ${folder.name})")
        val rows = sortedMapOf<String, MutableList<Blind>>()
        for (f in folder.listFiles()!!.filter { it.extension == "png" }.sortedBy { it.name }) {
            if (only != null && only.none { f.name.contains(it) }) continue
            val photo = Imgcodecs.imread(f.path); Imgproc.cvtColor(photo, photo, Imgproc.COLOR_BGR2RGB); val kind = classes(photo)
            for (filter in FILTERS) {
                val out = MatFilters.look(photo.clone(), filter, LOOK); val s = blind(photo, out, kind, filter)
                rows.getOrPut("%-5s %s".format(filter, f.name.substringBefore('_'))) { mutableListOf() } += s; rows.getOrPut("%-5s ALL".format(filter)) { mutableListOf() } += s
                if (perPage) println("%-28s %-5s | %s".format(f.nameWithoutExtension, filter, row(listOf(s))))
                if (dump != null) write(File(dump, "${f.nameWithoutExtension}_$filter.png"), out)
                out.release()
            }
            photo.release()
        }
        for ((k, v) in rows) println("%-22s | %s | n=%d".format(k, row(v), v.size))
    }

    /** `quality agree pages=<folder>`: how far a preview, at 0.6 of each picture's size, is from the filtered picture itself (grey levels). */
    private fun agree(folder: File) {
        val gaps = FILTERS.associateWith { ArrayList<Pair<Double, String>>() }
        for (f in folder.listFiles()!!.filter { it.extension == "png" }.sortedBy { it.name }) {
            val photo = Imgcodecs.imread(f.path); Imgproc.cvtColor(photo, photo, Imgproc.COLOR_BGR2RGB)
            for (filter in FILTERS) { val out = MatFilters.look(photo.clone(), filter, LOOK); gaps.getValue(filter) += previewGap(photo, out, filter, 0.6) to f.nameWithoutExtension; out.release() }
            photo.release()
        }
        for ((filter, v) in gaps) {
            val sorted = v.sortedBy { it.first }
            println("%-5s | mean %5.2f p95 %5.2f | far apart (over 10): %d of %d, worst %s".format(filter, sorted.map { it.first }.average(), sorted[(sorted.size * 0.95).toInt()].first, sorted.count { it.first > 10 }, sorted.size,
                sorted.takeLast(3).reversed().joinToString { "%s %.1f".format(it.second, it.first) }))
        }
    }

    private fun row(v: List<Blind>): String {
        fun m(f: (Blind) -> Double?): String { val x = v.mapNotNull(f).sorted(); return if (x.isEmpty()) "    -" else "%5.2f".format(x[x.size / 2]) }
        return "shade ${m { it.shade }} (mean %5.2f) text ${m { it.text }} faint ${m { it.faint }} grain ${m { it.grain }} pclip ${m { it.pclip }} corr ${m { it.corr }} chroma ${m { it.chroma }}".format(v.map { it.shade }.average())
    }

    /** `quality speed`: each filter on a full-size page. Processor time next to wall time, as the machine is often shared. */
    private fun time(names: List<String>) {
        val cpu = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
        for ((name, make) in scenes()) {
            if (names.none { name.contains(it) }) continue
            val photo = make().photo
            println("%-14s %s".format(name, FILTERS.joinToString("  ") { filter ->
                repeat(2) { MatFilters.look(photo.clone(), filter, LOOK).release() }
                val runs = List(11) {
                    val copy = photo.clone(); val c = cpu.processCpuTime; val t = System.nanoTime()
                    MatFilters.look(copy, filter, LOOK).release()
                    (System.nanoTime() - t) / 1e6 to (cpu.processCpuTime - c) / 1e6
                }
                "%s %4.0f ms (cpu %4.0f)".format(filter, runs.map { it.first }.sorted()[5], runs.map { it.second }.sorted()[5])
            }))
        }
    }

    fun run(args: Array<String>) {
        val only = args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")?.split(",")
        val dump = args.firstOrNull { it.startsWith("dump=") }?.let { File(it.removePrefix("dump=")).apply { mkdirs() } }
        args.firstOrNull { it.startsWith("pages=") }?.takeIf { "agree" in args }?.let { agree(File(it.removePrefix("pages="))); return }
        args.firstOrNull { it.startsWith("pages=") }?.let { pages(File(it.removePrefix("pages=")), only, dump, "list" in args); return }
        if ("speed" in args) { time(only ?: listOf("faint_noisy", "marks_day", "picture_40", "shadow_phone")); return }
        println("== quality: drawn A4 pages at 2,480 x 3,508 px, Enhance off (see QualityBench.kt for the columns)")
        for ((name, make) in scenes()) {
            if (only != null && only.none { name.contains(it) }) continue
            val s = make(); @Suppress("UNCHECKED_CAST") val marks = s.marks() as List<Mark>
            val all = Mat.zeros(H, W, CvType.CV_8U); marks.forEach { Core.bitwise_or(all, it.mask, all) }
            val near = Mat(); Imgproc.dilate(all, near, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))
            val far = Mat(); Imgproc.dilate(all, far, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(31.0, 31.0)))
            // Paper: away from every mark and the picture's rim; the ring next to strokes shows halos.
            val paper = Mat(); Core.bitwise_not(far, paper); val rim = Mat.zeros(H, W, CvType.CV_8U); Imgproc.rectangle(rim, org.opencv.core.Point(30.0, 30.0), org.opencv.core.Point(W - 30.0, H - 30.0), org.opencv.core.Scalar(255.0), -1)
            if (name.startsWith("picture")) Imgproc.rectangle(rim, org.opencv.core.Point(200.0, 200.0), org.opencv.core.Point(W - 200.0, 600.0), org.opencv.core.Scalar(0.0), -1)
            Core.bitwise_and(paper, rim, paper); rim.release()
            val ring = Mat(); Core.subtract(near, all, ring); val tight = Mat(); Imgproc.dilate(all, tight, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))); Core.subtract(ring, tight, ring); tight.release(); near.release(); far.release()
            val truth = lab(s.page); val truthPaper = mean(truth, paper)
            if (dump != null) write(File(dump, "${name}_INPUT.png"), s.photo)
            println("\n-- $name")
            for (filter in FILTERS) {
                val out = MatFilters.look(s.photo.clone(), filter, LOOK)
                if (dump != null) write(File(dump, "${name}_$filter.png"), out)
                val l3 = lab(out); val l = Mat(); Core.extractChannel(l3, l, 0); val white = mean(l3, paper)
                val blur = Mat(); Imgproc.GaussianBlur(l, blur, Size(5.0, 5.0), 0.0); Core.subtract(l, blur, blur)
                val parts = ArrayList<String>()
                parts += "paper %5.1f even %4.1f dirty %5.1f%% grain %4.2f halo %+5.1f".format(white[0], sigma(l, paper), share(l, paper, 94.0), sigma(blur, paper), mean(l3, ring)[0] - white[0])
                if (name.startsWith("paper")) parts += "chroma %4.1f (page %4.1f)".format(hypot(white[1], white[2]), hypot(truthPaper[1], truthPaper[2]))
                if (s.shadowEdge != null && s.shade != null) {
                    val band = Mat(); Core.bitwise_and(paper, s.shadowEdge, band); val p = marks.first { it.name == "print" }.mask; val inP = Mat(); Core.bitwise_and(p, s.shade, inP); val inPaper = Mat(); Core.bitwise_and(paper, s.shade, inPaper)
                    parts += "edge dirty %5.1f%% darkest %5.1f, ink in shade %4.1f".format(share(l, band, 94.0), 100.0 - ((0..100).firstOrNull { t -> share(l, band, 100.0 - t) <= 1.0 } ?: 100), mean(l3, inPaper)[0] - mean(l3, inP)[0]); listOf(band, inP, inPaper).forEach(Mat::release)
                }
                parts += "prev %4.2f".format(previewGap(s.photo, out, filter))
                println("%-5s | %s".format(filter, parts.joinToString(" | ")))
                val line = StringBuilder("      ")
                for (m in marks) {
                    val a = mean(l3, m.mask); val t = mean(truth, m.mask)
                    if (m.name == "photo") {
                        val g = Mat(); Imgproc.cvtColor(out, g, Imgproc.COLOR_RGB2GRAY); val tl = Mat(); Core.extractChannel(truth, tl, 0); Core.absdiff(tl, l, tl)
                        line.append(" photo err %4.1f clip %4.1f%%;".format(Core.mean(tl, m.mask).`val`[0], share(g, m.mask, 0.0) + 100 - share(g, m.mask, 254.0))); g.release(); tl.release()
                    } else if (m.name == "ruled") continue
                    else if (m.name in setOf("block", "navy", "midgrey")) {
                        val inner = Mat(); Imgproc.erode(m.mask, inner, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(31.0, 31.0))); val hole = Mat(); Imgproc.threshold(l, hole, a[0] + 25, 255.0, Imgproc.THRESH_BINARY_INV); hole.convertTo(hole, CvType.CV_8U); Core.bitwise_and(inner, hole, inner)
                        val soft = Mat(); Imgproc.GaussianBlur(l, soft, Size(0.0, 0.0), 4.0); line.append(" %s L %4.1f (%4.1f) mottle %4.1f;".format(m.name, mean(l3, inner)[0], t[0], sigma(soft, inner))); listOf(inner, hole, soft).forEach(Mat::release)
                    } else if (filter == PageFilter.BW) line.append(" %s %3.0f%%;".format(m.name, share(l, m.mask, 50.0)))
                    else {
                        line.append(" %s kept %.2f".format(m.name, dE(a, white) / max(1.0, dE(t, truthPaper))))
                        val ct = hypot(t[1], t[2]); if (ct > 12 && filter != PageFilter.GRAY && !name.startsWith("paper")) line.append(" chroma %.2f hue %+.0f".format(hypot(a[1], a[2]) / ct, ((hue(a) - hue(t) + 540) % 360) - 180))
                        if (name.startsWith("fills") && m.name != "print") { val soft = Mat(); Imgproc.GaussianBlur(l, soft, Size(0.0, 0.0), 4.0); line.append(" mottle %.1f".format(sigma(soft, m.mask))); soft.release() }
                        line.append(';')
                    }
                }
                println(line); listOf(out, l3, l, blur).forEach(Mat::release)
            }
            listOf(all, paper, ring, truth, s.page, s.photo, s.shadowEdge, s.shade).forEach { it?.release() }; marks.forEach { it.mask.release() }
        }
    }

    private fun write(file: File, rgb: Mat) { val bgr = Mat(); Imgproc.cvtColor(rgb, bgr, Imgproc.COLOR_RGB2BGR); Imgcodecs.imwrite(file.path, bgr); bgr.release() }
}
