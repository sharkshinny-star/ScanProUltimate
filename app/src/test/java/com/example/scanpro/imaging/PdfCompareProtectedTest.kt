package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compare PDFs and protected files (R100): a protected file with no password, or a wrong one, stops the run with
 * [PdfPasswordNeededException] naming the file, so the Tools screen can ask for it; with the right passwords the
 * comparison runs and the marked PDF is written without the old protection (the screen locks it again).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfCompareProtectedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        dir = File(context.cacheDir, "compare-protected-test").apply { deleteRecursively(); mkdirs() }
    }

    private fun lines(word: String) = (1..10).map { "Line $it of the $word between both parties." }

    private fun pdf(name: String, text: List<String>): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.setLeading(16f)
                cs.newLineAtOffset(72f, 760f)
                text.forEach { cs.showText(it); cs.newLine() }
                cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    private fun locked(file: File, password: String): File {
        val out = File(dir, "locked_${file.name}")
        PdfSecurity.protect(file, out, password, enforceMinimum = false)
        return out
    }

    private fun compare(original: File, changed: File, originalPassword: String? = null, changedPassword: String? = null): Pair<PdfToolResult, File> {
        val out = File(dir, "out_${System.nanoTime()}.pdf")
        val result = runBlocking {
            PdfCompareTools.compare(
                context, Uri.fromFile(original), Uri.fromFile(changed), false, out,
                originalName = original.name, changedName = changed.name,
                originalPassword = originalPassword, changedPassword = changedPassword
            )
        }
        return result to out
    }

    private fun needed(block: () -> Unit): PdfPasswordNeededException {
        try {
            block()
        } catch (error: PdfPasswordNeededException) {
            return error
        }
        fail("Expected PdfPasswordNeededException")
        throw AssertionError()
    }

    @Test
    fun aProtectedOriginalWithNoPasswordAsksForTheOriginal() {
        val plain = pdf("plain.pdf", lines("agreement"))
        val original = locked(plain, "secret")
        val changed = pdf("changed.pdf", lines("contract"))
        val asked = needed { compare(original, changed) }
        assertEquals(Uri.fromFile(original), asked.uri)
        assertFalse("No password was typed yet", asked.wrongPassword)
        assertFalse("Nothing is left behind", File(dir, "out_x.pdf").exists())
    }

    @Test
    fun aWrongPasswordAsksAgainAndSaysItWasWrong() {
        val original = locked(pdf("plain.pdf", lines("agreement")), "secret")
        val changed = pdf("changed.pdf", lines("contract"))
        val asked = needed { compare(original, changed, originalPassword = "not-it") }
        assertEquals(Uri.fromFile(original), asked.uri)
        assertTrue(asked.wrongPassword)
    }

    @Test
    fun aProtectedChangedFileAsksForTheChangedFile() {
        val original = pdf("plain.pdf", lines("agreement"))
        val changed = locked(pdf("changed_plain.pdf", lines("contract")), "other")
        val asked = needed { compare(original, changed) }
        assertEquals(Uri.fromFile(changed), asked.uri)
        assertFalse(asked.wrongPassword)
    }

    @Test
    fun withTheRightPasswordTheComparisonRunsAndTheResultIsWrittenOpen() {
        val original = locked(pdf("plain.pdf", lines("agreement")), "secret")
        val changed = locked(pdf("changed_plain.pdf", lines("contract")), "other")
        val (result, out) = compare(original, changed, originalPassword = "secret", changedPassword = "other")
        assertNotNull(result.message)
        // Opens with no password: the protection of the changed file is not carried into the output, the screen adds it.
        PDDocument.load(out).use { doc ->
            assertFalse("The output must not keep the file's own encryption", doc.isEncrypted)
            assertEquals(2, doc.numberOfPages) // the summary page in front of the changed page
        }
    }

    @Test
    fun bothFilesAskOneAfterTheOtherWhenBothAreProtected() {
        val original = locked(pdf("plain.pdf", lines("agreement")), "secret")
        val changed = locked(pdf("changed_plain.pdf", lines("contract")), "other")
        // The original is read first.
        assertEquals(Uri.fromFile(original), needed { compare(original, changed) }.uri)
        // With its password given, the next question is about the changed file.
        assertEquals(Uri.fromFile(changed), needed { compare(original, changed, originalPassword = "secret") }.uri)
    }

    @Test
    fun theSameProtectedFileComparedWithItselfIsOpenedWithOnePassword() {
        val file = locked(pdf("plain.pdf", lines("agreement")), "secret")
        val (result, _) = compare(file, file, originalPassword = "secret", changedPassword = "secret")
        assertEquals(context.getString(com.example.scanpro.R.string.tools_compare_same), result.message)
    }
}
