// F549: the SmartDoc 2015 Challenge 1 bench (ICDAR 2015, CC BY 4.0): hand-held video frames of printed A4 documents with
// four labelled corners. Fetched by fetch-smartdoc.py into datasets/smartdoc2015/ (git-ignored, bench only here).
// `smartdoc split=dev` (documents 001 to 003: develop and tune here) or `smartdoc split=test heldout` (documents 004 and
// 005: a held-out score, run once per detector release, never tuned on). The split is by document, so the same sheet is
// never in both. `dump=<dir>` writes each frame with the true (green) and found (red) outline; `only=` filters by name.
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.DocumentDetection
import java.io.File

object SmartDocBench {
    private class Row(val file: String, val background: String, val document: String, val truth: List<P>) {
        val docType = document.dropLast(3)
        val docNumber = document.takeLast(3).toInt()
    }

    /** The labels follow the document (its own top left); the detector lists corners clockwise from the one nearest the image origin. */
    private fun imageOrder(q: List<P>): List<P> {
        val cx = q.sumOf { it.x } / 4; val cy = q.sumOf { it.y } / 4
        val clockwise = q.sortedBy { Math.atan2(it.y - cy, it.x - cx) }
        val start = clockwise.indices.minByOrNull { clockwise[it].x * clockwise[it].x + clockwise[it].y * clockwise[it].y } ?: 0
        return List(4) { clockwise[(start + it) % 4] }
    }

    private fun areaOf(c: List<P>, w: Int, h: Int): Double =
        Math.abs((0 until 4).sumOf { i -> c[i].x * c[(i + 1) % 4].y - c[(i + 1) % 4].x * c[i].y }) / 2 / (w.toDouble() * h)

    fun run(args: Array<String>) {
        val split = args.firstOrNull { it.startsWith("split=") }?.removePrefix("split=") ?: error("usage: smartdoc split=dev | smartdoc split=test heldout [dump=<dir>] [only=<text>]")
        require(split == "dev" || split == "test") { "split must be dev or test" }
        require(split == "dev" || "heldout" in args) { "the test split is a held-out score: add `heldout`, run it once, and never tune on it" }
        require(split == "dev" || args.none { it.startsWith("dump=") || it.startsWith("only=") }) { "dump= and only= are for the dev split: looking into the held-out frames would be tuning on them" }
        val root = File("datasets/smartdoc2015")
        val truthFile = File(root, "truth.csv")
        require(truthFile.isFile) { "not downloaded; run python3 -I fetch-smartdoc.py" }
        val only = args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")?.split(',')
        val dumpDir = args.firstOrNull { it.startsWith("dump=") }?.removePrefix("dump=")?.let { File(it).apply { mkdirs() } }
        val rows = truthFile.readLines().drop(1).filter { it.isNotBlank() }.map { l ->
            val c = l.split(',')
            val v = c.drop(4).map { it.toDouble() }
            Row(c[0], c[1], c[2], listOf(P(v[0], v[1]), P(v[2], v[3]), P(v[4], v[5]), P(v[6], v[7])))
        }.filter { (it.docNumber <= 3) == (split == "dev") }.filter { r -> only?.any { it in r.file } ?: true }
        require(rows.isNotEmpty()) { "no frames in split $split" }
        val log: (String) -> Unit = { println(it) }
        class R(val row: Row, val found: Boolean, val err: Double, val iou: Double, val ms: Double, val rawErr: Double = Double.NaN, val conf: Float = 0f, val area: Double = Double.NaN, val d: DocumentDetection? = null)
        RealBench.live = "live" in args
        val mlModel = if ("ml" in args) loadBenchTflite(false) else null
        val results = rows.map { row ->
            val bgr = RealBench.loadUpright(File(root, "frames/${row.file}"))
            require(!bgr.empty()) { "${row.file}: cannot read" }
            val fullW = bgr.cols().toDouble(); val fullH = bgr.rows().toDouble()
            val analysed = RealBench.scaledForAnalysis(bgr)
            val det = RealBench.detect(analysed, ScanMode.DOCUMENT, mlModel, null)
            val w = analysed.cols(); val h = analysed.rows()
            val truth = imageOrder(row.truth.map { P(it.x / fullW * w, it.y / fullH * h) })
            if (dumpDir != null) {
                val img = analysed.clone()
                fun draw(c: List<P>, colour: org.opencv.core.Scalar) = org.opencv.imgproc.Imgproc.polylines(img,
                    listOf(org.opencv.core.MatOfPoint(*c.map { org.opencv.core.Point(it.x, it.y) }.toTypedArray())), true, colour, 2)
                draw(truth, org.opencv.core.Scalar(0.0, 200.0, 0.0))
                det.corners?.let { draw(it, if (det.usable) org.opencv.core.Scalar(0.0, 0.0, 255.0) else org.opencv.core.Scalar(0.0, 140.0, 255.0)) }
                org.opencv.imgcodecs.Imgcodecs.imwrite(File(dumpDir, row.file).path, img)
                img.release()
            }
            bgr.release(); analysed.release()
            val rawErr = if (det.corners == null) Double.NaN else RealBench.cornerErrorPct(truth, det.corners, w, h)
            if (!det.usable || det.corners == null) R(row, false, Double.NaN, 0.0, det.ms, rawErr, det.confidence, det.corners?.let { areaOf(it, w, h) } ?: Double.NaN, det.detection)
            else R(row, true, rawErr, RealBench.quadIou(truth, det.corners, w, h), det.ms, rawErr, det.confidence, det.corners?.let { areaOf(it, w, h) } ?: Double.NaN, det.detection)
        }
        log("SmartDoc 2015 Challenge 1, $split split (${rows.size} frames, ${rows.map { it.document + it.background }.distinct().size} clips), classical detector, document mode")
        log("source zenodo.org/records/1230218; licence CC BY 4.0 (Burie et al., ICDAR 2015); desktop JVM, not a device claim")
        log("err% = mean corner distance / image diagonal, over frames with an outline; IoU(all) counts a missed page as 0")
        log("\n%-28s | %5s | %9s | %8s | %8s | %8s | %8s | %6s".format("group", "n", "found", "err% med", "err% mean", "<2% err", "IoU all", "IoU>.9"))
        fun med(xs: List<Double>) = xs.sorted().let { if (it.isEmpty()) Double.NaN else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        fun line(name: String, list: List<R>) {
            val errs = list.filter { it.found }.map { it.err }
            log("%-28s | %5d | %4d/%-4d | %8.2f | %8.2f | %4d/%-3d | %8.3f | %3d/%-3d".format(name, list.size, list.count { it.found }, list.size,
                med(errs), if (errs.isEmpty()) Double.NaN else errs.average(), errs.count { it < 2.0 }, list.size,
                list.map { it.iou }.average(), list.count { it.iou > 0.9 }, list.size))
        }
        line("all", results)
        results.groupBy { it.row.docType }.toSortedMap().forEach { (k, v) -> line("type $k", v) }
        results.groupBy { it.row.background }.toSortedMap().forEach { (k, v) -> line("background $k", v) }
        // What became of each frame: no outline at all; an outline the post-capture gate refused (right or wrong); a usable but
        // wrong outline; a right one (under 2% error).
        fun outcome(r: R) = when {
            r.rawErr.isNaN() -> "none"
            !r.found -> if (r.rawErr < 2.0) "refused-right" else "refused-wrong"
            r.err >= 2.0 -> "wrong"
            else -> "ok"
        }
        log("\n%-22s | %5s | %5s | %5s | %13s | %13s | %5s".format("outcome by background", "n", "ok", "none", "refused-right", "refused-wrong", "wrong"))
        (results.groupBy { it.row.background }.toSortedMap().map { it.key to it.value } + ("all" to results)).forEach { (k, v) ->
            val o = v.map(::outcome)
            log("%-22s | %5d | %5d | %5d | %13d | %13d | %5d".format(k, v.size, o.count { it == "ok" }, o.count { it == "none" },
                o.count { it == "refused-right" }, o.count { it == "refused-wrong" }, o.count { it == "wrong" })) }
        log("\nper clip: clip | frames | found | <2% err")
        results.groupBy { it.row.document + "/" + it.row.background }.toSortedMap().forEach { (k, v) ->
            log("%s | %d | %d | %d".format(k, v.size, v.count { it.found }, v.count { it.found && it.err < 2.0 })) }
        log("\nper frame: file | outcome | err% | confidence | area | clear | object | framed")
        results.forEach { r -> log("%s | %s | %s | %.2f | %.3f | %s | %s | %s".format(r.row.file, outcome(r), if (r.rawErr.isNaN()) "-" else "%.2f".format(r.rawErr), r.conf, r.area, r.d?.clearPageOutline, r.d?.looksLikeObject, r.d?.framedSides)) }
        val ms = results.map { it.ms }.sorted()
        log("\ndetect time (second call per frame, 1280 px long side): median %.1f ms, max %.1f ms; desktop JVM, not a device claim".format(ms[ms.size / 2], ms.last()))
    }
}
