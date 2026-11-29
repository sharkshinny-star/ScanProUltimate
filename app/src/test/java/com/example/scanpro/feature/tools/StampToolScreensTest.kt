package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.WatermarkConfig
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F295: the Watermark editor's Remove mode and the Page numbers page's notice, on real PDFs, as the user sees them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class StampToolScreensTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun plain(): File {
        val file = File(context.cacheDir, "plain_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(3) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body"); cs.endText() }
            }
            doc.save(file)
        }
        return file
    }

    private fun save(name: String) {
        if (System.getProperty("scanpro.screenshots") == null && System.getenv("SCANPRO_SHOTS") == null) return
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(System.getenv("SCANPRO_SHOTS") ?: ".", "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithText(text, substring = true).assertExists() }.isSuccess }
    }

    @Test fun removeModeFindsTheWatermarkAndOffersToRemoveIt() {
        val marked = File(context.cacheDir, "marked_${System.nanoTime()}.pdf")
        runBlocking { PdfToolsEngine.watermarkPdf(context, Uri.fromFile(plain()), WatermarkConfig("CONFIDENTIAL"), marked) }
        var removed = false
        rule.setContent { MaterialTheme { WatermarkEditor(Uri.fromFile(marked), onDismiss = {}, onConfirm = {}, onRemove = { removed = true }) } }
        rule.onNodeWithText("Remove").performClick()
        waitForText("Found a watermark on 3 pages")
        rule.onNodeWithText("CONFIDENTIAL", substring = true).assertExists()
        save("watermark_remove_mode")
        rule.onNodeWithText("Remove watermark").performClick()
        assertTrue(removed)
    }

    @Test fun numberedPdfShowsTheNoticeWithReplaceChosen() {
        val numbered = File(context.cacheDir, "numbered_${System.nanoTime()}.pdf")
        runBlocking { PdfToolsEngine.addPageNumbers(context, Uri.fromFile(plain()), PageNumbersConfig(), numbered) }
        var removed = false
        rule.setContent { MaterialTheme { PageNumbersPdfDialog(Uri.fromFile(numbered), onDismiss = {}, onConfirm = {}, onRemove = { removed = true }) } }
        waitForText("This PDF already has page numbers")
        rule.waitForIdle()
        // On screen, not only in the tree: it once sat above the visible part of the page.
        val notice = rule.onNodeWithText("This PDF already has page numbers").fetchSemanticsNode().boundsInRoot
        assertTrue("notice at ${notice.top}", notice.top >= 0f)
        rule.onNodeWithText("Replace page numbers").assertExists()
        save("page_numbers_existing")
        rule.onNodeWithText("Only remove").performClick()
        rule.onNodeWithText("Remove page numbers").performClick()
        assertTrue(removed)
    }
}
