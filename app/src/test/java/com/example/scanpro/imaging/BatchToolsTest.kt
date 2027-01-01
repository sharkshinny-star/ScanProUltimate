package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F298: Batch processing runs a chain on several PDFs, skips and reports a bad one, cleans up, and keeps no password. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BatchToolsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var inputs: File
    private lateinit var out: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        com.example.scanpro.core.text.AppStrings.init(context)
        inputs = File(context.filesDir, "batch_inputs").apply { deleteRecursively(); mkdirs() }
        out = File(context.filesDir, "batch_out").apply { deleteRecursively(); mkdirs() }
        BatchTools.workRoot(context).deleteRecursively()
    }

    private fun pdf(name: String, pages: Int = 2): Uri {
        val file = File(inputs, "$name.pdf")
        PDDocument().use { doc ->
            repeat(pages) { i ->
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body of $name page ${i + 1}"); cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun nameOf(uri: Uri) = File(uri.path!!).nameWithoutExtension

    private fun text(file: File, password: String = ""): String = PDDocument.load(file, password).use { PDFTextStripper().getText(it) }

    private fun allFiles(dir: File): Set<String> = dir.walkTopDown().filter { it.isFile }.map { it.absolutePath }.toSet()

    @Test fun threeFilesGetWatermarkAndPageNumbersThenCompress() = runBlocking {
        val files = listOf(pdf("alpha"), pdf("beta"), pdf("gamma"))
        val chain = listOf(BatchStep.Watermark("DRAFT"), BatchStep.PageNumbers(), BatchStep.Compress(CompressionPreset.BALANCED))
        val progress = ArrayList<String>()
        val outcome = BatchTools.run(context, files, chain, null, out, ::nameOf) { file, total, stepIndex, step -> progress += "$file/$total/$stepIndex/${step.type}" }

        assertEquals(3, outcome.outputs.size)
        assertTrue(outcome.skipped.isEmpty())
        assertEquals(listOf("alpha processed.pdf", "beta processed.pdf", "gamma processed.pdf"), outcome.outputs.map { it.name })
        outcome.outputs.forEach { output ->
            val words = text(output)
            assertTrue("watermark in ${output.name}: $words", words.contains("DRAFT"))
            assertTrue("page numbers in ${output.name}: $words", words.contains("Page 1 of 2") && words.contains("Page 2 of 2"))
        }
        assertEquals(9, progress.size)
        assertEquals("2/3/2/compress", progress[5])
        // Several results come as one zip with every file in it.
        val zip = PdfToolsEngine.bundleOutputs(context, outcome.outputs, "Batch test")
        ZipFile(zip).use { assertEquals(3, it.size()) }
        assertFalse("work files left", BatchTools.workRoot(context).listFiles().orEmpty().isNotEmpty())
    }

    @Test fun damagedFileIsSkippedAndReportedWhileTheOthersFinish() = runBlocking {
        val broken = File(inputs, "broken.pdf").apply { writeText("%PDF-1.4\nthis is not really a PDF at all\n") }
        val files = listOf(pdf("first"), Uri.fromFile(broken), pdf("last"))
        val outcome = BatchTools.run(context, files, listOf(BatchStep.PageNumbers(), BatchStep.Rotate(90)), null, out, ::nameOf)

        assertEquals(listOf("first processed.pdf", "last processed.pdf"), outcome.outputs.map { it.name })
        assertEquals(1, outcome.skipped.size)
        val skip = outcome.skipped.single()
        assertEquals("broken", skip.fileName)
        assertTrue("a reason is given", skip.reason.isNotBlank())
        assertEquals(3, outcome.total)
        // Rotate turned every page of the files that went through.
        PDDocument.load(outcome.outputs.first()).use { doc -> assertTrue(doc.pages.all { it.rotation == 90 }) }
        assertFalse(BatchTools.workRoot(context).listFiles().orEmpty().isNotEmpty())
    }

    @Test fun cancellingLeavesNoTemporaryFilesOrHalfFinishedOutputs() {
        val files = listOf(pdf("one", 3), pdf("two", 3), pdf("three", 3))
        val before = allFiles(context.cacheDir)
        val scope = CoroutineScope(Dispatchers.Default)
        lateinit var job: Job
        var cancelledAt: String? = null
        job = scope.launch {
            BatchTools.run(context, files, listOf(BatchStep.Watermark("DRAFT"), BatchStep.PageNumbers(), BatchStep.Compress()), null, out, ::nameOf) { file, _, stepIndex, _ ->
                if (file == 2 && stepIndex == 1) { cancelledAt = "$file/$stepIndex"; job.cancel() }
            }
        }
        runBlocking { job.join() }
        assertEquals("2/1", cancelledAt)
        assertTrue(job.isCancelled)
        assertTrue("outputs left: ${out.list()?.toList()}", out.listFiles().orEmpty().isEmpty())
        assertTrue("work files left", BatchTools.workRoot(context).listFiles().orEmpty().isEmpty())
        assertEquals("new files in the cache", emptySet<String>(), allFiles(context.cacheDir) - before)
    }

    // C07: a full phone stops the run, but the files already finished are kept and the rest is listed as not done.
    @Test fun aFullPhoneKeepsTheFinishedFilesAndListsTheRest() = runBlocking {
        val files = listOf(pdf("one"), pdf("two"), pdf("three"), pdf("four"))
        val outcome = BatchTools.run(context, files, listOf(BatchStep.PageNumbers()), null, out, ::nameOf) { file, _, _, _ ->
            if (file == 3) throw java.io.IOException("write failed: ENOSPC (No space left on device)")
        }
        assertEquals("the two finished files stay", 2, outcome.outputs.size)
        assertTrue(outcome.outputs.all { it.exists() })
        assertEquals(listOf("three", "four"), outcome.skipped.map { it.fileName })
        assertEquals(context.getString(com.example.scanpro.R.string.tools_batch_skip_full), outcome.skipped.first().reason)
        assertTrue("work files left", BatchTools.workRoot(context).listFiles().orEmpty().isEmpty())
    }

    // C07 / T42b: Cancel (a soft stop) keeps the files already finished and starts nothing more.
    @Test fun aStopRequestKeepsTheFinishedFilesAndStartsNoMore() = runBlocking {
        val files = listOf(pdf("one"), pdf("two"), pdf("three"), pdf("four"))
        var stop = false
        val outcome = BatchTools.run(
            context, files, listOf(BatchStep.PageNumbers(), BatchStep.Watermark("DRAFT")), null, out, ::nameOf,
            onProgress = { file, _, stepIndex, _ -> if (file == 3 && stepIndex == 0) stop = true },
            shouldStop = { stop }
        )
        assertTrue(outcome.stopped)
        assertEquals("the two finished files stay", 2, outcome.outputs.size)
        assertTrue(outcome.outputs.all { it.exists() })
        assertTrue("the file in hand is dropped, not half kept", out.listFiles().orEmpty().size == 2)
        assertTrue("a stop is not a failure", outcome.skipped.isEmpty())
        assertTrue("work files left", BatchTools.workRoot(context).listFiles().orEmpty().isEmpty())
    }

    @Test fun protectStepLocksTheOutputWithThePassword() = runBlocking {
        val outcome = BatchTools.run(context, listOf(pdf("secret")), listOf(BatchStep.Protect, BatchStep.PageNumbers()), "correct horse", out, ::nameOf)
        val locked = outcome.outputs.single()
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(locked))
        // Protect ran last: the numbers are there, under the password.
        assertTrue(text(locked, "correct horse").contains("Page 1 of 2"))
    }

    @Test fun passwordProtectedInputIsSkippedWithANote() = runBlocking {
        val locked = File(inputs, "locked.pdf")
        PdfSecurity.protect(File(pdf("plain").path!!), locked, "open sesame")
        val outcome = BatchTools.run(context, listOf(Uri.fromFile(locked), pdf("open")), listOf(BatchStep.Flatten), null, out, ::nameOf)
        assertEquals(listOf("open processed.pdf"), outcome.outputs.map { it.name })
        val skip = outcome.skipped.single()
        assertEquals("locked", skip.fileName)
        assertNull("stopped before any step", skip.step)
        assertTrue(skip.reason, skip.reason.contains("password"))
    }

    @Test fun savedChainsRoundTripWithoutPasswords() {
        val chain = BatchChain("Send out", listOf(BatchStep.Compress(CompressionPreset.MAXIMUM), BatchStep.Protect, BatchStep.Watermark("COPY"), BatchStep.Rotate(180), BatchStep.PageNumbers(PageNumberFormat.DASH, PageNumberPosition.TOP_RIGHT)))
        val json = BatchChain.listToJson(listOf(chain))
        assertFalse(json.contains("password", ignoreCase = true))
        val back = BatchChain.listFromJson(json).single()
        assertEquals("Send out", back.name)
        // Protect always ends the chain.
        assertEquals(
            listOf(BatchStep.Compress(CompressionPreset.MAXIMUM), BatchStep.Watermark("COPY"), BatchStep.Rotate(180), BatchStep.PageNumbers(PageNumberFormat.DASH, PageNumberPosition.TOP_RIGHT), BatchStep.Protect),
            back.steps
        )

        val store = BatchChainStore(context)
        store.load().forEach { store.delete(it.name) }
        assertTrue(store.save(chain))
        assertEquals(back, store.load().single())
        val prefsText = context.getSharedPreferences("batch_chains", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse(prefsText.contains("password", ignoreCase = true))
        // Up to ten chains; a new name beyond that is refused, saving over an existing name still works.
        repeat(9) { assertTrue(store.save(BatchChain("Chain $it", listOf(BatchStep.Greyscale)))) }
        assertFalse(store.save(BatchChain("Eleventh", listOf(BatchStep.Flatten))))
        assertTrue(store.save(BatchChain("Send out", listOf(BatchStep.Flatten))))
        assertEquals(BatchChainStore.MAX_CHAINS, store.load().size)
    }

    /** F964: one of several files being too big is a line in the list at the end, not a pop-up over the others. */
    @Test fun aFileThatIsTooBigIsListedWithoutAPopUp() = runBlocking {
        val big = File(inputs, "big.pdf")
        java.io.RandomAccessFile(big, "rw").use { it.setLength(PdfToolsEngine.MAX_TOOL_INPUT_BYTES + 1) }
        com.example.scanpro.core.util.FileLimits.clear()
        val outcome = BatchTools.run(context, listOf(pdf("one"), Uri.fromFile(big), pdf("two")), listOf(BatchStep.PageNumbers()), null, out, ::nameOf) { _, _, _, _ -> }
        assertEquals(2, outcome.outputs.size)
        assertEquals(listOf("big"), outcome.skipped.map { it.fileName })
        assertEquals(null, com.example.scanpro.core.util.FileLimits.tooBig.value)
    }
}
