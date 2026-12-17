package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Greyscale, Invert, PDF to images, Redact areas and PDF/A draw pages with Android's renderer, which draws no form
 * values or annotations: they draw from [PdfToolsEngine.renderableCopy], a copy with those flattened into the pages.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class RenderableCopyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset()
        dir = File(context.cacheDir, "renderable-copy").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun aFilledFieldAndAHighlightAreDrawnIntoTheCopy() {
        val source = formWithHighlight()

        val copy = PdfToolsEngine.renderableCopy(source)

        assertNotNull(copy)
        PDDocument.load(copy!!).use { doc ->
            assertNull(doc.documentCatalog.acroForm)
            val page = doc.getPage(0)
            assertEquals(listOf("Link"), page.annotations.map { it.subtype })
            assertTrue("page content draws a form XObject", operators(page).contains("Do"))
            assertFalse(PdfToolsEngine.needsFlatten(doc))
        }
        // The source itself is left as it was.
        PDDocument.load(source).use { assertTrue(PdfToolsEngine.needsFlatten(it)) }
        copy.delete()
    }

    @Test
    fun aPlainPdfHasNoCopy() {
        val source = File(dir, "plain.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
            page.annotations = listOf<PDAnnotation>(PDAnnotationLink().apply { rectangle = PDRectangle(10f, 10f, 50f, 20f) })
            doc.save(source)
        }

        assertNull(PdfToolsEngine.renderableCopy(source))
        assertEquals(listOf("plain.pdf"), dir.list()!!.toList())
    }

    @Test
    fun aFilePdfBoxCannotParseHasNoCopyAndDoesNotThrow() {
        val source = File(dir, "broken.pdf").apply { writeText("not a pdf at all") }

        assertNull(PdfToolsEngine.renderableCopy(source))
        assertEquals(listOf("broken.pdf"), dir.list()!!.toList())
    }

    @Test
    fun pdfToImagesStillDrawsAFilePdfBoxCannotParse() {
        // Repair's last resort relies on the renderer drawing files PDFBox rejects.
        val source = File(dir, "broken.pdf").apply { writeText("not a pdf at all") }
        FakePdfRenderer.pageSizes = listOf(200 to 300)

        val files = runBlocking { PdfToolsEngine.pdfToImages(context, Uri.fromFile(source), ImageExportFormat.PNG, File(dir, "out"), scale = 1f) }

        assertEquals(1, files.size)
        assertTrue(files.single().length() > 0)
    }

    @Test
    fun pdfToImagesOnAFilledFormLeavesNoCopyBehind() {
        val source = formWithHighlight()
        FakePdfRenderer.pageSizes = listOf(612 to 792)

        val files = runBlocking { PdfToolsEngine.pdfToImages(context, Uri.fromFile(source), ImageExportFormat.PNG, File(dir, "out"), scale = 1f) }

        assertEquals(1, files.size)
        assertTrue(context.cacheDir.walkTopDown().none { it.name.contains("_flat_") })
    }

    @Test
    fun everyToolThatDrawsPagesAsPicturesDrawsTheRenderableCopy() {
        fun body(file: String, function: String): String {
            val text = File("src/main/java/com/example/scanpro/imaging/$file").readText()
            val start = text.indexOf("fun $function(")
            assertTrue("$function in $file", start >= 0)
            val next = text.indexOf("\n    suspend fun ", start + 1).let { if (it < 0) text.length else it }
            return text.substring(start, next)
        }
        assertTrue(body("PdfCleanupTools.kt", "greyscale").contains("renderableCopy("))
        assertTrue(body("PdfCleanupTools.kt", "invertColors").contains("renderableCopy("))
        assertTrue(body("PdfToolsEngine.kt", "pdfToImages").contains("renderableCopy("))
        assertTrue(body("PdfCropRedactTools.kt", "redactBoxes").contains("renderableCopy("))
        assertTrue(body("PdfCropRedactTools.kt", "redact").contains("renderableCopy("))
        assertTrue(File("src/main/java/com/example/scanpro/imaging/PdfAExportTools.kt").readText().contains("renderableCopy("))
    }

    /**
     * Redact (text) draws the pages it changes from the flattened copy, so a stamp or a filled field on such a page
     * survives as part of its picture (it was dropped before). The word is still found and blacked out.
     */
    @Test
    fun redactTextDrawsFromTheFlattenedCopyWhenThePdfHasFormsOrAnnotations() = runBlocking {
        val source = formWithHighlight().also { file ->
            PDDocument.load(file).use { doc ->
                PDPageContentStream(doc, doc.getPage(0), PDPageContentStream.AppendMode.APPEND, true).use {
                    it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(50f, 500f)
                    it.showText("Secret 12345"); it.endText()
                }
                doc.save(File(dir, "form_text.pdf"))
            }
        }.let { File(dir, "form_text.pdf") }
        FakePdfRenderer.pageSizes = listOf(612 to 792)

        PdfRedactTools.redact(context, Uri.fromFile(source), listOf("12345"), matchCase = false, outputFile = File(dir, "out.pdf"))

        assertEquals("one renderer, on the flat copy", 1, FakePdfRenderer.openedFiles.size)
        assertTrue(FakePdfRenderer.openedFiles.single(), FakePdfRenderer.openedFiles.single().contains("_flat_"))
        assertTrue(context.cacheDir.walkTopDown().none { it.name.contains("_flat_") })
    }

    @Test
    fun redactTextOnAPlainPdfStillDrawsTheOriginal() = runBlocking {
        val source = File(dir, "plain.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
            PDPageContentStream(doc, page).use {
                it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(50f, 500f)
                it.showText("Secret 12345"); it.endText()
            }
            doc.save(source)
        }
        FakePdfRenderer.pageSizes = listOf(612 to 792)

        PdfRedactTools.redact(context, Uri.fromFile(source), listOf("12345"), matchCase = false, outputFile = File(dir, "out2.pdf"))

        assertEquals(1, FakePdfRenderer.openedFiles.size)
        assertFalse(FakePdfRenderer.openedFiles.single().contains("_flat_"))
    }

    private fun operators(page: PDPage): List<String> {
        val parser = PDFStreamParser(page)
        parser.parse()
        return parser.tokens.filterIsInstance<Operator>().map { it.name }
    }

    /** One page with a filled text field, a highlight with its own appearance, and a link. */
    private fun formWithHighlight(): File {
        val file = File(dir, "form.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
            form.fields.add(field)
            val look = PDAppearanceStream(doc).apply { bBox = PDRectangle(0f, 0f, 100f, 14f); resources = PDResources() }
            PDPageContentStream(doc, look).use { it.addRect(0f, 0f, 100f, 14f); it.fill() }
            val highlight = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply {
                rectangle = PDRectangle(50f, 600f, 100f, 14f)
                appearance = PDAppearanceDictionary().apply { setNormalAppearance(look) }
            }
            val link = PDAnnotationLink().apply { rectangle = PDRectangle(10f, 10f, 50f, 20f) }
            page.annotations = listOf<PDAnnotation>(widget, highlight, link)
            field.value = "Ada Lovelace"
            doc.save(file)
        }
        return file
    }
}
