package com.example.scanpro.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.scanpro.imaging.OcrEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.roundToInt

/**
 * OCR accuracy and latency benchmark on the phone (R168, F410). ML Kit runs only on Android, so this is instrumented.
 *
 * For every script in [OcrBenchCorpus] it draws [PAGES] A4 pages (150 dpi, 13 pt body text) from known lines, plus one
 * two-column page for reading order, and makes degraded copies: blur, perspective, low light with noise, and JPEG at
 * quality 25. Each ML Kit script is then timed in three ways on a new [OcrEngine]: `prepare` (model check, or download
 * on a Play-services build), `cold` (the first recognition on the new recogniser, in a running process) and `warm`
 * (every page once the model is loaded). Scripts without an engine yet (Tamil, Telugu, Kannada, Malayalam, Bengali)
 * still get their pages and truth saved, for T86's Tesseract run.
 *
 * Everything goes to `<external files>/ocr-bench/run-<time>/` (images, `cases.tsv`, truth and output text,
 * `summary.md`) and the summary table to logcat under `OCRBENCH`. Rescore a pulled run on a computer with
 * `OcrSavedOutputScoringTest`. Exact commands: `BUILD_AND_TEST.md`, "OCR benchmark (R168)".
 *
 * Optional argument: `-e ocrBenchScripts latin,korean` limits the run to those scripts.
 * This test measures; it does not judge accuracy, so it fails only when nothing could be recognised at all.
 */
@RunWith(AndroidJUnit4::class)
class OcrAccuracyBenchmarkTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private class Page(val id: String, val script: OcrBenchScript, val condition: String, val layout: String, val file: File, val truth: String)

    @Test
    fun benchmark() {
        val only = InstrumentationRegistry.getArguments().getString("ocrBenchScripts")
            ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val dir = File(requireNotNull(context.getExternalFilesDir(null)), "ocr-bench/run-$stamp").apply { mkdirs() }
        val cases = mutableListOf<OcrBenchCase>()

        OcrBenchCorpus.lines.filterKeys { only == null || it.code in only }.forEach { (script, lines) ->
            val pages = drawPages(script, lines, dir)
            val appScript = script.appScript
            if (appScript == null) {
                pages.forEach { cases += OcrBenchCase(it.id, script, it.condition, it.layout, KIND_FIXTURE, null, it.truth, null) }
                return@forEach
            }
            val engine = OcrEngine(context)
            val prepareStart = SystemClock.elapsedRealtimeNanos()
            val prepareError = runCatching { runBlocking { engine.prepare(appScript) } }.exceptionOrNull()
            cases += OcrBenchCase("${script.code}-prepare", script, OcrBenchCondition.CLEAN, "-", OcrBenchReport.KIND_PREPARE,
                elapsedMs(prepareStart), "", null, prepareError?.let { it.javaClass.simpleName + ": " + it.message })
            if (prepareError != null) return@forEach
            val first = pages.first()
            cases += recognise(engine, first, OcrBenchReport.KIND_COLD)
            pages.forEach { cases += recognise(engine, it, OcrBenchReport.KIND_WARM) }
        }

        OcrBenchReport.write(dir, cases)
        val header = "OCR benchmark run $stamp on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} " +
            "(SDK ${Build.VERSION.SDK_INT}), ${context.packageName}, rendered pages ($PAGES per script, 150 dpi)"
        val table = OcrBenchReport.markdown(OcrBenchReport.summarise(cases), header)
        File(dir, "summary.md").writeText(table)
        table.lines().forEach { Log.i(TAG, it) }
        Log.i(TAG, "Run folder: ${dir.absolutePath}")

        val measured = cases.count { it.kind == OcrBenchReport.KIND_WARM && it.output != null }
        val wanted = OcrBenchCorpus.lines.keys.count { it.appScript != null && (only == null || it.code in only) }
        assertTrue("No page was recognised (models missing or ML Kit unavailable); see ${dir.absolutePath}", wanted == 0 || measured > 0)
    }

    private fun recognise(engine: OcrEngine, page: Page, kind: String): OcrBenchCase {
        val start = SystemClock.elapsedRealtimeNanos()
        val result = runCatching { runBlocking { engine.recognizeDetailed(page.file, requireNotNull(page.script.appScript)) } }
        val ms = elapsedMs(start)
        return OcrBenchCase(page.id, page.script, page.condition, page.layout, kind, ms, page.truth,
            result.getOrNull()?.text, result.exceptionOrNull()?.let { it.javaClass.simpleName + ": " + it.message })
    }

    private fun elapsedMs(startNanos: Long) = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000.0

    // ---- fixtures ----

    private fun drawPages(script: OcrBenchScript, lines: List<String>, dir: File): List<Page> {
        val pages = mutableListOf<Page>()
        val random = Random(SEED + script.ordinal)
        repeat(PAGES) { n ->
            val order = lines.shuffled(random)
            val clean = drawSingleColumn(script, order)
            val truth = order.joinToString("\n")
            fun add(condition: String, bitmap: Bitmap, jpeg: Boolean = false) {
                val id = "${script.code}-p$n-$condition"
                val file = File(dir, "$id.${if (jpeg) "jpg" else "png"}")
                file.outputStream().use { bitmap.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, if (jpeg) JPEG_QUALITY else 100, it) }
                pages += Page(id, script, condition, LAYOUT_SINGLE, file, truth)
            }
            add(OcrBenchCondition.CLEAN, clean)
            blur(clean).also { add(OcrBenchCondition.BLUR, it); it.recycle() }
            perspective(clean).also { add(OcrBenchCondition.PERSPECTIVE, it); it.recycle() }
            lowLight(clean, Random(SEED * 31L + n)).also { add(OcrBenchCondition.LOW_LIGHT, it); it.recycle() }
            add(OcrBenchCondition.JPEG, clean, jpeg = true)
            clean.recycle()
        }
        // Reading order: half the lines in the left column, the rest in the right; a reader takes the left one first.
        val columns = drawTwoColumns(script, lines)
        val id = "${script.code}-columns-${OcrBenchCondition.CLEAN}"
        val file = File(dir, "$id.png")
        file.outputStream().use { columns.compress(Bitmap.CompressFormat.PNG, 100, it) }
        columns.recycle()
        pages += Page(id, script, OcrBenchCondition.CLEAN, LAYOUT_COLUMNS, file, lines.joinToString("\n"))
        return pages
    }

    private fun paint(script: OcrBenchScript) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = TEXT_PX
        typeface = Typeface.DEFAULT
        // Han characters differ between Chinese and Japanese fonts; the locale picks the right system font.
        textLocales = LocaleList.forLanguageTags(LOCALE.getValue(script))
    }

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.3f)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build()

    private fun blankPage(): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        return bitmap to Canvas(bitmap).apply { drawColor(Color.WHITE) }
    }

    private fun drawSingleColumn(script: OcrBenchScript, lines: List<String>): Bitmap {
        val (bitmap, canvas) = blankPage()
        // A blank line between sentences, so each is its own paragraph and never runs into the next.
        val text = lines.joinToString("\n\n")
        canvas.save(); canvas.translate(MARGIN.toFloat(), MARGIN.toFloat())
        layout(text, paint(script), PAGE_W - 2 * MARGIN).draw(canvas)
        canvas.restore()
        return bitmap
    }

    private fun drawTwoColumns(script: OcrBenchScript, lines: List<String>): Bitmap {
        val (bitmap, canvas) = blankPage()
        val gutter = 80
        val columnWidth = (PAGE_W - 2 * MARGIN - gutter) / 2
        val half = (lines.size + 1) / 2
        listOf(lines.take(half), lines.drop(half)).forEachIndexed { column, part ->
            canvas.save()
            canvas.translate((MARGIN + column * (columnWidth + gutter)).toFloat(), MARGIN.toFloat())
            layout(part.joinToString("\n\n"), paint(script), columnWidth).draw(canvas)
            canvas.restore()
        }
        return bitmap
    }

    /** Out-of-focus page: a third of the size and back, about a 1.5 px Gaussian blur at this resolution. */
    private fun blur(src: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(src, src.width / 3, src.height / 3, true)
        return Bitmap.createScaledBitmap(small, src.width, src.height, true).also { small.recycle() }
    }

    /** The page photographed at an angle: corners moved 3-10 % inwards on a grey desk. */
    private fun perspective(src: Bitmap): Bitmap {
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            setPolyToPoly(
                floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0,
                floatArrayOf(0.06f * w, 0.04f * h, 0.94f * w, 0.08f * h, 0.90f * w, 0.96f * h, 0.03f * w, 0.92f * h), 0, 4
            )
        }
        Canvas(out).apply { drawColor(Color.rgb(120, 120, 120)); drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        return out
    }

    /** A dim room: brightness falls from 70 % on the right to 30 % on the left, with sensor noise (sigma 10). */
    private fun lowLight(src: Bitmap, random: Random): Bitmap {
        val w = src.width; val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val gain = 0.30 + 0.40 * x / w
            fun ch(v: Int) = (v * gain + random.nextGaussian() * 10.0).roundToInt().coerceIn(0, 255)
            val p = pixels[i]
            pixels[i] = Color.rgb(ch(Color.red(p)), ch(Color.green(p)), ch(Color.blue(p)))
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        const val TAG = "OCRBENCH"
        const val KIND_FIXTURE = "fixture"
        const val LAYOUT_SINGLE = "single"
        const val LAYOUT_COLUMNS = "columns"
        const val PAGES = 3
        const val SEED = 168L
        const val JPEG_QUALITY = 25
        const val PAGE_W = 1240 // A4 at 150 dpi
        const val PAGE_H = 1754
        const val MARGIN = 110
        const val TEXT_PX = 27f // 13 pt at 150 dpi
        val LOCALE = mapOf(
            OcrBenchScript.LATIN to "en-GB", OcrBenchScript.DEVANAGARI to "hi-IN", OcrBenchScript.CHINESE to "zh-CN",
            OcrBenchScript.JAPANESE to "ja-JP", OcrBenchScript.KOREAN to "ko-KR", OcrBenchScript.TAMIL to "ta-IN",
            OcrBenchScript.TELUGU to "te-IN", OcrBenchScript.KANNADA to "kn-IN", OcrBenchScript.MALAYALAM to "ml-IN",
            OcrBenchScript.BENGALI to "bn-IN"
        )
    }
}
