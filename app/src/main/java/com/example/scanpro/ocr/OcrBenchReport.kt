package com.example.scanpro.ocr

import com.example.scanpro.model.OcrScript
import java.io.File
import java.util.Locale
import kotlin.math.ceil

/** Scripts in the OCR benchmark (R168). [appScript] is the ML Kit recogniser the app uses; null means no engine yet. */
enum class OcrBenchScript(val code: String, val appScript: OcrScript?, val spaced: Boolean = true) {
    LATIN("latin", OcrScript.LATIN),
    DEVANAGARI("devanagari", OcrScript.DEVANAGARI),
    CHINESE("chinese", OcrScript.CHINESE, spaced = false),
    JAPANESE("japanese", OcrScript.JAPANESE, spaced = false),
    KOREAN("korean", OcrScript.KOREAN),
    TAMIL("tamil", null),
    TELUGU("telugu", null),
    KANNADA("kannada", null),
    MALAYALAM("malayalam", null),
    BENGALI("bengali", null);

    companion object {
        fun fromCode(code: String): OcrBenchScript? = entries.firstOrNull { it.code == code }
    }
}

/** Page conditions. [CLEAN] is the rendered page; the others are degraded copies of it. */
object OcrBenchCondition {
    const val CLEAN = "clean"
    const val BLUR = "blur"
    const val PERSPECTIVE = "perspective"
    const val LOW_LIGHT = "lowlight"
    const val JPEG = "jpeg"
    val DEGRADED = listOf(BLUR, PERSPECTIVE, LOW_LIGHT, JPEG)
}

/**
 * One recognition in a run. [kind] is `warm` (model loaded; these rows give accuracy and the warm latency), `cold`
 * (the first recognition on a new recogniser; latency only) or `prepare` (model check or download; latency only).
 * [truth] and [output] are the drawn and recognised text; [truthLines] the drawn lines in reading order.
 */
data class OcrBenchCase(
    val id: String,
    val script: OcrBenchScript,
    val condition: String,
    val layout: String,
    val kind: String,
    val millis: Double?,
    val truth: String,
    val output: String?,
    val error: String? = null
) {
    val truthLines: List<String> get() = truth.split('\n').filter { it.isNotBlank() }
}

data class OcrScriptSummary(
    val script: OcrBenchScript,
    val pages: Int,
    val cleanCer: Double?,
    val degradedCer: Double?,
    val cerByCondition: Map<String, Double>,
    val wer: Double?,
    val readingOrder: Double?,
    val warmP50: Double?,
    val warmP95: Double?,
    val coldMs: Double?,
    val prepareMs: Double?,
    val errors: Int,
    val tier: OcrTier?
)

/**
 * Turns a run into per-script numbers, and reads and writes runs as files so a run pulled off the phone can be
 * rescored on a computer (`OcrSavedOutputScoringTest`). Layout of a run folder: `cases.tsv` (one row per recognition:
 * id, script, condition, layout, kind, ms, error) plus `<id>.truth.txt` and, for recognitions that returned,
 * `<id>.<kind>.ocr.txt`.
 */
object OcrBenchReport {

    fun summarise(cases: List<OcrBenchCase>): List<OcrScriptSummary> =
        cases.groupBy { it.script }.toSortedMap().map { (script, rows) -> summariseScript(script, rows) }

    private fun summariseScript(script: OcrBenchScript, rows: List<OcrBenchCase>): OcrScriptSummary {
        val warm = rows.filter { it.kind == KIND_WARM }
        val scored = warm.filter { it.output != null && it.error == null }
        val cer = scored.associateWith { OcrScoring.cer(it.truth, it.output!!, script.spaced) }
        val byCondition = cer.entries.groupBy({ it.key.condition }, { it.value }).mapValues { it.value.average() }
        val clean = cer.filterKeys { it.condition == OcrBenchCondition.CLEAN }.values
        val degraded = cer.filterKeys { it.condition in OcrBenchCondition.DEGRADED }.values
        val wers = scored.mapNotNull { OcrScoring.wer(it.truth, it.output!!, script.spaced) }
        val orders = scored.mapNotNull { OcrScoring.readingOrder(it.truthLines, it.output!!, script.spaced) }
        val warmMs = warm.mapNotNull { it.millis }.sorted()
        val cleanCer = clean.takeIf { it.isNotEmpty() }?.average()
        // A tier needs every degraded condition measured, not just some.
        val allDegraded = OcrBenchCondition.DEGRADED.all { it in byCondition }
        val degradedCer = if (allDegraded) degraded.average() else null
        val hasEngine = script.appScript != null
        return OcrScriptSummary(
            script = script,
            pages = warm.size,
            cleanCer = cleanCer,
            degradedCer = degradedCer,
            cerByCondition = byCondition,
            wer = wers.takeIf { it.isNotEmpty() }?.average(),
            readingOrder = orders.takeIf { it.isNotEmpty() }?.average(),
            warmP50 = percentile(warmMs, 50.0),
            warmP95 = percentile(warmMs, 95.0),
            coldMs = percentile(rows.filter { it.kind == KIND_COLD }.mapNotNull { it.millis }.sorted(), 50.0),
            prepareMs = percentile(rows.filter { it.kind == KIND_PREPARE }.mapNotNull { it.millis }.sorted(), 50.0),
            errors = rows.count { it.error != null },
            tier = OcrTierRules.classify(cleanCer, degradedCer, hasEngine)
        )
    }

    /** Nearest-rank percentile of an ascending list; null when empty. */
    fun percentile(sorted: List<Double>, p: Double): Double? {
        if (sorted.isEmpty()) return null
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    /** The table for the benchmark doc. [header] names the device, build and date; it is required, not optional. */
    fun markdown(summaries: List<OcrScriptSummary>, header: String): String = buildString {
        appendLine(header)
        appendLine()
        appendLine("| Script | Pages | CER clean % | CER degraded % | blur | perspective | low light | JPEG | WER % | Reading order | Warm p50 / p95 ms | Cold ms | Prepare ms | Errors | Tier |")
        appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
        summaries.forEach { s ->
            val c = s.cerByCondition
            val cells = listOf(
                s.script.code, s.pages.toString(), pct(s.cleanCer), pct(s.degradedCer),
                pct(c[OcrBenchCondition.BLUR]), pct(c[OcrBenchCondition.PERSPECTIVE]), pct(c[OcrBenchCondition.LOW_LIGHT]),
                pct(c[OcrBenchCondition.JPEG]), pct(s.wer), s.readingOrder?.let { fmt(it, 2) } ?: "–",
                "${ms(s.warmP50)} / ${ms(s.warmP95)}", ms(s.coldMs), ms(s.prepareMs), s.errors.toString(),
                when {
                    s.script.appScript == null -> "unsupported (no engine)"
                    s.tier == null -> "not measured"
                    else -> s.tier.name.lowercase(Locale.ROOT).replace('_', ' ')
                }
            )
            appendLine(cells.joinToString(" | ", "| ", " |"))
        }
    }

    private fun pct(v: Double?) = v?.let { fmt(it * 100, 1) } ?: "–"
    private fun ms(v: Double?) = v?.let { fmt(it, 0) } ?: "–"
    private fun fmt(v: Double, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", v)

    // ---- files ----

    fun write(dir: File, cases: List<OcrBenchCase>) {
        dir.mkdirs()
        File(dir, CASES).bufferedWriter().use { w ->
            w.appendLine(COLUMNS.joinToString("\t"))
            cases.forEach { c ->
                File(dir, "${c.id}.truth.txt").writeText(c.truth)
                c.output?.let { File(dir, "${c.id}.${c.kind}.ocr.txt").writeText(it) }
                w.appendLine(listOf(c.id, c.script.code, c.condition, c.layout, c.kind, c.millis?.let { fmt(it, 1) } ?: "", clean(c.error)).joinToString("\t"))
            }
        }
    }

    fun read(dir: File): List<OcrBenchCase> {
        val lines = File(dir, CASES).readLines().filter { it.isNotBlank() }
        require(lines.firstOrNull()?.split('\t') == COLUMNS) { "${dir.name}/$CASES: unexpected header" }
        return lines.drop(1).map { line ->
            val f = line.split('\t').let { it + List(COLUMNS.size - it.size) { "" } }
            val script = requireNotNull(OcrBenchScript.fromCode(f[1])) { "unknown script ${f[1]}" }
            val output = File(dir, "${f[0]}.${f[4]}.ocr.txt").takeIf { it.isFile }?.readText()
            OcrBenchCase(f[0], script, f[2], f[3], f[4], f[5].toDoubleOrNull(), File(dir, "${f[0]}.truth.txt").readText(), output, f[6].ifEmpty { null })
        }
    }

    private fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ').take(200)

    const val KIND_WARM = "warm"
    const val KIND_COLD = "cold"
    const val KIND_PREPARE = "prepare"
    const val CASES = "cases.tsv"
    private val COLUMNS = listOf("id", "script", "condition", "layout", "kind", "ms", "error")
}
