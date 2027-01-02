import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.*
import org.opencv.core.*
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * `livegate`: what the live camera outlines and what Auto would take, on real pages and on things that are no page,
 * with and without the page evidence ([com.example.scanpro.scanner.PageEvidence]). Runs the live path: the full picture
 * with a quarter-size colour map, no photo-only steps.
 *
 * - `docscanner`, `smartdoc`: the real photos of the validation and dev splits; `_close`: the same photo cut to a sixth
 *   round the page, as a phone held at scanning distance sees it (from further away Auto waits for the page to be larger).
 * - `drawn_page`, `drawn_nopage`: the bench's drawn scenes. `room`: [NonPageScenes], doors to bedsheets.
 * - `extra=<file,file>`: your own pictures, printed one by one; nothing is copied.
 *
 * Every picture belongs to half 0 (thresholds were set on it) or half 1 (checked on it). "Auto" leaves sharpness out, so a
 * soft drawing does not count as held back. Options: `only=<text>`, `step=<n>` (every n-th SmartDoc frame), `out=<csv>`,
 * `dump=<folder>` (pictures with the outline: red Auto, blue outlined, grey neither).
 */
object LiveGateBench {
    private class Item(val group: String, val name: String, val half: Int, val load: () -> Mat)
    private class Result(val item: Item, val outlineBefore: Boolean, val autoBefore: Boolean, val outline: Boolean, val auto: Boolean)

    private fun scaled(b: Mat) = RealBench.scaledForAnalysis(b).also { b.release() }

    /** The photo as if the phone were held closer: cut to [truth] (shares) with a sixth of its size round it. */
    private fun closer(b: Mat, truth: List<P>): Mat {
        val x0 = truth.minOf { it.x }; val x1 = truth.maxOf { it.x }; val y0 = truth.minOf { it.y }; val y1 = truth.maxOf { it.y }
        val mx = (x1 - x0) / 6; val my = (y1 - y0) / 6
        val l = ((x0 - mx).coerceAtLeast(0.0) * b.cols()).toInt(); val r = ((x1 + mx).coerceAtMost(1.0) * b.cols()).toInt()
        val t = ((y0 - my).coerceAtLeast(0.0) * b.rows()).toInt(); val o = ((y1 + my).coerceAtMost(1.0) * b.rows()).toInt()
        val view = b.submat(t, o, l, r); val s = 1280.0 / maxOf(r - l, o - t); val out = Mat()
        Imgproc.resize(view, out, Size((r - l) * s, (o - t) * s), 0.0, 0.0, if (s > 1) Imgproc.INTER_LINEAR else Imgproc.INTER_AREA)
        view.release(); b.release()
        return out
    }

    /** One frame as the camera's analyser sees it, with the time spent on the page evidence when [times] is given. */
    fun live(bgr: Mat, mode: ScanMode = ScanMode.DOCUMENT, times: MutableList<Double>? = null, features: ((PageEvidence.Measure) -> Unit)? = null): DocumentDetection {
        val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        val rgba = Mat(); Imgproc.cvtColor(bgr, rgba, Imgproc.COLOR_BGR2RGBA)
        val small = Mat(); Imgproc.resize(rgba, small, Size(bgr.cols() / 4.0, bgr.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
        val chroma = DocumentEdgeDetector.chromaMap(small); val planes = DocumentEdgeDetector.colourPlanes(small)
        val work = Mat()
        try {
            val d = DocumentEdgeDetector.detect(gray, chroma, planes, null, mode, learnedFor(gray, planes))
            d.quad?.let { q ->
                Imgproc.resize(gray, work, Size(d.frameWidth.toDouble(), d.frameHeight.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                val points = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).map { Point(it.x.toDouble() * work.cols(), it.y.toDouble() * work.rows()) }
                val start = System.nanoTime(); val m = PageEvidence.measure(points, work, chroma); times?.add((System.nanoTime() - start) / 1e6)
                if (m != null) features?.invoke(m)
            }
            return d
        } finally { listOf(gray, rgba, small, chroma, planes, work).forEach { it.release() } }
    }

    fun run(args: Array<String>) {
        fun option(name: String) = args.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
        val items = ArrayList<Item>()
        DatasetManifest.check(DatasetManifest.defaultFile().readText()).rows.filter { it.source.startsWith("huggingface") && it.split == "val" }.forEach { r ->
            val half = Math.floorMod(r.group.hashCode(), 2); val f = File("datasets", r.file)
            items += Item("docscanner", r.id, half) { scaled(RealBench.loadUpright(f)) }
            items += Item("docscanner_close", r.id, half) { closer(RealBench.loadUpright(f), r.polygon!!) }
        }
        // `dim=0.6`: the same pictures in poor light.
        val dim = option("dim")?.toDouble() ?: 1.0
        val step = option("step")?.toInt() ?: 1
        val truth = File("datasets/smartdoc2015/truth.csv")
        // The first three documents of every kind are SmartDoc's dev split; the held-out ones are not looked at here.
        if (truth.isFile) truth.readLines().drop(1).filter { it.isNotBlank() }.map { it.split(',') }.filter { it[2].takeLast(3).toInt() <= 3 }
            .filterIndexed { i, _ -> i % step == 0 }.forEach { c ->
                val half = Math.floorMod((c[1] + c[2]).hashCode(), 2); val f = File("datasets/smartdoc2015/frames", c[0])
                val v = c.drop(4).map { it.toDouble() }; val page = (0..3).map { k -> P(v[2 * k] / 1920, v[2 * k + 1] / 1080) }
                items += Item("smartdoc", c[0], half) { scaled(RealBench.loadUpright(f)) }
                items += Item("smartdoc_close", c[0], half) { closer(RealBench.loadUpright(f), page) }
            }
        (scenes(true) + hardScenes() + smallObjectScenes()).filter { !it.name.startsWith("k_") }.forEachIndexed { i, s ->
            items += Item(if (s.name.startsWith("n_") || s.name.startsWith("s_")) "drawn_nopage" else "drawn_page", s.name, i % 2) { s.color.clone() }
        }
        NonPageScenes.all().forEachIndexed { i, s -> items += Item("room", s.name + if (s.cut) "_cut" else "", (i / 2) % 2) { s.bgr.clone() } }
        option("extra")?.split(',')?.forEach { f -> items += Item("extra", File(f).name, 0) { scaled(Imgcodecs.imread(f)) } }

        val out = option("out")?.let { File(it).printWriter() }
        out?.println("group,name,half,verdict,confidence,area,outline_before,auto_before,outline,auto,stroke_cells,text_cells,edges_across,edges_down,level,lighter,chroma,cut,even")
        val times = ArrayList<Double>(); val results = ArrayList<Result>()
        for (item in items) {
            if (option("only")?.let { it !in item.group + "/" + item.name } == true) continue
            val img = item.load().also { if (dim != 1.0) it.convertTo(it, -1, dim) }; var f = ""
            val d = live(img, times = times) { m ->
                f = "%.2f,%.2f,%d,%d,%d,%d,%s,%d,%.2f".format(m.strokeCells, m.textCells, m.edgesAcross, m.edgesDown, m.level, m.lighterSides, m.chroma, m.cutSides, m.even)
            }
            val before = d.copy(pageVerdict = PageVerdict.NOT_MEASURED)
            // Sharpness left out: a blurred frame waits for a sharp one, it does not say what the thing is.
            fun auto(x: DocumentDetection) = x.copy(blurScore = 1e6).isReady
            val r = Result(item, before.showsLiveOutline(), auto(before), d.showsLiveOutline(), auto(d)); results += r
            val row = "${item.group},${item.name},${item.half},${d.pageVerdict},%.2f,%.3f,${r.outlineBefore},${r.autoBefore},${r.outline},${r.auto},$f".format(d.confidence, d.areaRatio)
            out?.println(row)
            if (item.group == "extra") println("$row | ${d.guidance}")
            option("dump")?.let { folder ->
                d.quad?.let { q ->
                    val points = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).map { p -> Point(p.x.toDouble() * img.cols(), p.y.toDouble() * img.rows()) }
                    val colour = if (r.auto) Scalar(0.0, 0.0, 255.0) else if (r.outline) Scalar(255.0, 60.0, 0.0) else Scalar(120.0, 120.0, 120.0)
                    Imgproc.polylines(img, listOf(MatOfPoint(*points.toTypedArray())), true, colour, 4)
                }
                Imgcodecs.imwrite("$folder/${item.group}_${File(item.name).nameWithoutExtension}.jpg", img)
            }
            img.release()
        }
        out?.close()
        println("group | half | pictures | outlined before -> after | Auto before -> after")
        results.groupBy { it.item.group }.forEach { (group, all) ->
            for ((half, rows) in listOf("0" to all.filter { it.item.half == 0 }, "1" to all.filter { it.item.half == 1 }, "all" to all)) println(
                "$group | $half | ${rows.size} | ${rows.count { it.outlineBefore }} -> ${rows.count { it.outline }} | ${rows.count { it.autoBefore }} -> ${rows.count { it.auto }}"
            )
        }
        times.drop(50).sorted().takeIf { it.isNotEmpty() }?.let { println("page evidence: median %.2f ms, 95%% %.2f ms on this machine".format(it[it.size / 2], it[it.size * 95 / 100])) }
    }
}
