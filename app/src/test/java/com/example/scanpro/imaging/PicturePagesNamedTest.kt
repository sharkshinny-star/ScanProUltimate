package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F924 and F925: in a PDF that mixes typed and scanned pages, words on a scanned page can be neither found by Redact text
 * nor compared. Both tools say so and name the pages, instead of a result that reads as if every page was covered.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class PicturePagesNamedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        FakePdfRenderer.reset(5)
        dir = File(context.cacheDir, "picture-pages").apply { deleteRecursively(); mkdirs() }
    }

    private enum class Kind { TEXT, SCAN, BLANK, TEXT_AND_PHOTO }

    private fun pdf(name: String, vararg pages: Kind): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            for (kind in pages) {
                val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
                if (kind == Kind.BLANK) continue
                PDPageContentStream(doc, page).use { cs ->
                    if (kind != Kind.TEXT) {
                        val picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
                        cs.drawImage(LosslessFactory.createFromImage(doc, picture), 50f, 50f, 300f, 300f)
                    }
                    if (kind != Kind.SCAN) {
                        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(50f, 700f)
                        cs.showText("The account number 12345 belongs to the first party of this agreement."); cs.endText()
                    }
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun redact(source: Uri) = runBlocking {
        PdfRedactTools.redact(context, source, listOf("12345"), matchCase = false, outputFile = File(dir, "out_${System.nanoTime()}.pdf"))
    }

    @Test
    fun `redact names the scanned pages it could not search`() {
        val source = pdf("mixed.pdf", Kind.TEXT, Kind.SCAN, Kind.BLANK, Kind.TEXT_AND_PHOTO, Kind.SCAN)
        val index = runBlocking { PdfRedactTools.loadIndex(context, source) }
        assertTrue(index.hasText)
        assertEquals("a blank page and a typed page with a photo are not scans", listOf(2, 5), index.unreadPages)

        val message = redact(source).message
        assertTrue(message, message.contains(context.resources.getQuantityString(R.plurals.tools_redact_unread_done, 2, "2, 5")))
    }

    @Test
    fun `redact says nothing more when every page was searched`() {
        val source = pdf("typed.pdf", Kind.TEXT, Kind.BLANK, Kind.TEXT_AND_PHOTO)
        assertEquals(emptyList<Int>(), runBlocking { PdfRedactTools.loadIndex(context, source) }.unreadPages)
        assertFalse(redact(source).message.contains("not searched"))
    }

    @Test
    fun `compare does not call two files the same when scanned pages were left out`() {
        val original = pdf("one.pdf", Kind.TEXT, Kind.SCAN)
        val changed = pdf("two.pdf", Kind.TEXT, Kind.SCAN, Kind.SCAN)
        val out = File(dir, "compared.pdf")
        val message = runBlocking { PdfCompareTools.compare(context, original, changed, false, out, "one", "two") }.message
        assertFalse(message, message.contains(context.getString(R.string.tools_compare_same)))
        assertTrue(message, message.contains(context.getString(R.string.tools_compare_same_read)))
        assertTrue(message, message.contains(context.resources.getQuantityString(R.plurals.tools_compare_unread_pages, 1, "one", "2")))
        assertTrue(message, message.contains(context.resources.getQuantityString(R.plurals.tools_compare_unread_pages, 2, "two", "2, 3")))
        // The summary page in front of the result says it too, for whoever gets only the file.
        val summary = PDDocument.load(out).use { PDFTextStripper().apply { endPage = 1 }.getText(it) }.replace(Regex("\\s+"), " ")
        assertTrue(summary, summary.contains("were not compared"))
    }
}
