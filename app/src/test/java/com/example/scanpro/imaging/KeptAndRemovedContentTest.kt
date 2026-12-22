package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.feature.tools.convert.PrivacyStage
import com.example.scanpro.feature.tools.convert.stagedEdit
import com.example.scanpro.imaging.metadata.FileMetadataEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Review findings of 2026-12-22 on the PDF tools: what the user left out or asked to remove is not in the saved file, and
 * what they did not ask to remove is still there (or the result says that it could not be kept).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class KeptAndRemovedContentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        FakePdfRenderer.reset()
        dir = File(context.cacheDir, "kept-and-removed").apply { deleteRecursively(); mkdirs() }
    }

    private fun pdf(name: String, pages: Int, build: (PDDocument) -> Unit = {}): File = File(dir, name).also { file ->
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(PDRectangle.LETTER)) }
            build(doc)
            doc.save(file)
        }
    }

    private fun PDPageContentStream.line(text: String, y: Float) {
        beginText(); setFont(PDType1Font.HELVETICA, 12f); newLineAtOffset(72f, y); showText(text); endText()
    }

    private fun textOf(file: File) = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    /** Everything a file holds: its bytes, and every stream in it decoded. */
    private fun everythingIn(file: File): String = PDDocument.load(file).use { doc ->
        file.readText(Charsets.ISO_8859_1) + doc.document.objects.mapNotNull { it.`object` as? COSStream }
            .joinToString("\n") { s -> runCatching { s.createInputStream().use { it.readBytes() } }.getOrDefault(ByteArray(0)).toString(Charsets.ISO_8859_1) }
    }

    // ---- Merge ---------------------------------------------------------------------------------------------------------

    @Test
    fun pagesLeftOutOfAMergeAreNotInTheMergedFile() = runBlocking {
        val first = pdf("first.pdf", 3) { doc ->
            fun link(to: Int, y: Float) = PDAnnotationLink().apply {
                rectangle = PDRectangle(50f, y, 100f, 20f)
                destination = PDPageFitDestination().apply { page = doc.getPage(to) }
            }
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 12 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "name" }
            val widgets = List(2) { i -> PDAnnotationWidget().apply { rectangle = PDRectangle(50f, 300f, 100f, 20f); page = doc.getPage(i) } }
            field.widgets = widgets
            form.fields = listOf(field)
            doc.getPage(0).annotations = listOf<PDAnnotation>(link(1, 500f), link(2, 450f), widgets[0])
            doc.getPage(1).annotations = listOf<PDAnnotation>(widgets[1])
            PDPageContentStream(doc, doc.getPage(1)).use { it.line("Left out words", 700f) }
        }
        val second = pdf("second.pdf", 1)
        val out = File(dir, "merged.pdf")

        PdfToolsEngine.mergePdfs(context, listOf(first, second).map(Uri::fromFile), out, options = MergeOptions(excluded = mapOf(0 to setOf(1))))

        assertFalse("the left-out page's words", everythingIn(out).contains("Left out words"))
        PDDocument.load(out).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val pages = doc.document.objects.count { (it.`object` as? COSDictionary)?.getCOSName(COSName.TYPE) == COSName.PAGE }
            assertEquals("page objects in the file", 3, pages)
            val links = doc.getPage(0).annotations.filterIsInstance<PDAnnotationLink>()
            assertSame("a link between kept pages still works", doc.getPage(1).cosObject, (links[1].destination as PDPageDestination).page.cosObject)
            assertEquals("the field is kept", 1, doc.documentCatalog.acroForm.fields.size)
        }
    }

    // ---- Remove hidden data --------------------------------------------------------------------------------------------

    @Test
    fun removedCommentsAndAttachmentsAreNotLeftInATaggedPdf() {
        val out = File(dir, "clean.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also(doc::addPage)
            val note = PDAnnotationText().apply { rectangle = PDRectangle(100f, 600f, 20f, 20f); contents = "Reviewer secret" }
            val attachment = PDAnnotationFileAttachment().apply {
                rectangle = PDRectangle(200f, 600f, 20f, 20f)
                file = PDComplexFileSpecification().apply { file = "pay.txt"; embeddedFile = PDEmbeddedFile(doc, "Attached secret".byteInputStream()) }
            }
            page.annotations = listOf(note, attachment)
            fun reference(annotation: PDAnnotation) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.getPDFName("OBJR"))
                setItem(COSName.getPDFName("Obj"), annotation.cosObject)
            }
            val root = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.STRUCT_TREE_ROOT)
                setItem(COSName.K, COSDictionary().apply {
                    setItem(COSName.TYPE, COSName.getPDFName("StructElem"))
                    setItem(COSName.K, COSArray().apply { add(reference(note)); add(reference(attachment)) })
                })
            }
            doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)

            PdfSanitiseTools.remove(doc, setOf(PdfSanitiseTools.Category.COMMENTS, PdfSanitiseTools.Category.ATTACHMENTS))
            doc.save(out)
        }
        val left = everythingIn(out)
        assertFalse("the comment's words", left.contains("Reviewer secret"))
        assertFalse("the attached file", left.contains("Attached secret"))
        assertFalse("its name", left.contains("pay.txt"))
        assertFalse("a reference to either", left.contains("OBJR"))
    }

    // ---- File info -----------------------------------------------------------------------------------------------------

    @Test
    fun removeAllMetadataAlsoCleansThePicturesInAPdf() = runBlocking {
        val photo = File(dir, "photo.jpg")
        photo.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(photo.absolutePath).apply { setLatLong(12.97, 77.59); setAttribute(ExifInterface.TAG_MAKE, "TestCam"); saveAttributes() }
        val source = pdf("photos.pdf", 1) { doc ->
            val image = photo.inputStream().use { JPEGFactory.createFromStream(doc, it) }
            image.metadata = PDMetadata(doc).apply { importXMPMetadata("<x:xmpmeta xmlns:x='adobe:ns:meta/'/>".toByteArray()) }
            PDPageContentStream(doc, doc.getPage(0)).use { it.drawImage(image, 0f, 0f, 400f, 300f) }
        }
        fun image(doc: PDDocument) = doc.getPage(0).resources.let { r -> r.getXObject(r.xObjectNames.single()) as PDImageXObject }
        PDDocument.load(source).use { assertTrue(JpegSegments.hasPersonalData(image(it).stream.cosObject.createRawInputStream().readBytes())) }

        val out = File(dir, "info.pdf")
        val meta = FileMetadataEngine.read(context, Uri.fromFile(source))
        FileMetadataEngine.write(context, Uri.fromFile(source), meta, stagedEdit(emptyMap(), PrivacyStage(all = true)), out)

        PDDocument.load(out).use { doc ->
            val image = image(doc)
            assertFalse("camera and place in the photo", JpegSegments.hasPersonalData(image.stream.cosObject.createRawInputStream().readBytes()))
            assertNull("the picture's own metadata", image.metadata)
        }
    }

    // ---- Header and footer ---------------------------------------------------------------------------------------------

    @Test
    fun aFooterFromAnotherAppStaysWhenAFooterIsAdded() = runBlocking {
        val source = pdf("word.pdf", 1) { doc ->
            PDPageContentStream(doc, doc.getPage(0)).use { cs ->
                cs.line("Body text", 400f)
                cs.beginMarkedContent(COSName.ARTIFACT, PDPropertyList.create(COSDictionary().apply {
                    setItem(COSName.TYPE, COSName.getPDFName("Pagination"))
                    setItem(COSName.SUBTYPE, COSName.getPDFName("Footer"))
                }))
                cs.line("Company footer", 60f)
                cs.endMarkedContent()
            }
        }
        val first = File(dir, "hf1.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(source), PdfHeaderFooterTools.HeaderFooterConfig(footerText = "Draft one"), first)
        assertTrue(textOf(first), textOf(first).contains("Company footer") && textOf(first).contains("Draft one"))

        val second = File(dir, "hf2.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(first), PdfHeaderFooterTools.HeaderFooterConfig(footerText = "Final"), second)
        val text = textOf(second)
        assertTrue(text, text.contains("Company footer") && text.contains("Final"))
        assertFalse("ScanPro's own line is still replaced", text.contains("Draft one"))
    }

    // ---- Compress ------------------------------------------------------------------------------------------------------

    private fun noise(doc: PDDocument): PDImageXObject {
        val random = java.util.Random(7)
        val pixels = IntArray(1000 * 800) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        return LosslessFactory.createFromImage(doc, Bitmap.createBitmap(pixels, 1000, 800, Bitmap.Config.ARGB_8888))
    }

    @Test
    fun typedPagesAfterALongScanKeepTheirTextWhenCompressed() = runBlocking {
        val source = pdf("scan.pdf", 27) { doc ->
            PDPageContentStream(doc, doc.getPage(0)).use { it.drawImage(noise(doc), 0f, 0f, 600f, 480f) }
            PDPageContentStream(doc, doc.getPage(26)).use { it.line("Typed appendix", 700f) }
        }
        FakePdfRenderer.reset(27)
        val out = File(dir, "small.pdf")

        val result = CompressPdfEngine.compressPdf(context, Uri.fromFile(source), CompressionPreset.BALANCED, out)

        assertTrue("smaller", result.compressedSizeBytes < result.originalSizeBytes)
        assertTrue(result.isSearchablePreserved)
        assertTrue(textOf(out).contains("Typed appendix"))
    }

    // ---- Remove watermark ----------------------------------------------------------------------------------------------

    private fun alpha(value: Float) = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = value }

    @Test
    fun aLogoDrawnAfterASeeThroughShapeIsNotAWatermark() = runBlocking {
        val source = pdf("logo.pdf", 3) { doc ->
            val logo = LosslessFactory.createFromImage(doc, Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) })
            doc.pages.forEach { page ->
                PDPageContentStream(doc, page).use { cs ->
                    cs.setGraphicsStateParameters(alpha(0.5f))
                    cs.addRect(10f, 10f, 100f, 100f); cs.fill()
                    cs.setGraphicsStateParameters(alpha(1f))
                    cs.drawImage(logo, 500f, 700f, 50f, 50f)
                }
            }
        }
        PDDocument.load(source).use { doc ->
            assertNull(PdfStampTools.scanWatermarks(doc))
            assertEquals(0, PdfStampTools.removeWatermarks(doc))
        }
    }

    @Test
    fun onlyTheSeeThroughCopyOfALineIsRemovedAsAWatermark() = runBlocking {
        val source = pdf("mark.pdf", 3) { doc ->
            doc.pages.forEach { page ->
                PDPageContentStream(doc, page).use { cs ->
                    cs.line("Acme Ltd", 760f)
                    cs.setGraphicsStateParameters(alpha(0.3f))
                    cs.line("Acme Ltd", 400f)
                }
            }
        }
        val out = File(dir, "unmarked.pdf")
        PDDocument.load(source).use { doc ->
            assertEquals(3, PdfStampTools.removeWatermarks(doc))
            doc.save(out)
        }
        assertEquals("the plain line on each page", 3, Regex("Acme Ltd").findAll(textOf(out)).count())
    }

    // ---- Auto crop -----------------------------------------------------------------------------------------------------

    @Test
    fun autoCropKeepsAStampOutsideThePageContent() = runBlocking {
        val source = pdf("stamped.pdf", 1) { doc ->
            doc.getPage(0).annotations = listOf<PDAnnotation>(PDAnnotationRubberStamp().apply { rectangle = PDRectangle(400f, 20f, 100f, 40f) })
        }
        FakePdfRenderer.reset(1)
        FakePdfRenderer.inkedPages = setOf(0) // ink on the middle 60 % only
        val out = File(dir, "cropped.pdf")

        PdfCropTools.cropPdf(context, Uri.fromFile(source), PdfCropTools.CropOptions(), out)

        PDDocument.load(out).use { doc ->
            val box = doc.getPage(0).cropBox
            assertEquals("down to the stamp", 20f, box.lowerLeftY, 0.5f)
            assertTrue("the rest is still cropped: $box", box.lowerLeftX > 100f && box.upperRightY < 700f)
        }
    }

    // ---- Redact --------------------------------------------------------------------------------------------------------

    /** A page with a word to redact and a field whose answer the form's font cannot draw, so it cannot be flattened. */
    private fun undrawableForm(name: String) = pdf(name, 2) { doc ->
        PDPageContentStream(doc, doc.getPage(0)).use { it.line("Secret 12345", 500f) }
        PDPageContentStream(doc, doc.getPage(1)).use { it.line("Other 67890", 500f) }
        val form = PDAcroForm(doc)
        doc.documentCatalog.acroForm = form
        form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
        form.defaultAppearance = "/Helv 12 Tf 0 g"
        val field = PDTextField(form).apply { partialName = "name" }
        val widget = field.widgets.single().apply { rectangle = PDRectangle(50f, 300f, 200f, 20f); page = doc.getPage(0) }
        form.fields = listOf(field)
        field.cosObject.setString(COSName.V, "नमस्ते")
        doc.getPage(0).annotations = listOf<PDAnnotation>(widget)
    }

    @Test
    fun aRedactedPageThatLosesItsAnswersSaysSo() = runBlocking {
        val source = undrawableForm("form.pdf")
        assertNull("the form cannot be flattened", PdfToolsEngine.renderableCopy(source))
        FakePdfRenderer.reset(2)
        val note = AppStrings.get(R.string.tools_redact_marks_lost)

        val words = PdfRedactTools.redact(context, Uri.fromFile(source), listOf("12345"), matchCase = false, outputFile = File(dir, "r1.pdf"))
        assertTrue(words.message, words.message.endsWith(note))
        val areas = PdfRedactTools.redactBoxes(context, Uri.fromFile(source), listOf(PdfRedactTools.DrawnBox(0, 0.1f, 0.1f, 0.5f, 0.5f)), File(dir, "r2.pdf"))
        assertTrue(areas.message, areas.message.endsWith(note))

        // A redaction on a page without answers loses nothing, so nothing is said.
        val other = PdfRedactTools.redact(context, Uri.fromFile(source), listOf("67890"), matchCase = false, outputFile = File(dir, "r3.pdf"))
        assertFalse(other.message, other.message.contains(note))
    }
}
