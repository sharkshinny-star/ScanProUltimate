package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.util.StorageSpace
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Add scan to PDF (NEXT2-add-scan): scanned pictures become pages after the last page of the PDF, which is left as it was. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class AddScanEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val defaultAvailability = StorageSpace.availableBytes
    private val defaultLayout = PdfExporter.writeStep

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
        dir = File(context.cacheDir, "add-scan-test").apply { deleteRecursively(); mkdirs() }
        // Robolectric cannot run android.graphics.pdf: the page writer is stood in for by PDFBox, one 777-wide page per picture.
        PdfExporter.writeStep = { pages, destination, _, _, _, _, _, beforePage, _, _, _ ->
            PDDocument().use { doc ->
                pages.sortedBy { it.position }.forEachIndexed { index, _ ->
                    beforePage(index + 1, pages.size)
                    doc.addPage(PDPage(PDRectangle(777f, 500f)))
                }
                doc.save(destination)
            }
            emptyList()
        }
    }

    @After
    fun tearDown() {
        StorageSpace.availableBytes = defaultAvailability
        PdfExporter.writeStep = defaultLayout
    }

    @Test
    fun aScannedPageGoesAfterTheLastPage() = runBlocking<Unit> {
        val base = pdf("base.pdf", listOf(100f, 200f))
        val before = File(base.path!!).readBytes()
        val out = File(dir, "out.pdf")

        val result = AddScanEngine.appendImages(context, base, listOf(picture("scan.png")), out)

        assertEquals(3, result.pageCount)
        PDDocument.load(out).use { doc ->
            assertEquals(listOf(100, 200, 777), doc.pages.map { it.mediaBox.width.toInt() })
        }
        assertTrue(File(base.path!!).readBytes().contentEquals(before))
    }

    /** pdfout-1: the list of names stays behind in the PDF, so the link must point at the page itself. */
    @Test
    fun aLinkToANamedPlaceStillWorksAfterAScanIsAdded() = runBlocking<Unit> {
        val base = pdf("base.pdf", listOf(100f, 200f))
        val named = File(dir, "named.pdf")
        PDDocument.load(File(base.path!!)).use { doc ->
            val place = COSArray().apply { add(doc.getPage(1).cosObject); add(COSName.getPDFName("Fit")) }
            doc.documentCatalog.cosObject.setItem(COSName.DESTS, COSDictionary().apply { setItem(COSName.getPDFName("sec2"), place) })
            doc.getPage(0).annotations = listOf(PDAnnotationLink().apply { cosObject.setItem(COSName.DEST, COSName.getPDFName("sec2")) })
            doc.save(named)
        }
        val out = File(dir, "out.pdf")

        AddScanEngine.appendImages(context, Uri.fromFile(named), listOf(picture("scan.png")), out)

        PDDocument.load(out).use { doc ->
            val link = doc.getPage(0).annotations.single() as PDAnnotationLink
            assertEquals(doc.getPage(1).cosObject, (link.destination as PDPageDestination).page?.cosObject)
        }
    }

    /** pdfout-9: the result is built from an empty document, which has no title or author of its own. */
    @Test
    fun theDocumentKeepsItsTitleAuthorSubjectAndKeywords() = runBlocking<Unit> {
        val base = pdf("base.pdf", listOf(100f, 200f))
        val described = File(dir, "described.pdf")
        PDDocument.load(File(base.path!!)).use { doc ->
            doc.documentInformation.title = "Annual report"
            doc.documentInformation.author = "A. Writer"
            doc.documentInformation.subject = "Accounts"
            doc.documentInformation.keywords = "2026, accounts"
            doc.save(described)
        }
        val out = File(dir, "out.pdf")

        AddScanEngine.appendImages(context, Uri.fromFile(described), listOf(picture("scan.png")), out)

        PDDocument.load(out).use { doc ->
            assertEquals("Annual report", doc.documentInformation.title)
            assertEquals("A. Writer", doc.documentInformation.author)
            assertEquals("Accounts", doc.documentInformation.subject)
            assertEquals("2026, accounts", doc.documentInformation.keywords)
        }
    }

    @Test
    fun aScannedPageRemovedOnThePlacementScreenIsNotCountedAsInserted() = runBlocking<Unit> {
        val base = pdf("base.pdf", listOf(100f, 200f))
        val out = File(dir, "out.pdf")
        val scans = listOf(picture("a.png"), picture("b.png"), picture("c.png"))

        val result = AddScanEngine.appendImages(
            context, base, scans, out,
            order = listOf(PageSpec(0), PageSpec(1), PageSpec(2), PageSpec(4))
        )

        assertEquals(4, result.pageCount)
        assertEquals(AppStrings.plural(R.plurals.tools_result_inserted, 2, 2, 4), result.message)
    }

    private fun pdf(name: String, widths: List<Float>): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            widths.forEach { doc.addPage(PDPage(PDRectangle(it, 400f))) }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun picture(name: String): Uri {
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 90, 160))
        val file = File(dir, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Uri.fromFile(file)
    }
}
