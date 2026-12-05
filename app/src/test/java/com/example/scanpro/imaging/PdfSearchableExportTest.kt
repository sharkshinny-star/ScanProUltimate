package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.example.scanpro.core.util.StorageSpace
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream
import org.junit.After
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
 * F418 end to end through the real exporter: the page layout step is stood in for by PDFBox (android.graphics.pdf does
 * not run under Robolectric) and builds each page's text exactly as the real step does, from the ScanPage; the JPEG
 * embedding, the text layer, the temp file and rename are the real code.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfSearchableExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var picture: File
    private val defaultLayout = PdfExporter.writeStep
    private val defaultAvailability = StorageSpace.availableBytes

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "pdf-searchable").apply { deleteRecursively(); mkdirs() }
        picture = File(dir, "page.src")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFFFF.toInt()) }
        FileOutputStream(picture).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bitmap.recycle()
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
    }

    @After
    fun tearDown() {
        PdfExporter.writeStep = defaultLayout
        StorageSpace.availableBytes = defaultAvailability
    }

    private fun layout(lossless: Boolean) { PdfExporter.writeStep = { pages, destination, _, _, searchable, _, _, _, jpegDir, _, _ ->
        PDDocument().use { doc ->
            pages.forEach { _ -> doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(destination)
        }
        pages.sortedBy { it.position }.mapIndexedNotNull { index, model ->
            val text = if (searchable) PdfPageText.from(model) else null
            if (jpegDir != null && !lossless) {
                val copy = File(jpegDir, "page_$index.jpg").also { picture.copyTo(it, overwrite = true) }
                PdfExporter.PageImage(index, copy, 18f, 18f, 559f, 806f, 842, text, 595f)
            } else text?.let { PdfExporter.PageImage(index, null, 18f, 18f, 559f, 806f, 842, it, 595f) }
        }
    } }

    private fun page(position: Int, text: String, words: List<OcrWord> = emptyList(), marks: List<PageAnnotation> = emptyList(), edited: Boolean = false) =
        ScanPage(id = "p$position", documentId = "d", position = position, sourcePath = picture.path, imagePath = picture.path,
            ocrText = text, ocrWords = words, annotations = marks, ocrEdited = edited)

    private fun pages() = listOf(
        page(0, "Invoice total", listOf(OcrWord("Invoice", .1f, .1f, .3f, .13f), OcrWord("total", .35f, .1f, .5f, .13f))),
        page(1, "नमस्ते दुनिया", listOf(OcrWord("नमस्ते", .1f, .1f, .3f, .13f), OcrWord("दुनिया", .35f, .1f, .55f, .13f))),
        page(2, "PUBLIC SECRET", listOf(OcrWord("PUBLIC", .1f, .1f, .3f, .13f), OcrWord("SECRET", .4f, .1f, .65f, .13f)),
            marks = listOf(PageAnnotation(type = AnnotationType.REDACT, x = .38f, y = .08f, width = .3f, height = .07f))),
        page(3, "loose corrected words", edited = true)
    )

    private fun export(destination: File, searchable: Boolean = true) =
        PdfExporter.export(pages(), destination, PdfQuality.BALANCED, PdfPageSize.A4, searchable = searchable, pageNumbers = false)

    private fun textOf(doc: PDDocument, page: Int) = PDFTextStripper().apply { startPage = page; endPage = page }.getText(doc).trim()

    private fun check(doc: PDDocument) {
        assertEquals(4, doc.numberOfPages)
        assertEquals("Invoice total", textOf(doc, 1))
        assertEquals("नमस्ते दुनिया", textOf(doc, 2))
        assertEquals("PUBLIC", textOf(doc, 3))
        assertEquals("loose corrected words", textOf(doc, 4))
    }

    @Test
    fun jpegExportKeepsEveryPagesTextAndNoRedactedWord() {
        layout(lossless = false)
        val out = File(dir, "jpeg.pdf")
        export(out)
        PDDocument.load(out).use(::check)
    }

    @Test
    fun losslessExportCarriesTheSameLayer() {
        layout(lossless = true)
        val out = File(dir, "lossless.pdf")
        export(out)
        PDDocument.load(out).use(::check)
    }

    @Test
    fun imageOnlyExportHasNoText() {
        layout(lossless = false)
        val out = File(dir, "plain.pdf")
        export(out, searchable = false)
        PDDocument.load(out).use { assertEquals("", PDFTextStripper().getText(it).trim()) }
    }

    @Test
    fun encryptedMergedAndSplitCopiesStillCarryTheText() {
        layout(lossless = false)
        val out = File(dir, "base.pdf")
        export(out)
        val locked = File(dir, "locked.pdf")
        PdfSecurity.protect(out, locked, "correct horse")
        PDDocument.load(locked, "correct horse").use { doc ->
            assertTrue(doc.isEncrypted)
            check(doc)
        }
        val merged = File(dir, "merged.pdf")
        PDFMergerUtility().apply {
            addSource(out); addSource(out); destinationFileName = merged.path
            mergeDocuments(com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly())
        }
        PDDocument.load(merged).use { doc ->
            assertEquals(8, doc.numberOfPages)
            assertEquals("नमस्ते दुनिया", textOf(doc, 6))
            assertFalse(PDFTextStripper().getText(doc).contains("SECRET"))
        }
        PDDocument.load(out).use { doc ->
            val parts = Splitter().split(doc)
            assertEquals(4, parts.size)
            assertEquals("नमस्ते दुनिया", PDFTextStripper().getText(parts[1]).trim())
            parts.forEach(PDDocument::close)
        }
    }
}
