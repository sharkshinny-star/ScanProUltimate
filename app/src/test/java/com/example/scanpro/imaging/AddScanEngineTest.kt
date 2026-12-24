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
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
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
