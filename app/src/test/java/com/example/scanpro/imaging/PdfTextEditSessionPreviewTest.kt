package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** PLAN-perf-1: Edit PDF's preview, made each 150 ms of typing, must not read the whole source PDF every time. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfTextEditSessionPreviewTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun previewsOfOnePageReadTheSourceOnce() = runBlocking {
        val source = File(context.cacheDir, "preview_in.pdf")
        PDDocument().use { doc ->
            repeat(3) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello world"); cs.endText()
                }
            }
            doc.save(source)
        }
        val session = PdfTextEditSession.open(context, Uri.fromFile(source))
        session.use {
            repeat(5) { typed ->
                val edit = PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Paid".take(typed + 1), bold = false, italic = false, size = 12f, x = 80f, y = 300f, id = 1)
                it.render(context, 0, 400, listOf(edit))
            }
            assertEquals("five previews of page 1 read the source once", 1, it.sourceLoads)

            val other = PdfTextEditor.Edit(1, PdfTextEditor.NEW, "Due", bold = false, italic = false, size = 12f, x = 80f, y = 300f, id = 2)
            it.render(context, 1, 400, listOf(other))
            it.render(context, 1, 400, listOf(other))
            assertEquals("another page is read once more", 2, it.sourceLoads)

            // The kept copy is the page alone, whole, and editable like the source.
            PDDocument.load(it.pageCopy(1)).use { single ->
                assertEquals(1, single.numberOfPages)
                assertEquals(PDRectangle.A4.width, single.getPage(0).mediaBox.width, 0.01f)
                assertTrue(PDFTextStripper().getText(single).contains("Hello world"))
                val outcome = PdfTextEditor.apply(single, listOf(other.copy(page = 0)), ::phoneUnicodeFont, PhoneTextShaper, CarriedFonts(context))
                assertTrue("the edit is placed on the kept copy", outcome.placed.isNotEmpty())
            }
            assertEquals("a kept copy is not read again", 2, it.sourceLoads)

            // The session's own copy is untouched by previews.
            assertTrue(it.spans(0).none { span -> span.text.contains("Paid") })
            assertEquals(3, it.pageCount)
        }
    }
}
