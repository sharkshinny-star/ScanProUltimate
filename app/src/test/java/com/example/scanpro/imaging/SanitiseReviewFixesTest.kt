package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionLaunch
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review of F302 (Remove hidden data): bookmark actions are found and removed; earlier versions are counted in chunks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SanitiseReviewFixesTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    @Test
    fun scriptsBehindBookmarksAreCountedAndRemovedAndTheHeadingsStay() {
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            val outline = PDDocumentOutline()
            val chapter = PDOutlineItem().apply { title = "Chapter"; action = PDActionJavaScript("app.alert('hi')") }
            val child = PDOutlineItem().apply { title = "Run"; action = PDActionLaunch() }
            chapter.addLast(child)
            outline.addLast(chapter)
            doc.documentCatalog.documentOutline = outline

            assertEquals(2, PdfSanitiseTools.scan(doc)[Category.SCRIPTS])
            PdfSanitiseTools.remove(doc, setOf(Category.SCRIPTS))
            assertEquals(0, PdfSanitiseTools.scan(doc)[Category.SCRIPTS])
            assertNull(chapter.cosObject.getDictionaryObject(COSName.A))
            assertNull(child.cosObject.getDictionaryObject(COSName.A))
            assertEquals("Chapter", doc.documentCatalog.documentOutline.firstChild.title)
        }
    }

    @Test
    fun metadataOnAPlacedPictureOrFormIsFoundAndRemoved() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val form = com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject(com.tom_roush.pdfbox.pdmodel.common.PDStream(doc))
            form.cosObject.setItem(COSName.METADATA, com.tom_roush.pdfbox.pdmodel.common.PDMetadata(doc).cosObject)
            page.resources = com.tom_roush.pdfbox.pdmodel.PDResources().apply { put(COSName.getPDFName("Placed"), form) }

            assertEquals(1, PdfSanitiseTools.scan(doc)[Category.METADATA])
            PdfSanitiseTools.remove(doc, setOf(Category.METADATA))
            assertNull(form.cosObject.getDictionaryObject(COSName.METADATA))
            assertEquals(0, PdfSanitiseTools.scan(doc)[Category.METADATA])
        }
    }

    @Test
    fun pdfACopyHasNoWidgetActionsAndAnOldEnoughHeader() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            doc.document.version = 2.0f
            val widget = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget()
            widget.rectangle = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(50f, 50f, 100f, 20f)
            widget.cosObject.setItem(COSName.A, com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI().apply { uri = "https://example.com" })
            widget.appearance = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary().apply {
                setNormalAppearance(com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream(doc).apply {
                    bBox = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(100f, 20f)
                })
            }
            page.annotations = listOf(widget)

            kotlinx.coroutines.runBlocking { PdfAExportTools.convert(doc, { _, b -> b.eraseColor(android.graphics.Color.WHITE) }, "ScanPro", java.util.Calendar.getInstance()) }

            assertEquals(1.7f, doc.document.version, 0.001f)
            val kept = doc.getPage(0).annotations.single()
            assertNull(kept.cosObject.getDictionaryObject(COSName.A))
        }
    }

    @Test
    fun anEndMarkerAcrossTwoChunksIsCountedOnce() {
        val file = File(folder.root, "versions.pdf")
        val marker = "%%EOF".toByteArray(Charsets.ISO_8859_1)
        val bytes = ByteArray(200_000) { ' '.code.toByte() }
        "%PDF-1.4\n".toByteArray().copyInto(bytes)
        marker.copyInto(bytes, 65_534) // starts two bytes before the first 64 KB chunk ends
        marker.copyInto(bytes, 131_070)
        marker.copyInto(bytes, bytes.size - marker.size)
        file.writeBytes(bytes)
        assertEquals(2, PdfSanitiseTools.earlierVersions(file))
    }

    // ---- R104: hidden marked content leaves its pictures behind; PieceInfo and /RV on pictures, forms and fonts ------

    private fun heavyImage(): com.tom_roush.pdfbox.cos.COSStream =
        com.tom_roush.pdfbox.cos.COSStream().also { stream ->
            stream.setItem(COSName.SUBTYPE, COSName.IMAGE)
            stream.createOutputStream().use { it.write(ByteArray(200_000) { i -> (i * 37 % 251).toByte() }) }
        }

    private fun size(doc: PDDocument) = java.io.ByteArrayOutputStream().also { doc.save(it) }.size()

    @Test
    fun aPictureUsedOnlyInHiddenContentIsRemovedWithIt() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val layer = com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup("Secret")
            val properties = com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties()
            properties.addGroup(layer)
            properties.setGroupEnabled(layer, false)
            doc.documentCatalog.ocProperties = properties
            val resources = com.tom_roush.pdfbox.pdmodel.PDResources()
            resources.put(COSName.getPDFName("MC0"), layer)
            val hiddenOnly = COSName.getPDFName("ImHidden")
            val shown = COSName.getPDFName("ImShown")
            val xobjects = com.tom_roush.pdfbox.cos.COSDictionary()
            xobjects.setItem(hiddenOnly, heavyImage())
            xobjects.setItem(shown, heavyImage())
            resources.cosObject.setItem(COSName.XOBJECT, xobjects)
            page.resources = resources
            val content = com.tom_roush.pdfbox.pdmodel.common.PDStream(doc)
            content.createOutputStream().use {
                it.write("/OC /MC0 BDC q 10 0 0 10 0 0 cm /ImHidden Do Q EMC q 10 0 0 10 0 0 cm /ImShown Do Q".toByteArray())
            }
            page.setContents(content)
            val before = size(doc)

            PdfSanitiseTools.remove(doc, setOf(Category.HIDDEN_LAYERS))

            val left = page.resources.cosObject.getDictionaryObject(COSName.XOBJECT) as com.tom_roush.pdfbox.cos.COSDictionary
            assertNull("the picture drawn only in the hidden layer stays as an unused resource", left.getDictionaryObject(hiddenOnly))
            assertEquals("the shown picture stays", true, left.getDictionaryObject(shown) != null)
            assertEquals("the file shrank by the hidden picture: $before -> ${size(doc)}", true, size(doc) < before - 150_000)
        }
    }

    @Test
    fun pieceInfoOnPicturesFormsAndFontsIsFoundAndRemoved() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val piece = COSName.getPDFName("PieceInfo")
            val picture = heavyImage().also { it.setItem(piece, com.tom_roush.pdfbox.cos.COSDictionary()) }
            val form = com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject(com.tom_roush.pdfbox.pdmodel.common.PDStream(doc))
                .also { it.cosObject.setItem(piece, com.tom_roush.pdfbox.cos.COSDictionary()) }
            val font = com.tom_roush.pdfbox.cos.COSDictionary().also {
                it.setItem(COSName.TYPE, COSName.FONT)
                it.setItem(piece, com.tom_roush.pdfbox.cos.COSDictionary())
            }
            val resources = com.tom_roush.pdfbox.pdmodel.PDResources()
            resources.cosObject.setItem(COSName.XOBJECT, com.tom_roush.pdfbox.cos.COSDictionary().also {
                it.setItem(COSName.getPDFName("Im"), picture)
                it.setItem(COSName.getPDFName("Fm"), form.cosObject)
            })
            resources.cosObject.setItem(COSName.FONT, com.tom_roush.pdfbox.cos.COSDictionary().also { it.setItem(COSName.getPDFName("F1"), font) })
            page.resources = resources

            assertEquals(3, PdfSanitiseTools.scan(doc)[Category.PIECE_INFO])
            PdfSanitiseTools.remove(doc, setOf(Category.PIECE_INFO))
            assertEquals(0, PdfSanitiseTools.scan(doc)[Category.PIECE_INFO])
            assertNull(picture.getDictionaryObject(piece))
            assertNull(form.cosObject.getDictionaryObject(piece))
            assertNull(font.getDictionaryObject(piece))
        }
    }

    @Test
    fun clearingFormDataAlsoClearsTheRichTextCopy() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val form = com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = com.tom_roush.pdfbox.pdmodel.PDResources().also {
                it.put(COSName.getPDFName("Helv"), com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA)
            }
            form.defaultAppearance = "/Helv 10 Tf 0 g"
            val field = com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField(form).apply { partialName = "name" }
            val widget = field.widgets[0].apply { rectangle = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(10f, 10f, 100f, 20f) }
            page.annotations = listOf(widget)
            form.fields = listOf(field)
            field.setValue("secret words")
            val rich = COSName.getPDFName("RV")
            field.cosObject.setString(rich, "<body><p>secret words</p></body>")

            PdfSanitiseTools.remove(doc, setOf(Category.FORM_DATA))

            assertNull("the rich-text copy of the answer is still in the field", field.cosObject.getDictionaryObject(rich))
            assertEquals("", field.valueAsString)
        }
    }
}
