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

/** F448: Edit PDF text's save must leave the edited PDF at the output path, and no staging file beside it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfTextEditToolSaveTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun saveWritesTheEditedPdfAtTheOutputPath() = runBlocking {
        val source = File(context.cacheDir, "textsave_in.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello world"); cs.endText()
                }
            }
            doc.save(source)
        }
        val folder = File(context.cacheDir, "textsave_out").apply { deleteRecursively(); mkdirs() }
        val out = File(folder, "edited.pdf")
        val added = PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Paid", bold = false, italic = false, size = 12f, x = 80f, y = 300f, id = 1)

        val result = PdfTextEditTool.save(context, Uri.fromFile(source), listOf(added), out)

        assertEquals(out, result.outputFile)
        assertTrue("the edited PDF exists", out.isFile && out.length() > 0)
        assertEquals(out.length(), result.outputSizeBytes)
        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertTrue(PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(doc).contains("Paid"))
        }
        assertEquals("no staging file left", listOf("edited.pdf"), folder.list()!!.sorted())
    }
}
