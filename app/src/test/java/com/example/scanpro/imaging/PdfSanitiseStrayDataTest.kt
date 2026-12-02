package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Remove hidden data (N7), the places the first version did not look: a picture's own metadata and editing data, a
 * script on a bookmark, and the earlier-version count on a file read in pieces.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfSanitiseStrayDataTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    @Test
    fun earlierVersionsAreCountedAcrossReadsAndAfterRepeatedPercentSigns() {
        val file = folder.newFile("versions.pdf")
        val bytes = ByteArrayOutputStream()
        val head = "%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1)
        bytes.write(head)
        // The first marker starts two bytes before the end of the first 64 KB read.
        bytes.write(ByteArray(64 * 1024 - head.size - 2) { 'x'.code.toByte() })
        bytes.write("%%EOF\n%%%EOF\n%%EO %%EOF".toByteArray(Charsets.ISO_8859_1))
        file.writeBytes(bytes.toByteArray())
        // Three markers: the file's own and two earlier versions.
        assertEquals(2, PdfSanitiseTools.earlierVersions(file))
    }

    @Test
    fun aPicturesOwnMetadataAndABookmarksScriptAreFoundAndRemoved() {
        val picture = COSName.getPDFName("Fm0")
        val pieceInfo = COSName.getPDFName("PieceInfo")
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val form = PDFormXObject(doc)
        form.setBBox(PDRectangle(10f, 10f))
        form.cosObject.setItem(COSName.METADATA, PDMetadata(doc).apply { importXMPMetadata("<x:xmpmeta xmlns:x='adobe:ns:meta/'/>".toByteArray()) })
        form.cosObject.setItem(pieceInfo, COSDictionary())
        page.resources = PDResources().apply { put(picture, form) }
        val outline = PDDocumentOutline()
        outline.addLast(PDOutlineItem().apply { title = "Run"; action = PDActionJavaScript("app.alert('hi')") })
        doc.documentCatalog.documentOutline = outline
        val file = File(folder.root, "stray.pdf").also { doc.save(it); doc.close() }

        PDDocument.load(file).use { loaded ->
            val counts = PdfSanitiseTools.scan(loaded)
            assertEquals(1, counts[Category.METADATA])
            assertEquals(1, counts[Category.PIECE_INFO])
            assertEquals(1, counts[Category.SCRIPTS])

            val removed = PdfSanitiseTools.remove(loaded, setOf(Category.METADATA, Category.PIECE_INFO, Category.SCRIPTS))
            assertEquals(1, removed[Category.METADATA])
            assertEquals(1, removed[Category.PIECE_INFO])
            assertEquals(1, removed[Category.SCRIPTS])
            val kept = loaded.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT).getDictionaryObject(picture) as COSDictionary
            assertFalse(kept.containsKey(COSName.METADATA))
            assertFalse(kept.containsKey(pieceInfo))
            assertNull(loaded.documentCatalog.documentOutline.firstChild.action)
        }
    }
}
