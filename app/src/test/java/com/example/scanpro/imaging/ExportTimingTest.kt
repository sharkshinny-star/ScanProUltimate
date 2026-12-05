package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R167a / F403: timing of the 10-page Balanced PDF export path on fixed fixtures. **Desktop JVM, not a device claim.**
 *
 * Opt-in (it takes about a minute and its numbers are not pass/fail): `SCANPRO_TIMING=1 ./gradlew :app:testDebugUnitTest
 * --tests '*ExportTimingTest*'`. The result goes to `app/build/reports/timing/export-timing.txt`.
 *
 * What is timed is the app's own code for each sample: for each of 10 pages, [ImageProcessor.decodeScaled] at Balanced's
 * 2,800 px, [PdfExporter.onWhite] and [ImageProcessor.saveBitmapJpeg] at Balanced's JPEG quality, then
 * [PdfExporter.embedJpegs] (PDFBox) for all 10. Android's `PdfDocument`, which lays out the pages and the invisible text
 * before that, does not run under Robolectric; a 10-page PDFBox skeleton stands in for its output and is made outside the
 * timed span. So this is the export path minus the PdfDocument layout step, with no text layer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ExportTimingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A fixed 3000 x 4000 page (12 MP): off-white paper with lines of dark word blocks, the same every run (seed). */
    private fun fixturePage(file: File, seed: Int) {
        val bitmap = Bitmap.createBitmap(3000, 4000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(246, 245, 240))
        val ink = Paint().apply { color = Color.rgb(32, 32, 36) }
        val random = Random(seed)
        var y = 220f
        while (y < 3800f) {
            var x = 200f
            while (x < 2750f) {
                val w = 60f + random.nextInt(260)
                canvas.drawRect(x, y, minOf(x + w, 2800f), y + 34f, ink)
                x += w + 40f
            }
            y += 70f + random.nextInt(3) * 10f
        }
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
    }

    private fun skeleton(file: File, pages: Int) {
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle(595f, 842f))) }; doc.save(file) }
    }

    @Test
    fun tenPageBalancedExport() {
        assumeTrue("opt-in timing run: set SCANPRO_TIMING=1", System.getenv("SCANPRO_TIMING") == "1")
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "export-timing").apply { deleteRecursively(); mkdirs() }
        val pages = (0 until 10).map { i -> File(dir, "page_$i.jpg").also { fixturePage(it, 100 + i) } }
        val quality = PdfQuality.BALANCED
        val layout = PdfExporter.layoutPage(PdfPageSize.A4, null, 2100, 2800, pageNumbers = false)

        fun sample(): Double {
            val scratch = File(dir, "scratch").apply { deleteRecursively(); mkdirs() }
            val pdf = File(dir, "out.pdf").also { skeleton(it, pages.size) }
            val t0 = System.nanoTime()
            val placed = pages.mapIndexed { index, page ->
                val bitmap = requireNotNull(ImageProcessor.decodeScaled(page.path, quality.maxImageDimension))
                val flat = PdfExporter.onWhite(bitmap)
                val jpeg = File(scratch, "page_$index.jpg")
                ImageProcessor.saveBitmapJpeg(flat, jpeg, PdfExporter.jpegQualityFor(quality))
                flat.recycle(); if (!bitmap.isRecycled) bitmap.recycle()
                PdfExporter.PageImage(index, jpeg, layout.left, layout.top, layout.width, layout.height, layout.pageHeight)
            }
            PdfExporter.embedJpegs(pdf, placed)
            val ms = (System.nanoTime() - t0) / 1e6
            PDDocument.load(pdf).use { assertEquals(10, it.numberOfPages) }
            lastSize = pdf.length()
            return ms
        }

        val warmUp = 3
        val samples = 30
        repeat(warmUp) { sample() }
        val times = List(samples) { sample() }.sorted()
        fun pct(p: Double) = times[minOf(times.size - 1, (p * times.size).toInt())]
        val report = buildString {
            appendLine("R167a 10-page Balanced export path (desktop JVM, not a device claim)")
            appendLine("machine: ${System.getProperty("os.name")} ${System.getProperty("os.arch")}, ${Runtime.getRuntime().availableProcessors()} cores, JVM ${System.getProperty("java.version")}, Robolectric native graphics, sdk 35")
            appendLine("fixture: 10 fixed 3000x4000 JPEG pages (seeds 100-109); Balanced = ${quality.maxImageDimension} px, JPEG q${PdfExporter.jpegQualityFor(quality)}; no text layer")
            appendLine("timed: decodeScaled + onWhite + saveBitmapJpeg per page, then embedJpegs; not timed: Android PdfDocument layout (does not run on the JVM)")
            appendLine("warm-up $warmUp, samples $samples")
            appendLine("p50 %.0f ms, p95 %.0f ms, min %.0f ms, max %.0f ms; PDF %.2f MB".format(pct(0.50), pct(0.95), times.first(), times.last(), lastSize / 1e6))
        }
        print(report)
        File("build/reports/timing").apply { mkdirs() }.resolve("export-timing.txt").writeText(report)
        dir.deleteRecursively()
    }

    private var lastSize = 0L
}
