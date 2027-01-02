import com.example.scanpro.scanner.*
import com.example.scanpro.model.ScanMode
import org.opencv.core.*
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Callable
import kotlin.math.*

/** `folder csv=<file> dir=<photos> out=<csv> [live] [n=,k=]`: photos with four corners each, as the app treats a captured photo (1600 px, then 1000 px) or a live frame (640 px). */
object FolderBench {
    class Row(val file: String, val group: String, val neg: Boolean, val w: Int, val h: Int, val c: List<Pair<Double, Double>>)
    fun iou(a: List<Pair<Double, Double>>, b: List<Pair<Double, Double>>): Double {
        fun mat(q: List<Pair<Double, Double>>) = Mat.zeros(400, 400, CvType.CV_8U).also { Imgproc.fillPoly(it, listOf(MatOfPoint(*q.map { p -> Point(p.first * 400, p.second * 400) }.toTypedArray())), Scalar(255.0)) }
        val x = mat(a); val y = mat(b); val i = Mat(); val u = Mat(); Core.bitwise_and(x, y, i); Core.bitwise_or(x, y, u)
        return (Core.countNonZero(i).toDouble() / max(1, Core.countNonZero(u))).also { listOf(x, y, i, u).forEach { m -> m.release() } }
    }
    fun sized(bgr: Mat, long: Double): Mat { val m = max(bgr.cols(), bgr.rows()); if (m <= long) return bgr.clone(); val k = long / m; return Mat().also { Imgproc.resize(bgr, it, Size(), k, k, Imgproc.INTER_AREA) } }
    fun one(bgr: Mat, live: Boolean, mode: ScanMode): DocumentDetection {
        val g = Mat(); Imgproc.cvtColor(bgr, g, Imgproc.COLOR_BGR2GRAY); val rgba = Mat(); Imgproc.cvtColor(bgr, rgba, Imgproc.COLOR_BGR2RGBA)
        val small = if (live) Mat().also { Imgproc.resize(rgba, it, Size(), 0.25, 0.25, Imgproc.INTER_AREA) } else rgba
        val c = DocumentEdgeDetector.chromaMap(small); val p = DocumentEdgeDetector.colourPlanes(small)
        return try { if (live) DocumentEdgeDetector.detectLive(g, c, p, null, mode, PrintedBlockPage.Memory(), learnedFor(g, p)) else DocumentEdgeDetector.detect(g, c, p, null, mode, learnedFor(g, p)) }
        finally { g.release(); rgba.release(); if (live) small.release(); c.release(); p.release() }
    }
    fun run(args: Array<String>) {
        fun a(k: String) = args.firstOrNull { it.startsWith("$k=") }?.substringAfter('=')
        val dir = a("dir")!!; val live = "live" in args; val only = a("only")?.split(',')
        val n = a("n")?.toInt() ?: 1; val k = a("k")?.toInt() ?: 0
        val rows = File(a("csv")!!).readLines().filter { it.isNotBlank() }.map { l -> val f = l.split(','); Row(f[0], f[1], f[2] == "1", f[3].toInt(), f[4].toInt(), (0..3).map { i -> (f[5 + 2 * i].toDoubleOrNull() ?: 0.0) to (f[6 + 2 * i].toDoubleOrNull() ?: 0.0) }) }
            .filterIndexed { i, r -> i % n == k && (only == null || r.file.substringBefore('.') in only) }
        val out = File(a("out")!!).printWriter(); val ex = Executors.newFixedThreadPool(a("threads")?.toInt() ?: 4)
        rows.map { r -> ex.submit(Callable {
            val full = Imgcodecs.imread("$dir/${r.file}", Imgcodecs.IMREAD_COLOR); val t = System.nanoTime()
            val mode = if (a("mode") == "id") ScanMode.ID_CARD else ScanMode.DOCUMENT; val minA = if (mode == ScanMode.ID_CARD) 0f else DocumentDetection.MIN_PAGE_AREA
            val s1 = sized(full, if (live) 640.0 else 1600.0); var d = one(s1, live, mode); var w = s1.cols(); var h = s1.rows()
            if (!live && !(d.quad != null && d.isUsableOutline(minA) && d.confidence >= 0.45f)) {
                val s2 = sized(full, 1000.0); val e = one(s2, false, mode)
                if (e.quad != null && ((!d.isUsableOutline(minA) && e.isUsableOutline(minA)) || (e.isUsableOutline(minA) == d.isUsableOutline(minA) && e.confidence > d.confidence))) { d = e; w = s2.cols(); h = s2.rows() }
                s2.release()
            }
            val ms = (System.nanoTime() - t) / 1e6
            val q = d.quad?.let { listOf(it.topLeft, it.topRight, it.bottomRight, it.bottomLeft).map { p -> p.x.toDouble() to p.y.toDouble() } }
            val i = if (q == null || r.neg) 0.0 else iou(q, r.c)
            val dg = hypot(w.toDouble(), h.toDouble())
            val err = if (q == null || r.neg) 1.0 else (0..3).minOf { s -> (0..3).sumOf { j -> hypot((q[(j + s) % 4].first - r.c[j].first) * w, (q[(j + s) % 4].second - r.c[j].second) * h) } / 4 / dg }
            full.release(); s1.release()
            String.format(Locale.ROOT, "%s,%s,%d,%.3f,%.4f,%.2f,%d,%s,%s,%.0f,%s", r.file, r.group, if (r.neg) 1 else 0, i, err, d.confidence, if (d.quad != null && d.isUsableOutline(minA)) 1 else 0, d.guidance, d.pageVerdict, ms, q?.joinToString(" ") { "%.4f %.4f".format(Locale.ROOT, it.first, it.second) } ?: "")
        }) }.forEach { out.println(it.get()) }
        out.close(); ex.shutdown()
    }
}
