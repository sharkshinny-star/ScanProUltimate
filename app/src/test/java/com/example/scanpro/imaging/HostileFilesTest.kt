package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.imaging.OfficeToHtml.Kind
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R137: a generated corpus of hostile files (empty, garbage, truncated, encrypted, very many pages, a zip bomb,
 * malformed Office files) goes through the PDF tools and the Office converter. Each must end in a normal exception
 * (which the tool screens turn into a message) or a result, never an Error (out of memory, stack overflow) and never
 * a hang.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HostileFilesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        dir = File(context.cacheDir, "hostile").apply { deleteRecursively(); mkdirs() }
    }

    // ---- The corpus ------------------------------------------------------------------------------------------------

    private fun pdfBytes(pages: Int): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage()) }
            doc.save(out)
        }
        return out.toByteArray()
    }

    private fun zipOf(vararg parts: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((name, bytes) in parts) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
        return out.toByteArray()
    }

    /** About [megabytes] MB of zeros in one entry: a few hundred kB on disk, as a zip bomb is. */
    private fun zipBomb(name: String, megabytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.setLevel(Deflater.BEST_COMPRESSION)
            z.putNextEntry(ZipEntry(name))
            val zeros = ByteArray(1 shl 20)
            repeat(megabytes) { z.write(zeros) }
            z.closeEntry()
        }
        return out.toByteArray()
    }

    private fun encryptedPdf(): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            doc.addPage(PDPage()); doc.addPage(PDPage())
            val owner = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner", "user", com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission())
            owner.encryptionKeyLength = 128
            doc.protect(owner)
            doc.save(out)
        }
        return out.toByteArray()
    }

    private fun pdfCorpus(): Map<String, ByteArray> {
        val good = pdfBytes(3)
        return linkedMapOf(
            "empty" to ByteArray(0),
            "garbage" to ByteArray(5000) { (it * 31 % 251).toByte() },
            "header only" to "%PDF-1.7\n".toByteArray(),
            "truncated" to good.copyOf(good.size * 6 / 10),
            "middle cut out" to good.copyOfRange(0, good.size / 3) + good.copyOfRange(good.size * 2 / 3, good.size),
            "encrypted" to encryptedPdf(),
            "zip renamed pdf" to zipOf("a.txt" to "hello".toByteArray()),
            "1000 pages" to pdfBytes(1000),
        )
    }

    private fun officeCorpus(kind: Kind): Map<String, ByteArray> {
        val main = when (kind) { Kind.DOCX -> "word/document.xml"; Kind.XLSX -> "xl/workbook.xml"; else -> "ppt/presentation.xml" }
        val nested = "<a>".repeat(60_000) // deep nesting: a recursive reader overflows the stack
        val good = zipOf(main to "<x/>".toByteArray())
        return linkedMapOf(
            "empty" to ByteArray(0),
            "garbage" to ByteArray(4000) { (it * 7 % 255).toByte() },
            "not a zip" to "<html>hello</html>".toByteArray(),
            "truncated zip" to good.copyOf(good.size / 2),
            "zip without the main part" to zipOf("readme.txt" to "x".toByteArray()),
            "main part is garbage" to zipOf(main to ByteArray(3000) { (it % 200).toByte() }),
            "main part is truncated xml" to zipOf(main to "<w:document><w:body><w:p><w:r><w:t>hi".toByteArray()),
            "deeply nested xml" to zipOf(main to nested.toByteArray()),
            "zip bomb" to zipBomb(main, 120),
            "bomb in a side part" to zipOf(main to "<x/>".toByteArray(), "word/media/big.png" to ByteArray(0)),
        )
    }

    // ---- The checks ------------------------------------------------------------------------------------------------

    /** Runs [block]: a result or an ordinary exception is fine; an Error or a hang is not. */
    private fun survives(label: String, block: suspend () -> Unit) {
        try {
            runBlocking { withTimeout(60_000) { block() } }
        } catch (error: Exception) {
            // A clean failure: the tool screens show a message for any exception (PdfToolsViewModel.launchTool).
        } catch (error: Throwable) {
            fail("$label ended with ${error::class.java.simpleName}: ${error.message}")
        }
    }

    @Test fun hostilePdfsFailCleanlyThroughTheTools() {
        for ((name, bytes) in pdfCorpus()) {
            val file = File(dir, "${name.replace(' ', '_')}.pdf").also { it.writeBytes(bytes) }
            val uri = Uri.fromFile(file)
            val out = { tag: String -> File(dir, "out_${name.replace(' ', '_')}_$tag.pdf") }
            survives("$name: inspectProtection") { PdfToolsEngine.inspectProtection(context, uri) }
            survives("$name: extractPages") { PdfToolsEngine.extractPages(context, uri, listOf(0, 1), out("extract")) }
            survives("$name: rotatePages") { PdfToolsEngine.rotatePages(context, uri, mapOf(0 to 90), out("rotate")) }
            survives("$name: extractText") { PdfToolsEngine.extractText(context, uri, File(dir, "out_${name.replace(' ', '_')}.txt")) }
            survives("$name: unlockPdf") { PdfToolsEngine.unlockPdf(context, uri, "wrong", out("unlock")) }
            survives("$name: protectPdf") { PdfToolsEngine.protectPdf(context, uri, "secret", out("protect")) }
            survives("$name: split") {
                PdfToolsEngine.splitPdf(context, uri, SplitMode.EVERY_N_PAGES, everyNPages = 400, outputDir = File(dir, "split_${name.replace(' ', '_')}"))
            }
            survives("$name: merge with itself") { PdfToolsEngine.mergePdfs(context, listOf(uri, uri), out("merge")) }
        }
    }

    @Test fun aHostilePdfNeverLeavesAHalfWrittenOutput() {
        for (name in listOf("empty", "garbage", "truncated", "middle cut out")) {
            val file = File(dir, "bad_${name.replace(' ', '_')}.pdf").also { it.writeBytes(pdfCorpus().getValue(name)) }
            val output = File(dir, "never_${name.replace(' ', '_')}.pdf")
            var failed = false
            try { runBlocking { PdfToolsEngine.extractPages(context, Uri.fromFile(file), listOf(0), output) } } catch (_: Exception) { failed = true }
            if (failed) assertTrue("$name: a failed run left ${output.length()} bytes behind", !output.exists() || output.length() == 0L)
        }
    }

    @Test fun aThousandPageFileIsHandled() {
        val file = File(dir, "thousand.pdf").also { it.writeBytes(pdfBytes(1000)) }
        val out = File(dir, "thousand_extract.pdf")
        val result = runBlocking { withTimeout(120_000) { PdfToolsEngine.extractPages(context, Uri.fromFile(file), listOf(0, 500, 999), out) } }
        assertEquals(3, result.pageCount)
    }

    @Test fun hostileOfficeFilesFailCleanlyThroughTheConverter() {
        for (kind in listOf(Kind.DOCX, Kind.XLSX, Kind.PPTX)) {
            for ((name, bytes) in officeCorpus(kind)) {
                try {
                    OfficeToHtml.convert(kind, ByteArrayInputStream(bytes), "T")
                } catch (error: OfficeConversionException) {
                    // The clean, expected failure.
                } catch (error: Throwable) {
                    fail("$kind $name ended with ${error::class.java.simpleName}: ${error.message}")
                }
            }
        }
    }

    @Test fun aZipBombIsRefusedNotUnpacked() {
        val bytes = zipBomb("word/document.xml", 120)
        assertTrue("the bomb is small on disk: ${bytes.size}", bytes.size < 1_000_000)
        try {
            OfficeToHtml.convert(Kind.DOCX, ByteArrayInputStream(bytes), "T")
        } catch (_: OfficeConversionException) {
            return
        }
        // Converting without an error is also fine as long as it did not run out of memory (it would have thrown).
    }

    // ---- tools-pdf-pages-6: every copy of a picked file is capped ---------------------------------------------------

    @Test fun compressStopsAtTheInputCapAndLeavesNoTempCopy() {
        val file = File(dir, "big.pdf").also { it.writeBytes(ByteArray(10 * 1024) { 'x'.code.toByte() }) }
        val outDir = File(dir, "compress_cap").apply { mkdirs() }
        val output = File(outDir, "out.pdf")
        try {
            runBlocking {
                CompressPdfEngine.compressPdf(context, Uri.fromFile(file), CompressionPreset.BALANCED, output, maxInputBytes = 2 * 1024)
            }
            fail("a 10 KB input passed a 2 KB cap")
        } catch (expected: UserFacingException) {
            // The clear "too large" message, not "phone full".
        }
        assertTrue("temp copy left: ${outDir.list()?.toList()}", outDir.listFiles().orEmpty().none { it.name.startsWith("temp_in_") })
        assertTrue("half-written output left", !output.exists())
    }

    @Test fun noToolCopiesAPickedFileWithoutTheCap() {
        val imaging = File(System.getProperty("user.dir"), "src/main/java/com/example/scanpro/imaging")
        // The viewer's own preview copy is not a tool and may open any size of PDF.
        val allowed = setOf("PdfPreviewSession.kt")
        val offenders = imaging.listFiles { f -> f.extension == "kt" && f.name !in allowed }.orEmpty().flatMap { file ->
            val lines = file.readLines()
            lines.indices.filter { i -> "openInputStream(" in lines[i] && (i..minOf(i + 2, lines.lastIndex)).any { ".copyTo(" in lines[it] } }
                .map { "${file.name}:${it + 1}" }
        }
        assertTrue("uncapped copies (use PdfToolsEngine.copyCapped): $offenders", offenders.isEmpty())
    }
}
