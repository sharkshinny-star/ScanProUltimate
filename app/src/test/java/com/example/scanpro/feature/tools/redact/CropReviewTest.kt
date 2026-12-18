package com.example.scanpro.feature.tools.redact

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.CropFraction
import com.example.scanpro.imaging.CropPlan
import com.example.scanpro.imaging.PdfCropTools
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Crop PDF pages: the page fills its frame on a 360 dp phone, and the saved crop boxes are the preview's crops. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class CropReviewTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theAdjustPageFillsAtLeast85PercentOfTheFrameOnA360dpPhone() {
        val density = 3f // xxhdpi
        val boxWidth = 328.dp // 360 dp less the page's 16 dp margins
        for ((w, h) in listOf(595 to 842, 842 to 595, 612 to 792)) {
            val boxHeight = cropBoxHeight(boxWidth, w.toFloat() / h)
            val area = androidx.compose.ui.unit.IntSize((boxWidth.value * density).toInt(), (boxHeight.value * density).toInt())
            val page = fitPage(area, 1000, 1000 * h / w, CROP_PAGE_INSET.value * density)!!
            val fill = maxOf(page.width / area.width, page.height / area.height)
            assertTrue("$w x $h fills ${(fill * 100).toInt()} %", fill >= 0.85f)
        }
    }

    @Test
    fun theSavedCropBoxesAreTheCropsThePreviewShowed() {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "crop-review-test").apply { deleteRecursively(); mkdirs() }
        val source = File(dir, "in.pdf")
        PDDocument().use { d -> repeat(3) { d.addPage(PDPage(PDRectangle.A4)) }; d.save(source) }
        val shared = CropFraction(0.1f, 0.1f, 0.9f, 0.6f)
        val plan = CropPlan(all = shared).withPage(1, CropFraction.WHOLE).withPage(2, CropFraction(0f, 0f, 0.5f, 0.5f))
        val out = File(dir, "out.pdf")
        runBlocking { PdfCropTools.cropPdfPlan(context, Uri.fromFile(source), plan, out) }
        PDDocument.load(out).use { doc ->
            for (i in 0 until 3) {
                val crop = plan.forPage(i)
                // The preview draws this part of a page rendered 1000 wide; the same fractions of the page are kept in the file.
                val px = cropPixels(1000, 1414, crop)
                val box = doc.getPage(i).cropBox
                assertEquals("page $i width", crop.width, box.width / PDRectangle.A4.width, 0.002f)
                assertEquals("page $i height", crop.height, box.height / PDRectangle.A4.height, 0.002f)
                assertEquals("page $i preview width", crop.width, px[2] / 1000f, 0.002f)
                assertEquals("page $i preview height", crop.height, px[3] / 1414f, 0.002f)
            }
        }
    }
}
