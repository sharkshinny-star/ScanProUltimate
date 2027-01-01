package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * tools-pdf-pages-3: on a PDF that already carries a ScanPro watermark, the Watermark editor offers "Replace the
 * watermark already on this PDF" as a bounded 48 dp row in its bottom bar, on by default, on a 360 dp phone at 2x font,
 * and the config it sends asks for the replace. A PDF without one shows no row and never asks for it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class WatermarkReplaceLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun plain(): File {
        val file = File(context.cacheDir, "wm_plain_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body"); cs.endText() }
            }
            doc.save(file)
        }
        return file
    }

    private fun show(uri: Uri, onConfirm: (WatermarkConfig) -> Unit) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
            MaterialTheme { WatermarkEditor(uri, onDismiss = {}, onConfirm = onConfirm) }
        }
    }

    @Test fun watermarkedPdfOffersABoundedReplaceRowThatIsOnByDefault() {
        val marked = File(context.cacheDir, "wm_marked_${System.nanoTime()}.pdf")
        runBlocking { PdfToolsEngine.watermarkPdf(context, Uri.fromFile(plain()), WatermarkConfig("DRAFT"), marked) }
        var sent: WatermarkConfig? = null
        show(Uri.fromFile(marked)) { sent = it }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("wm_replace_row").assertExists() }.isSuccess }

        val row = rule.onNodeWithTag("wm_replace_row").assertIsOn().getBoundsInRoot()
        // The editor is a full-screen dialog on a 360 x 740 dp window.
        val screenW = 360.dp
        val screenH = 740.dp
        assertTrue("row height ${row.bottom - row.top}", row.bottom - row.top >= 48.dp)
        assertTrue("row left ${row.left}", row.left >= 0.dp)
        assertTrue("row right ${row.right} > $screenW", row.right <= screenW + 1.dp)
        assertTrue("row bottom ${row.bottom} > $screenH", row.bottom <= screenH + 1.dp)
        assertTrue("row top ${row.top}", row.top >= 0.dp)
        // Bounded: a long label at 2x font wraps inside the row instead of taking the whole screen.
        assertTrue("row height ${row.bottom - row.top}", row.bottom - row.top < screenH / 3)

        rule.onNodeWithText("Add Watermark").performClick()
        assertEquals(true, sent?.replaceExisting)

        rule.onNodeWithTag("wm_replace_row").performClick().assertIsOff()
        rule.onNodeWithText("Add Watermark").performClick()
        assertEquals(false, sent?.replaceExisting)
    }

    @Test fun plainPdfShowsNoReplaceRow() {
        var sent: WatermarkConfig? = null
        show(Uri.fromFile(plain())) { sent = it }
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle()
        rule.onNodeWithTag("wm_replace_row").assertDoesNotExist()
        rule.onNodeWithText("Add Watermark").performClick()
        assertEquals(false, sent?.replaceExisting)
    }
}
