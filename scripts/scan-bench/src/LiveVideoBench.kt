import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.DataInputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.hypot

/**
 * `livevideo`: how finding the page feels in the camera, on SmartDoc's hand-held videos (documents 001 to 003, the dev split).
 * `record`: every second frame (10 a second) goes through the live finder, as the analyser does it, and what it said is kept in
 * datasets/smartdoc2015/live (git-ignored). Each video is cut to a fixed window round where its page is ([closer]), as a
 * phone held at scanning distance sees it. Without `record` the kept answers are replayed through the app's own
 * [OutlineTracker], [Steadiness] and [AutoCountdown], which takes a second: for comparing their rules.
 * Desktop JVM: times are those of the video, not of a phone. Options: `only=<text>`, `clips`, `threads=<n>`.
 */
object LiveVideoBench {
    private val root = File("datasets/smartdoc2015")
    private val kept = File(root, "live")
    private const val STEP = 2
    private const val FRAME_MS = 50L * STEP

    class Frame(val at: Long, val truth: CropQuad?, val quad: CropQuad?, val shows: Boolean, val ready: Boolean, val why: String)

    private fun quad(v: List<Double>) = CropQuad(
        NormalizedPoint(v[0].toFloat(), v[1].toFloat()), NormalizedPoint(v[2].toFloat(), v[3].toFloat()),
        NormalizedPoint(v[4].toFloat(), v[5].toFloat()), NormalizedPoint(v[6].toFloat(), v[7].toFloat()))
    private fun CropQuad.list() = listOf(topLeft, topRight, bottomRight, bottomLeft).flatMap { listOf(it.x.toDouble(), it.y.toDouble()) }

    private fun truths(xml: File): Map<Int, List<Double>> {
        val out = HashMap<Int, List<Double>>()
        val frames = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml).getElementsByTagName("frame")
        for (i in 0 until frames.length) {
            val f = frames.item(i) as org.w3c.dom.Element
            if (f.getAttribute("rejected") == "true") continue
            val p = f.getElementsByTagName("point"); val at = HashMap<String, List<Double>>()
            for (k in 0 until p.length) (p.item(k) as org.w3c.dom.Element).let { at[it.getAttribute("name")] = listOf(it.getAttribute("x").toDouble(), it.getAttribute("y").toDouble()) }
            if (at.size == 4) out[f.getAttribute("index").toInt() - 1] = listOf("tl", "tr", "br", "bl").flatMap { at.getValue(it) }
        }
        return out
    }

    private fun record(video: File, name: String) {
        val truth = truths(File(video.path.removeSuffix(".avi") + ".gt.xml"))
        if (truth.isEmpty()) return
        val xs = truth.values.flatMap { v -> v.filterIndexed { i, _ -> i % 2 == 0 } }; val ys = truth.values.flatMap { v -> v.filterIndexed { i, _ -> i % 2 == 1 } }
        val mx = (xs.max() - xs.min()) / 12; val my = (ys.max() - ys.min()) / 12
        val l = (xs.min() - mx).coerceAtLeast(0.0).toInt(); val r = (xs.max() + mx).coerceAtMost(1920.0).toInt()
        val t = (ys.min() - my).coerceAtLeast(0.0).toInt(); val b = (ys.max() + my).coerceAtMost(1080.0).toInt()
        val blocks = PrintedBlockPage.Memory()
        val bytes = ByteArray(1920 * 1080 * 3); val full = Mat(1080, 1920, CvType.CV_8UC3)
        val lines = ArrayList<String>()
        val process = ProcessBuilder("ffmpeg", "-v", "error", "-threads", "1", "-i", video.path, "-vf", "select='not(mod(n\\,$STEP))'", "-vsync", "vfr", "-f", "rawvideo", "-pix_fmt", "bgr24", "-")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        DataInputStream(process.inputStream.buffered(1 shl 20)).use { input ->
            var n = 0
            while (true) {
                try { input.readFully(bytes) } catch (_: java.io.EOFException) { break }
                full.put(0, 0, bytes)
                val view = full.submat(t, b, l, r); val frame = Mat(); val s = 1280.0 / maxOf(r - l, b - t)
                Imgproc.resize(view, frame, Size((r - l) * s, (b - t) * s), 0.0, 0.0, if (s > 1) Imgproc.INTER_LINEAR else Imgproc.INTER_AREA); view.release()
                val gray = Mat(); Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY)
                val rgba = Mat(); Imgproc.cvtColor(frame, rgba, Imgproc.COLOR_BGR2RGBA)
                val small = Mat(); Imgproc.resize(rgba, small, Size(frame.cols() / 4.0, frame.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
                val chroma = DocumentEdgeDetector.chromaMap(small); val planes = DocumentEdgeDetector.colourPlanes(small)
                val d = DocumentEdgeDetector.detectLive(gray, chroma, planes, null, ScanMode.DOCUMENT, blocks, learnedFor(gray, planes))
                listOf(frame, gray, rgba, small, chroma, planes).forEach { it.release() }
                val shows = d.showsLiveOutline()
                val why = when {
                    d.quad == null -> "none"
                    !shows && d.confidence < DocumentDetection.LIVE_OUTLINE_CONFIDENCE -> "weak"
                    !shows && d.pageVerdict == PageVerdict.NOT_A_PAGE -> "notapage"
                    !shows -> "refused"
                    d.isReady -> "ready"
                    d.isBlurry -> "blurry"
                    d.confidence < DocumentDetection.READY_CONFIDENCE -> "unsure"
                    d.pageVerdict == PageVerdict.UNSURE -> "doubted"
                    else -> "notready"
                }
                val own = truth[n * STEP]?.chunked(2)?.flatMap { (x, y) -> listOf((x - l) / (r - l), (y - t) / (b - t)) }
                fun put(v: List<Number>?) = v?.joinToString(" ") { String.format(Locale.ROOT, "%.5f", it.toDouble()) } ?: "-"
                lines += "${n * FRAME_MS}|${put(own)}|${put(d.quad?.list())}|$shows|${d.isReady}|$why"
                n++
            }
        }
        process.waitFor(); full.release()
        File(kept, "$name.txt").writeText(lines.joinToString("\n"))
    }

    private fun read(f: File) = f.readLines().map { l ->
        val c = l.split('|'); fun q(s: String) = if (s == "-") null else quad(s.split(' ').map { it.toDouble() })
        Frame(c[0].toLong(), q(c[1]), q(c[2]), c[3].toBoolean(), c[4].toBoolean(), c[5])
    }

    /** Farthest corner from the truth, whichever corner either list starts with. */
    private fun off(q: CropQuad, truth: CropQuad, same: Boolean = false): Float {
        val a = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft); val b = listOf(truth.topLeft, truth.topRight, truth.bottomRight, truth.bottomLeft)
        return (if (same) 0..0 else 0..3).minOf { s -> (0 until 4).maxOf { i -> hypot(a[i].x - b[(i + s) % 4].x, a[i].y - b[(i + s) % 4].y) } }
    }

    private class Clip(val name: String, val frames: List<Frame>) {
        var shown = 0; var right = 0; var wrong = 0; var gone = 0; var labelled = 0; var firstAt = -1L; var steadyAt = -1L; var takenAt = -1L; var takenRight = false; var restarts = 0
    }

    private fun replay(c: Clip) {
        val tracker = OutlineTracker(); val steadiness = Steadiness(); val count = AutoCountdown()
        var was = false; var wasStable = false
        for (f in c.frames) {
            val now = 1_000L + f.at
            val drawn = tracker.update(f.quad, now, sure = f.shows)
            if (drawn != null) { if (c.firstAt < 0) c.firstAt = f.at }
            if (was && drawn == null) c.gone++
            was = drawn != null
            if (f.truth != null) {
                c.labelled++
                if (drawn != null) { c.shown++; if (off(drawn, f.truth) < RIGHT) c.right++ else c.wrong++ }
            }
            val stable = steadiness.onFrame(f.quad?.takeIf { f.ready }, now)
            if (stable && c.steadyAt < 0) c.steadyAt = f.at
            if (wasStable && !stable) c.restarts++
            wasStable = stable
            if (c.takenAt < 0 && count.update(now, stable && f.ready).complete && stable) { c.takenAt = f.at; c.takenRight = f.truth != null && off(f.quad!!, f.truth) < RIGHT }
        }
    }

    /**
     * The same videos with the phone held still by hand: the finder's real misses and its real error on each frame, on a page that
     * moves only as a hand sways. The sway is made up (a wandering of [mm] mm and a tremor of a tenth of that, on a page that fills
     * the picture at 30 cm); blurred frames count as sharp, as the blur here comes from the filming.
     */
    private fun heldByHand(c: Clip, mm: Double, seed: Long): Clip {
        val rnd = java.util.Random(c.name.hashCode() * 31L + seed); val still = c.frames.firstNotNullOf { it.truth }
        var x = 0.0; var y = 0.0; val a = mm / 300; val keep = Math.exp(-FRAME_MS / 700.0); val push = a * Math.sqrt(1 - keep * keep)
        fun CropQuad.moved(dx: Double, dy: Double) = quad(list().mapIndexed { i, v -> v + if (i % 2 == 0) dx else dy })
        return Clip(c.name, c.frames.filter { it.truth != null }.map { f ->
            x = x * keep + rnd.nextGaussian() * push; y = y * keep + rnd.nextGaussian() * push
            val dx = x + rnd.nextGaussian() * a / 10; val dy = y + rnd.nextGaussian() * a / 10
            val q = f.quad?.let { q ->
                val own = f.truth!!.list(); val s = (0 until 4).minBy { s -> off(rolled(q, s), f.truth, same = true) }; val e = rolled(q, s).list()
                quad(still.list().mapIndexed { i, v -> v + e[i] - own[i] }).moved(dx, dy)
            }
            Frame(f.at, still.moved(dx, dy), q, f.shows, f.ready || f.why == "blurry", f.why)
        })
    }

    private fun rolled(q: CropQuad, by: Int): CropQuad = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).let { CropQuad(it[by % 4], it[(by + 1) % 4], it[(by + 2) % 4], it[(by + 3) % 4]) }

    /** A corner within this share of the frame is right to the eye. */
    private const val RIGHT = 0.04f

    fun run(args: Array<String>) {
        fun option(name: String) = args.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
        val only = option("only")
        if ("record" in args) {
            kept.mkdirs()
            val pool = Executors.newFixedThreadPool(option("threads")?.toInt() ?: 4); val jobs = ArrayList<Future<*>>()
            File(root, "full").walkTopDown().filter { it.name.endsWith(".avi") && it.name.removeSuffix(".avi").takeLast(3).toInt() <= 3 }.sortedBy { it.path }.forEach { v ->
                val name = "${v.parentFile.name}_${v.name.removeSuffix(".avi")}"
                if (only == null || only in name) jobs += pool.submit { record(v, name) }
            }
            jobs.forEach { it.get() }; pool.shutdown()
        }
        val clips = kept.listFiles().orEmpty().filter { only == null || only in it.name }.sortedBy { it.name }.map { Clip(it.name.removeSuffix(".txt"), read(it)) }
        clips.forEach(::replay)
        fun late(xs: List<Long>, share: Double) = xs.map { if (it < 0) Long.MAX_VALUE else it }.sorted().let { it[((it.size - 1) * share).toInt()] }.let { if (it == Long.MAX_VALUE) "never" else "%.1f".format(it / 1000.0) }
        println("%-14s %5s %7s %7s %7s %7s %6s %6s %6s %6s %7s %7s %6s".format("group", "clips", "shown", "right", "wrong", "blinks", "1st", "1st90", "hold", "hold90", "taken", "right", "drops"))
        fun line(name: String, g: List<Clip>) {
            val n = g.sumOf { it.labelled }.coerceAtLeast(1).toDouble(); val secs = g.sumOf { it.frames.size } * FRAME_MS / 1000.0
            println("%-14s %5d %6.1f%% %6.1f%% %6.1f%% %7.2f %6s %6s %6s %6s %3d/%-3d %7d %6.2f".format(name, g.size, g.sumOf { it.shown } / n * 100, g.sumOf { it.right } / n * 100, g.sumOf { it.wrong } / n * 100,
                g.sumOf { it.gone } / secs * 10, late(g.map { it.firstAt }, .5), late(g.map { it.firstAt }, .9), late(g.map { it.steadyAt }, .5), late(g.map { it.steadyAt }, .9), g.count { it.takenAt >= 0 }, g.size, g.count { it.takenRight }, g.sumOf { it.restarts } / secs * 10))
        }
        line("all", clips)
        clips.groupBy { it.name.substringBefore('_') }.forEach { (k, v) -> line(k, v) }
        for (mm in listOf(1.0, 2.0, 3.0, 5.0)) {
            val held = (1L..4L).flatMap { seed -> clips.filter { !it.name.startsWith("background05") }.map { heldByHand(it, mm, seed) } }
            held.forEach(::replay); line("hand ${mm}mm", held)
        }
        val frames = clips.flatMap { it.frames }
        println("what the finder said, share of frames: " + frames.groupingBy { it.why }.eachCount().entries.sortedByDescending { it.value }.joinToString { "%s %.1f%%".format(it.key, it.value * 100.0 / frames.size) })
        println("blinks and drops: a drawn outline gone, a hold lost, per 10 seconds; hold and taken: first steady page, first countdown complete (seconds, clips)")
        if ("clips" in args) clips.forEach { line(it.name.replace("background", "b").takeLast(14), listOf(it)) }
    }
}
