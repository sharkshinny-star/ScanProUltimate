package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A03 and B08: header/footer and watermark text grows with the page, and a single watermark stays on it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageTextSizeTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        com.example.scanpro.core.text.AppStrings.init(context)
        dir = File(context.cacheDir, "page-text-size").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun sizesFollowThePageLikePageNumbers() {
        assertEquals(60f, PageTextSize.scaled(60f, 595f, 842f), 0.01f)
        // A page made from a phone photo: five times A4's size (the cap), so 10 pt becomes 50 pt.
        assertEquals(50f, PageTextSize.scaled(10f, 3000f, 4000f), 0.01f)
        // A receipt: half (the floor).
        assertEquals(5f, PageTextSize.scaled(10f, 226f, 600f), 0.01f)
    }

    @Test
    fun aSingleMarkIsKeptInsideThePage() {
        // "CONFIDENTIAL" in Helvetica Bold is 7.444 points wide per point of size: 893 pt at 120 pt on a 595 pt page.
        val perPoint = PDType1Font.HELVETICA_BOLD.getStringWidth("CONFIDENTIAL") / 1000f
        assertEquals(7.444f, perPoint, 0.001f)
        val flat = PageTextSize.fitted(120f, perPoint, 0f, 595f, 842f)
        assertTrue(perPoint * flat <= 0.9f * 595f + 0.01f)
        val diagonal = PageTextSize.fitted(120f, perPoint, 45f, 595f, 842f)
        assertEquals(0.9f * 595f / ((perPoint + 1f) * 0.70711f), diagonal, 0.05f)
        // A short word at a modest size is left as it is.
        assertEquals(40f, PageTextSize.fitted(40f, PDType1Font.HELVETICA_BOLD.getStringWidth("DRAFT") / 1000f, 45f, 595f, 842f), 0.001f)
    }

    private fun pdf(name: String, width: Float, height: Float): File = File(dir, name).also { f ->
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle(width, height))); doc.save(f) }
    }

    private fun sizesOf(file: File): List<Float> = PDDocument.load(file).use { doc ->
        val sizes = ArrayList<Float>()
        object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) { sizes += text.fontSizeInPt }
        }.getText(doc)
        sizes
    }

    @Test
    fun headerOnALargePageGrowsWithIt() = runBlocking {
        val src = pdf("large.pdf", 3000f, 4000f)
        val out = File(dir, "large-hf.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(src), PdfHeaderFooterTools.HeaderFooterConfig(headerText = "Confidential", fontSizePt = 10f), out)
        assertEquals(50f, sizesOf(out).max(), 0.5f)
    }

    @Test
    fun aFooterTooLongForThePageIsReported() = runBlocking {
        val src = pdf("receipt.pdf", 226f, 600f)
        val out = File(dir, "receipt-hf.pdf")
        val result = PdfHeaderFooterTools.headerFooter(
            context, Uri.fromFile(src), PdfHeaderFooterTools.HeaderFooterConfig(footerText = "x".repeat(400), fontSizePt = 10f), out
        )
        assertTrue(result.message, result.message.contains("too long"))
        val fits = File(dir, "receipt-ok.pdf")
        val ok = PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(src), PdfHeaderFooterTools.HeaderFooterConfig(footerText = "Page {page}"), fits)
        assertFalse(ok.message.contains("too long"))
    }

    @Test
    fun aSingleWatermarkFitsOnA4() = runBlocking {
        val src = pdf("a4.pdf", 595f, 842f)
        val out = File(dir, "a4-wm.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(src), WatermarkConfig(text = "CONFIDENTIAL", isDiagonal = false, fontSizePt = 120f), out)
        val size = sizesOf(out).max()
        assertTrue("size $size", size < 120f && 7.444f * size <= 0.9f * 595f + 0.5f)
    }

    /** The Header/footer screen's preview and the tool get the same size on any page (the preview drifted before). */
    @Test
    fun headerPreviewMatchesTheWrittenSize() = runBlocking {
        val config = PdfHeaderFooterTools.HeaderFooterConfig(headerText = "Confidential", fontSizePt = 10f)
        for ((w, h) in listOf(226f to 600f, 595f to 842f, 3000f to 4000f)) {
            val src = pdf("p_${w.toInt()}.pdf", w, h)
            val out = File(dir, "p_${w.toInt()}_hf.pdf")
            PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(src), config, out)
            val preview = com.example.scanpro.feature.tools.edit.placeLine(config.headerText, true, config, w, h, 1, 1)!!
            assertEquals("page $w x $h", sizesOf(out).max(), preview.sizePt, 0.05f)
        }
    }
}
