// R169 / F404: the dataset manifest, its guard, and the DocScanner bench. See README.md ("Datasets").
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.DocumentEdgeDetector
import java.io.File
import com.example.scanpro.scanner.DocumentMlScorer
import java.security.MessageDigest


/** One manifest row. [polygon] is TL, TR, BR, BL as shares of the width and height; null only when the row says NOPAGE. */
class ManifestRow(
    val id: String, val source: String, val licence: String, val permission: String, val device: String,
    val condition: String, val category: String, val polygon: List<P>?, val split: String, val group: String,
    val trainingAllowed: Boolean, val file: String, val sha256: String,
    val curved: Boolean = false, val outline: List<P>? = null,
)

object DatasetManifest {
    val REQUIRED = listOf("id", "source", "licence", "consent_permission", "device", "capture_condition", "category",
        "ground_truth_polygon", "split", "group", "training_allowed", "file", "sha256")
    val SPLITS = setOf("train", "val", "test", "owner-test")
    /** Splits that are scored but never trained or tuned on: the DocScanner test split and the owner's own photos. */
    val HELD_OUT = setOf("test", "owner-test")
    private val IMAGE = Regex(".*\\.(jpe?g|png|webp|bmp|heic)$", RegexOption.IGNORE_CASE)

    fun defaultFile(): File = File("datasets/manifest.csv")

    /** RFC 4180 CSV: quoted fields may hold commas, quotes ("") and newlines. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val f = StringBuilder()
        var i = 0; var quoted = false
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"' && i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ }
                else if (c == '"') quoted = false else f.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(f.toString()); f.clear() }
                '\r' -> {}
                '\n' -> { row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf() }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    /** Problems that make the manifest unusable; empty means it may be used. */
    class Checked(val rows: List<ManifestRow>, val problems: List<String>)

    /**
     * Reads and checks [text]: every row needs an id, a source, a licence, a permission note, a split in train/val/test
     * and a polygon (4 corners within the image, or the explicit word NOPAGE); ids and hashes are unique; a group (the
     * photos of one physical sheet) never spans two splits; no row a licence keeps out of training is in `train`.
     */
    fun check(text: String): Checked {
        val table = parseCsv(text)
        if (table.isEmpty()) return Checked(emptyList(), listOf("manifest is empty"))
        val header = table[0].map { it.trim() }
        val missing = REQUIRED.filter { it !in header }
        if (missing.isNotEmpty()) return Checked(emptyList(), listOf("manifest lacks columns: ${missing.joinToString()}"))
        val col = header.withIndex().associate { it.value to it.index }
        val problems = mutableListOf<String>(); val rows = mutableListOf<ManifestRow>()
        table.drop(1).forEachIndexed { n, cells ->
            val line = n + 2
            fun v(name: String) = cells.getOrNull(col.getValue(name))?.trim().orEmpty()
            val id = v("id").ifEmpty { "line $line" }
            listOf("id", "source", "licence", "consent_permission", "file", "sha256").forEach { if (v(it).isEmpty()) problems += "$id: no $it" }
            val split = v("split")
            if (split !in SPLITS) problems += "$id: split must be train, val, test or owner-test (is \"$split\")"
            val polyText = v("ground_truth_polygon")
            var polygon: List<P>? = null
            when {
                polyText.isEmpty() -> problems += "$id: no ground-truth polygon (write NOPAGE for a photo with no page)"
                polyText.equals("NOPAGE", ignoreCase = true) -> {}
                else -> runCatching {
                    polyText.split(';').map { pt -> pt.trim().split(Regex("\\s+")).map { it.toDouble() }.let { P(it[0], it[1]) } }
                }.onSuccess { pts ->
                    if (pts.size != 4) problems += "$id: polygon needs 4 corners, has ${pts.size}"
                    else if (pts.any { it.x !in -0.5..1.5 || it.y !in -0.5..1.5 }) problems += "$id: polygon corners must be shares of the width and height"
                    else polygon = pts
                }.onFailure { problems += "$id: polygon unreadable (\"$polyText\")" }
            }
            val allowed = when (v("training_allowed").lowercase()) { "yes" -> true; "no" -> false; else -> { problems += "$id: training_allowed must be yes or no"; false } }
            if (split == "train" && !allowed) problems += "$id: in train, but its licence or permission does not allow training"
            val pageShape = if ("page_shape" in col) v("page_shape") else ""
            val isCurved = pageShape.equals("curved", ignoreCase = true)
            val curvedOutline: List<P>? = if ("curved_outline" in col) {
                val raw = v("curved_outline")
                if (raw.isBlank()) null else runCatching {
                    raw.split(';').map { pt -> pt.trim().split(Regex("\\s+")).map { it.toDouble() }.let { P(it[0], it[1]) } }
                }.getOrNull()
            } else null
            rows += ManifestRow(id, v("source"), v("licence"), v("consent_permission"), v("device"), v("capture_condition"),
                v("category"), polygon, split, v("group").ifEmpty { id }, allowed, v("file"), v("sha256").lowercase(),
                isCurved, curvedOutline)
        }
        rows.groupBy { it.id }.filter { it.value.size > 1 }.keys.forEach { problems += "duplicate id: $it" }
        rows.groupBy { it.sha256 }.filter { it.key.isNotEmpty() && it.value.size > 1 }.values.forEach { dup ->
            problems += "the same image is listed more than once: ${dup.joinToString { it.id }}"
        }
        rows.groupBy { it.group }.forEach { (g, list) ->
            val splits = list.map { it.split }.toSet()
            if (splits.size > 1) problems += "group $g spans splits ${splits.sorted().joinToString("/")}: photos of one sheet must stay in one split"
        }
        return Checked(rows, problems)
    }

    fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /**
     * Images in the training folder [trainDir] (searched recursively) that must not be trained on: a manifest image in
     * `test` (a leak) or `val`, or one whose licence keeps it out of training. Matched by content (SHA-256), so a renamed
     * copy is still caught.
     */
    fun trainingLeaks(rows: List<ManifestRow>, trainDir: File): List<String> {
        val bySha = rows.associateBy { it.sha256 }
        return trainDir.walkTopDown().filter { it.isFile && IMAGE.matches(it.name) }.mapNotNull { f ->
            val r = bySha[sha256(f)] ?: return@mapNotNull null
            when {
                r.split == "test" -> "${f.name} is held-out test image ${r.id}"
                r.split == "owner-test" -> "${f.name} is held-out owner test image ${r.id}"
                r.split == "val" -> "${f.name} is validation image ${r.id}"
                !r.trainingAllowed -> "${f.name} is ${r.id}, whose licence does not allow training"
                else -> null
            }
        }.toList()
    }

    /** `dataset check [manifest=<csv>] [train=<folder>]`, `dataset selftest`. Exits non-zero on any problem. */
    fun run(args: Array<String>) {
        if ("selftest" in args) { DatasetSelfTest.run(); return }
        val file = args.firstOrNull { it.startsWith("manifest=") }?.removePrefix("manifest=")?.let(::File) ?: defaultFile()
        val checked = check(file.readText())
        val train = args.firstOrNull { it.startsWith("train=") }?.removePrefix("train=")?.let(::File)
        val leaks = if (train != null && checked.problems.isEmpty()) trainingLeaks(checked.rows, train) else emptyList()
        (checked.problems + leaks).forEach { println("REFUSED: $it") }
        val bySplit = checked.rows.groupingBy { it.split }.eachCount()
        println("dataset check: ${checked.rows.size} rows (${SPLITS.joinToString { "$it ${bySplit[it] ?: 0}" }}), " +
            "${checked.problems.size} manifest problems${if (train != null) ", ${leaks.size} training leaks in ${train.path}" else ""}")
        if (checked.problems.isNotEmpty() || leaks.isNotEmpty()) kotlin.system.exitProcess(1)
    }
}

/**
 * `docscanner split=val` (the dataset's dev split: develop and tune here) or `docscanner split=test heldout` (the held-out
 * score: run once, report it, never tune on it). The current classical detector, document mode, no learned finder (as the
 * app treats a captured photo); corner error (% of the diagonal) and IoU per category and per level (S1-S4).
 */
object DocScannerBench {
    fun run(args: Array<String>) {
        val split = args.firstOrNull { it.startsWith("split=") }?.removePrefix("split=") ?: error("usage: docscanner split=val | docscanner split=test heldout [out=<file>]")
        require(split == "val" || split in DatasetManifest.HELD_OUT) { "split must be val, test or owner-test" }
        val heldOut = split in DatasetManifest.HELD_OUT
        RealBench.live = "live" in args
        require(!heldOut || args.none { it == "diag" || it.startsWith("dump=") || it.startsWith("only=") }) {
            "diag, dump= and only= are for the val split: looking into the held-out photos would be tuning on them" }
        require(!heldOut || "heldout" in args) { "the $split split is a held-out score: add `heldout`, run it once, and never tune on it" }
        // owner-test: the owner's own photos (any source in that split), scored like the DocScanner test split.
        val owner = split == "owner-test"
        val outFile = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=")?.let { File(it).apply { absoluteFile.parentFile?.mkdirs(); writeText("") } }
        val log: (String) -> Unit = { println(it); outFile?.appendText(it + "\n") }
        val checked = DatasetManifest.check(DatasetManifest.defaultFile().readText())
        if (checked.problems.isNotEmpty()) { checked.problems.forEach { log("REFUSED: $it") }; error("manifest check failed; nothing measured") }
        // T95: `ids=<file>` scores only the listed photos (one cross-validation fold); `model=<file>` adds the learned
        // finder (used by the detector only in a `-PexperimentFinder` build; the app keeps it off).
        val ids = args.firstOrNull { it.startsWith("ids=") }?.removePrefix("ids=")?.let { File(it).readLines().map(String::trim).filter(String::isNotEmpty).toSet() }
        val model = if (benchModelPath != null) loadBenchTflite(false) else null
        require(model == null || DocumentMlScorer.IS_TRAINED) { "model= given but this build has the finder off; rebuild with -PexperimentFinder=pageonly" }
        val finderMs = mutableListOf<Double>()
        val rows = checked.rows.filter { (owner || it.source.startsWith("huggingface:Prj2-DocScanner/DocScanner")) && it.split == split && (ids == null || it.id in ids) }
            .filter { r -> args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")?.split(',')?.any { it in r.id } ?: true }
        require(rows.isNotEmpty()) { "no DocScanner rows in split $split" }
        require(ids == null || rows.size == ids.size) { "ids= lists ${ids!!.size} photos but ${rows.size} are in split $split" }
        val root = File("datasets")
        // T97 diagnosis aids: `dump=<dir>` writes each photo with the true outline (green) and the found one (red; orange when
        // the post-capture gate refuses it) to an ignored folder; `diag` prints, per photo, the winner's score and the closest
        // candidate the detector had (its error and score), which tells a missing candidate from a wrongly ranked one.
        val dumpDir = args.firstOrNull { it.startsWith("dump=") }?.removePrefix("dump=")?.let { File(it).apply { mkdirs() } }
        val diag = "diag" in args
        // T96 review of F414: `mode=RECEIPT` (BOOK, WHITEBOARD, TEXT) scores the photos in that scan mode; Document by default.
        val benchMode = args.firstOrNull { it.startsWith("mode=") }?.removePrefix("mode=")?.let { ScanMode.valueOf(it) } ?: ScanMode.DOCUMENT
        if (benchMode != ScanMode.DOCUMENT) log("scan mode: $benchMode")
        class R(val row: ManifestRow, val found: Boolean, val err: Double, val iou: Double, val ms: Double,
                val cErr: Double = Double.NaN, val cIou: Double = Double.NaN, val cand: CandidateCheck? = null)
        val results = rows.map { row ->
            val f = File(root, row.file)
            require(f.isFile) { "${row.id}: not downloaded; run python3 -I fetch-docscanner.py" }
            require(DatasetManifest.sha256(f) == row.sha256) { "${row.id}: file differs from the manifest (SHA-256); refusing to measure it" }
            val truthShares = requireNotNull(row.polygon) { "${row.id}: no polygon" }
            val bgr = RealBench.loadUpright(f); val analysed = RealBench.scaledForAnalysis(bgr)
            val det = RealBench.detect(analysed, benchMode, model, finderMs)
            val w = analysed.cols(); val h = analysed.rows()
            val truth = truthShares.map { P(it.x * w, it.y * h) }
            if (dumpDir != null) dumpOverlay(dumpDir, row, analysed, truth, det)
            val cand = if (diag) diagnose(row, analysed, truth, det, log) else null
            bgr.release(); analysed.release()
            if (!det.usable || det.corners == null) R(row, false, Double.NaN, 0.0, det.ms, cand = cand)
            else {
                val err = RealBench.cornerErrorPct(truth, det.corners, w, h)
                val iou = RealBench.quadIou(truth, det.corners, w, h)
                val cErr = if (row.curved && row.outline != null) {
                    val outlinePx = row.outline.map { P(it.x * w, it.y * h) }
                    RealBench.curvedCornerErrorPct(truth, outlinePx, det.corners, w, h)
                } else Double.NaN
                R(row, true, err, iou, det.ms, cErr, cand = cand)
            }
        }
        val finder = if (model == null) "no learned finder" else "learned finder ${File(benchModelPath!!).name} (experiment build)"
        log("${if (owner) "Owner photos" else "DocScanner"} $split split (${rows.size} photos, ${rows.map { it.group }.distinct().size} sheets${if (ids != null) ", ids from ${File(ids.let { args.first { a -> a.startsWith("ids=") }.removePrefix("ids=") }).name}" else ""}), classical detector, document mode, $finder")
        log("source ${rows.first().source}; licence: ${rows.first().licence}")
        log("desktop JVM, not a device claim (accuracy does not depend on the machine; ms does)")
        log("err% = mean corner distance / image diagonal, over photos with an outline; IoU(all) counts a missed page as 0")
        log("\n%-28s | %5s | %9s | %8s | %8s | %8s | %8s | %6s".format("group", "n", "found", "err% med", "err% mean", "<2% err", "IoU all", "IoU>.9"))
        fun med(xs: List<Double>) = xs.sorted().let { if (it.isEmpty()) Double.NaN else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        fun line(name: String, list: List<R>) {
            val errs = list.filter { it.found }.map { it.err }
            log("%-28s | %5d | %4d/%-4d | %8.2f | %8.2f | %4d/%-3d | %8.3f | %3d/%-3d".format(name, list.size, list.count { it.found }, list.size,
                med(errs), if (errs.isEmpty()) Double.NaN else errs.average(), errs.count { it < 2.0 }, list.size,
                list.map { it.iou }.average(), list.count { it.iou > 0.9 }, list.size))
        }
        line("all", results)
        results.groupBy { it.row.category }.toSortedMap().forEach { (k, v) -> line("category $k", v) }
        if (!owner) results.groupBy { it.row.id.substringAfterLast('-') }.toSortedMap().forEach { (k, v) -> line("level $k", v) }
        log("\nper photo: id | found | err% | IoU | ms")
        results.forEach { r -> log("%s | %s | %s | %.3f | %.1f".format(r.row.id, r.found, if (r.found) "%.2f".format(r.err) else "-", r.iou, r.ms)) }
        val ms = results.map { it.ms }.sorted()
        log("\ndetect time (second call per photo, 1280 px long side): median %.1f ms, max %.1f ms; desktop JVM, not a device claim".format(ms[ms.size / 2], ms.last()))
        if (finderMs.isNotEmpty()) finderMs.sorted().let { f -> log("finder time (MlPreprocess + bench interpreter, second call per photo): median %.1f ms, p95 %.1f ms; desktop JVM, not a device claim".format(f[f.size / 2], f[(f.size * 95 / 100).coerceAtMost(f.size - 1)])) }
        // PLAN-scan-1 (R206): was the true page among the candidates, and where did it rank? Per photo, and counted per
        // category and level, so a missing candidate (edge maps) is told from a wrongly ranked one (scoring).
        if (diag) {
            fun verdict(r: R): String {
                val c = r.cand!!
                return when {
                    r.found && r.err < 2.0 -> "ok"
                    c.oracleErr.isNaN() || c.oracleErr >= 2.0 -> "missing"
                    c.rank > 1 -> "ranked wrong"
                    else -> "lost after ranking"
                }
            }
            log("\ncandidates (2% err): missing = no candidate within 2%; ranked wrong = one within 2% but not ranked first;")
            log("lost after ranking = the first-ranked candidate is within 2% but the final outline is not (later steps or the gate)")
            log("%-28s | %5s | %5s | %7s | %12s | %18s".format("group", "n", "ok", "missing", "ranked wrong", "lost after ranking"))
            fun cLine(name: String, list: List<R>) {
                val v = list.map(::verdict)
                log("%-28s | %5d | %5d | %7d | %12d | %18d".format(name, list.size, v.count { it == "ok" }, v.count { it == "missing" },
                    v.count { it == "ranked wrong" }, v.count { it == "lost after ranking" }))
            }
            cLine("all", results)
            results.groupBy { it.row.category }.toSortedMap().forEach { (k, v) -> cLine("category $k", v) }
            if (!owner) results.groupBy { it.row.id.substringAfterLast('-') }.toSortedMap().forEach { (k, v) -> cLine("level $k", v) }
            log("\nper photo: id | verdict | candidates | closest candidate err% | its rank | final err%")
            results.forEach { r -> val c = r.cand!!
                log("%s | %s | %d | %s | %s | %s".format(r.row.id, verdict(r), c.count, if (c.oracleErr.isNaN()) "-" else "%.2f".format(c.oracleErr),
                    if (c.rank == 0) "-" else c.rank.toString(), if (r.found) "%.2f".format(r.err) else "-")) }
        }
        // T120: curved-aware scores (pages with page_shape=curved in the manifest).
        val curved = results.filter { it.row.curved && !it.cErr.isNaN() }
        if (curved.isNotEmpty()) {
            log("\ncurved-aware scores (${curved.size} curved pages): strict <2% err ${curved.count { it.err < 2.0 }}/${curved.size}, curved-aware <2% err ${curved.count { it.cErr < 2.0 }}/${curved.size}")
            curved.forEach { r -> log("  %s strict %.2f curved-aware %.2f".format(r.row.id, r.err, r.cErr)) }
        }
    }
}

private fun dumpOverlay(dir: File, row: ManifestRow, analysed: org.opencv.core.Mat, truth: List<P>, det: RealDetection) {
    val img = analysed.clone()
    fun draw(c: List<P>, colour: org.opencv.core.Scalar) = org.opencv.imgproc.Imgproc.polylines(img,
        listOf(org.opencv.core.MatOfPoint(*c.map { org.opencv.core.Point(it.x, it.y) }.toTypedArray())), true, colour, 2)
    draw(truth, org.opencv.core.Scalar(0.0, 200.0, 0.0))
    det.corners?.let { draw(it, if (det.usable) org.opencv.core.Scalar(0.0, 0.0, 255.0) else org.opencv.core.Scalar(0.0, 140.0, 255.0)) }
    org.opencv.imgcodecs.Imgcodecs.imwrite(File(dir, row.id + ".jpg").path, img)
    img.release()
}

/** `diag` result: number of candidates, the closest candidate's corner error (NaN with none) and its rank by score (0 with none). */
private class CandidateCheck(val count: Int, val oracleErr: Double, val rank: Int)

private fun oracle0(l: List<Triple<Double, Float, List<P>>>) = l.minByOrNull { it.first }

/** `diag`: the winner against the closest candidate the detector produced (collectOnly path: before enclosing/snap steps). */
private fun diagnose(row: ManifestRow, analysed: org.opencv.core.Mat, truth: List<P>, det: RealDetection, log: (String) -> Unit): CandidateCheck {
    val gray = org.opencv.core.Mat(); org.opencv.imgproc.Imgproc.cvtColor(analysed, gray, org.opencv.imgproc.Imgproc.COLOR_BGR2GRAY)
    val rgba = org.opencv.core.Mat(); org.opencv.imgproc.Imgproc.cvtColor(analysed, rgba, org.opencv.imgproc.Imgproc.COLOR_BGR2RGBA)
    val small = DocumentEdgeDetector.downscaledForMaps(rgba)
    val chroma = DocumentEdgeDetector.chromaMap(small ?: rgba); val planes = DocumentEdgeDetector.colourPlanes(small ?: rgba)
    val cands = DocumentEdgeDetector.collectCandidatesForTraining(gray, chroma, planes, null)
    listOf(gray, rgba, chroma, planes).forEach { it.release() }; small?.release()
    val w = analysed.cols().toDouble(); val h = analysed.rows().toDouble()
    val scored = cands.map { c ->
        val pts = c.points.map { P(it.x / c.analysisWidth * w, it.y / c.analysisHeight * h) }
        Triple(RealBench.cornerErrorPct(truth, pts, w.toInt(), h.toInt()), c.heuristicScore, pts)
    }
    val bestScore = scored.maxOfOrNull { it.second } ?: 0f
    // Per-side edge support: share of 40 samples along a side with a brightness step across it of at least 12 levels
    // (3 px either side), and the mean step sign (inside brighter = +). Frame-border sides print as "B".
    val g = org.opencv.core.Mat(); org.opencv.imgproc.Imgproc.cvtColor(analysed, g, org.opencv.imgproc.Imgproc.COLOR_BGR2GRAY)
    org.opencv.imgproc.Imgproc.GaussianBlur(g, g, org.opencv.core.Size(5.0, 5.0), 0.0)
    fun px(x: Double, y: Double): Double = g.get(y.toInt().coerceIn(0, g.rows() - 1), x.toInt().coerceIn(0, g.cols() - 1))[0]
    fun sides(q: List<P>): String = (0 until 4).joinToString(" ") { i ->
        val a = q[i]; val b = q[(i + 1) % 4]
        val m = 0.012 * maxOf(w, h)
        fun near(p: P) = p.x < m || p.y < m || p.x > w - m || p.y > h - m
        if (near(a) && near(b)) return@joinToString "B"
        val len = Math.hypot(b.x - a.x, b.y - a.y); val nx = -(b.y - a.y) / len; val ny = (b.x - a.x) / len
        val cx = q.sumOf { it.x } / 4; val cy = q.sumOf { it.y } / 4
        val sgn = if ((cx - (a.x + b.x) / 2) * nx + (cy - (a.y + b.y) / 2) * ny > 0) 1.0 else -1.0
        var hit = 0; var n = 0
        for (k in 2 until 38) { val t = k / 40.0; val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
            if (x < 3 || y < 3 || x > w - 4 || y > h - 4) continue; n++
            var bestStep = 0.0
            for (o in -3..3) { val ox = x + nx * o * sgn; val oy = y + ny * o * sgn
                val st = px(ox + nx * sgn * 3, oy + ny * sgn * 3) - px(ox - nx * sgn * 3, oy - ny * sgn * 3)
                if (Math.abs(st) > Math.abs(bestStep)) bestStep = st }
            if (Math.abs(bestStep) >= 12) hit++ }
        if (n == 0) "B" else "%.2f".format(hit.toDouble() / n)
    }
    fun areaShare(q: List<P>) = RealBench.quadIou(q, listOf(P(0.0, 0.0), P(w, 0.0), P(w, h), P(0.0, h)), w.toInt(), h.toInt())
    if (System.getProperty("diag.all") != null) scored.sortedByDescending { it.second }.forEach { log("   cand err %.2f score %.3f area %.3f".format(it.first, it.second, areaShare(it.third))) }
    val winC = scored.maxByOrNull { it.second }
    if (winC != null && oracle0(scored) != null) {
        val o = oracle0(scored)!!
        log("  win  area %.2f sides %s | oracle area %.2f sides %s".format(areaShare(winC.third), sides(winC.third), areaShare(o.third), sides(o.third)))
    }
    g.release()
    val oracle = scored.minByOrNull { it.first }
    val truthArea = RealBench.quadIou(truth, listOf(P(0.0, 0.0), P(w, 0.0), P(w, h), P(0.0, h)), w.toInt(), h.toInt())
    val rank = oracle?.let { o -> scored.count { it.second > o.second } + 1 } ?: 0
    // F415: per-corner error of the final outline (TL TR BR BL, % of the diagonal, and the signed shift along x and y in px).
    det.corners?.let { c ->
        val d = Math.hypot(w, h)
        log("  corners " + (0 until 4).joinToString(" ") { i -> "%s %.2f%% (%+.0f,%+.0f)".format(listOf("TL", "TR", "BR", "BL")[i],
            Math.hypot(c[i].x - truth[i].x, c[i].y - truth[i].y) / d * 100, c[i].x - truth[i].x, c[i].y - truth[i].y) })
    }
    log("DIAG %s | truthArea %.2f | win conf %.3f | n %d | oracle err %s score %.3f rank %d | win err %s".format(row.id, truthArea, bestScore, scored.size,
        oracle?.let { "%.2f".format(it.first) } ?: "-", oracle?.second ?: 0f, rank,
        if (det.corners != null) "%.2f".format(RealBench.cornerErrorPct(truth, det.corners, w.toInt(), h.toInt())) else "-"))
    return CandidateCheck(scored.size, oracle?.first ?: Double.NaN, rank)
}

/** `dataset selftest`: the guard refuses what it must and accepts a good manifest. */
object DatasetSelfTest {
    private fun check(ok: Boolean, what: String) { if (!ok) throw AssertionError("selftest failed: $what") else println("ok: $what") }
    private const val HEAD = "id,source,licence,consent_permission,device,capture_condition,category,ground_truth_polygon,split,group,training_allowed,file,sha256\n"
    private fun row(id: String, poly: String = "0.1 0.1;0.9 0.1;0.9 0.9;0.1 0.9", split: String = "val", group: String = id, train: String = "no", sha: String = id + "sha") =
        "$id,src,\"CC BY-NC 4.0; x\",owner,phone,\"S1 near, straight on\",receipts,$poly,$split,$group,$train,f/$id.jpg,$sha\n"

    fun run() {
        val good = DatasetManifest.check(HEAD + row("a") + row("b", split = "test") + row("c", poly = "NOPAGE", split = "train", train = "yes") +
            row("d", split = "owner-test", train = "yes"))
        check(good.problems.isEmpty() && good.rows.size == 4, "a good manifest passes (quoted commas, NOPAGE, all splits)")
        check(good.rows[0].condition == "S1 near, straight on" && good.rows[0].polygon!![2].let { it.x == 0.9 && it.y == 0.9 }, "quoted fields and polygons are read")
        check(DatasetManifest.check(HEAD + row("a", poly = "")).problems.any { "polygon" in it }, "an image with no polygon is refused")
        check(DatasetManifest.check(HEAD + row("a", split = "")).problems.any { "split" in it }, "an image with no split is refused")
        check(DatasetManifest.check(HEAD + row("a", poly = "0.1 0.1;0.9 0.1;0.9 0.9")).problems.any { "4 corners" in it }, "a polygon with 3 corners is refused")
        check(DatasetManifest.check(HEAD + row("a", group = "g") + row("b", group = "g", split = "test")).problems.any { "spans splits" in it }, "one sheet in val and test is refused")
        check(DatasetManifest.check(HEAD + row("a", split = "train", train = "no")).problems.any { "does not allow training" in it }, "a no-training image in train is refused")
        check(DatasetManifest.check(HEAD + row("a") + row("b", sha = "asha")).problems.any { "more than once" in it }, "the same image twice is refused")
        check(DatasetManifest.check("id,source\nx,y\n").problems.any { "lacks columns" in it }, "a manifest without the required columns is refused")
        val dir = File(System.getProperty("java.io.tmpdir"), "scanpro-dataset-selftest").apply { deleteRecursively(); mkdirs() }
        try {
            val test = File(dir, "renamed_copy.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val ok = File(dir, "mine.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val m = DatasetManifest.check(HEAD + row("t", split = "test", sha = DatasetManifest.sha256(test)) +
                row("o", split = "train", train = "yes", sha = DatasetManifest.sha256(ok)))
            check(m.problems.isEmpty(), "manifest with a test and a train image passes")
            val leaks = DatasetManifest.trainingLeaks(m.rows, dir)
            check(leaks.size == 1 && "held-out test image t" in leaks[0], "a test image in the training folder is caught, even renamed")
            val own = DatasetManifest.check(HEAD + row("w", split = "owner-test", train = "yes", sha = DatasetManifest.sha256(test)))
            check(DatasetManifest.trainingLeaks(own.rows, dir).any { "held-out owner test image w" in it }, "an owner-test image in the training folder is caught, though training is allowed")
            test.delete()
            check(DatasetManifest.trainingLeaks(m.rows, dir).isEmpty(), "a training folder with only train images passes")
        } finally { dir.deleteRecursively() }
        println("dataset selftest: PASS")
    }
}
