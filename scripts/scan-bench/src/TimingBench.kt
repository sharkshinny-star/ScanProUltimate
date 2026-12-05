// R167a / F403: repeatable desktop timing harness. Every number it prints is "desktop JVM, not a device claim".
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.scanner.DocumentEdgeDetector
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * `timing [samples=30] [warmup=5] [out=<file>]`
 *
 * 1. Frame analysis: [DocumentEdgeDetector.detect] as the live analyser calls it (grey 1280 x 960 frame, colour-strength
 *    map and colour planes at a quarter size, as LiveChroma makes them, no learned finder since it ships off), on the 12
 *    fixed standard scenes of the bench. The maps are made outside the timed span (the app makes them from YUV bytes).
 *    p50 and p95 over every sample of every scene.
 * 2. Page enhancement: [MatFilters.look] for each filter, enhance on (the app's default, F360) and off, on one fixed
 *    3000 x 4000 page (12 MP) cut from a bench scene. p50 and p95.
 * The 10-page export is timed in the app module (`ExportTimingTest`), because it needs the Android graphics stack.
 */
object TimingBench {
    fun run(args: Array<String>) {
        val samples = args.firstOrNull { it.startsWith("samples=") }?.removePrefix("samples=")?.toInt() ?: 30
        val warmup = args.firstOrNull { it.startsWith("warmup=") }?.removePrefix("warmup=")?.toInt() ?: 5
        require(samples >= 30) { "at least 30 samples" }
        val outFile = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=")?.let { File(it).apply { absoluteFile.parentFile?.mkdirs(); writeText("") } }
        val log: (String) -> Unit = { println(it); outFile?.appendText(it + "\n") }
        log("R167a desktop timing harness: desktop JVM, not a device claim")
        log("machine: ${machine()}")
        log("OpenCV ${Core.VERSION} (desktop org.openpnp build; the app ships its own trimmed 4.14 build for ARM)")
        log("warm-up $warmup per item, samples $samples per item (per scene for frames), one calling thread (OpenCV may use its own worker threads), wall clock (System.nanoTime)")

        // ---- 1. frame analysis ----
        val list = scenes(false)
        class Frame(val name: String, val gray: Mat, val chroma: Mat, val planes: Mat)
        fun quarter(m: Mat): Mat { val s = Mat(); Imgproc.resize(m, s, Size(m.cols() / 4.0, m.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA); m.release(); return s }
        val frames = list.map { s ->
            val rgba = Mat(); Imgproc.cvtColor(s.color, rgba, Imgproc.COLOR_BGR2RGBA)
            Frame(s.name, s.gray, quarter(DocumentEdgeDetector.chromaMap(rgba)), quarter(DocumentEdgeDetector.colourPlanes(rgba))).also { rgba.release() }
        }
        repeat(warmup) { frames.forEach { f -> DocumentEdgeDetector.detect(f.gray, f.chroma, f.planes, null, ScanMode.DOCUMENT) } }
        val perScene = frames.associate { f ->
            f.name to List(samples) {
                val t = System.nanoTime(); DocumentEdgeDetector.detect(f.gray, f.chroma, f.planes, null, ScanMode.DOCUMENT); (System.nanoTime() - t) / 1e6
            }
        }
        val all = perScene.values.flatten()
        log("\n== 1. Frame analysis (DocumentEdgeDetector.detect, document mode, 1280x960 grey + quarter-size colour maps, no learned finder)")
        log("fixtures: ${frames.size} fixed bench scenes (${frames.joinToString(" ") { it.name }}), ${frames.first().gray.cols()}x${frames.first().gray.rows()}")
        log("all scenes: n=${all.size}, p50 %.2f ms, p95 %.2f ms, max %.2f ms".format(pct(all, 0.5), pct(all, 0.95), all.max()))
        perScene.forEach { (name, t) -> log("  %-24s p50 %6.2f  p95 %6.2f".format(name, pct(t, 0.5), pct(t, 0.95))) }

        // ---- 2. page enhancement ----
        val src = list.first { it.name == "clean_a4_desk" }.let { s -> s to s.truth }
        val page = fixturePage(src.first, src.second)
        log("\n== 2. Page enhancement (MatFilters.look on one fixed 3000x4000 RGB page cut flat from scene `${src.first.name}`; input copied outside the timed span)")
        log("%-12s | %-7s | %3s | %9s | %9s".format("filter", "enhance", "n", "p50 ms", "p95 ms"))
        for (filter in PageFilter.entries) for (enhance in listOf(true, false)) {
            if (filter == PageFilter.ORIGINAL && enhance) continue
            val adj = PageAdjustments(enhance = enhance)
            fun once(): Double {
                val copy = page.clone()
                val t = System.nanoTime(); val out = MatFilters.look(copy, filter, adj); val ms = (System.nanoTime() - t) / 1e6
                if (out !== copy) out.release(); copy.release()
                return ms
            }
            repeat(warmup) { once() }
            val t = List(samples) { once() }
            log("%-12s | %-7s | %3d | %9.0f | %9.0f".format(filter.name, if (enhance) "on" else "off", t.size, pct(t, 0.5), pct(t, 0.95)))
        }
        page.release()
        log("\nAll numbers above: desktop JVM, not a device claim.")
    }

    /** Nearest-rank percentile. */
    fun pct(xs: List<Double>, p: Double): Double { val s = xs.sorted(); return s[minOf(s.size - 1, maxOf(0, Math.ceil(p * s.size).toInt() - 1))] }

    private fun fixturePage(scene: Scene, truth: List<P>): Mat {
        val bgr = scene.color.clone() // bench scenes are BGR
        val rgb = RealBench.cutOut(bgr, truth.map { P(it.x / bgr.cols(), it.y / bgr.rows()) })
        val big = Mat(); Imgproc.resize(rgb, big, Size(3000.0, 4000.0), 0.0, 0.0, Imgproc.INTER_LINEAR)
        bgr.release(); rgb.release()
        return big
    }

    fun machine(): String {
        val cpu = runCatching { File("/proc/cpuinfo").readLines().first { it.startsWith("model name") }.substringAfter(":").trim() }.getOrDefault("unknown CPU")
        val rt = Runtime.getRuntime()
        return "$cpu, ${rt.availableProcessors()} cores visible, ${System.getProperty("os.name")} ${System.getProperty("os.arch")}, " +
            "JVM ${System.getProperty("java.vendor")} ${System.getProperty("java.version")}, max heap ${rt.maxMemory() / (1 shl 20)} MB"
    }
}
