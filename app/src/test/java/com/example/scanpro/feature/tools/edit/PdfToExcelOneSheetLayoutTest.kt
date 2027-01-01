package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.example.scanpro.imaging.TextExportFormat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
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
 * tools-convert-security-4: PDF to Excel offers "All pages on one sheet" for a PDF of several pages. The row is a tap
 * target of bounded height, the page's button stays on screen on a small phone (also at double font size), the choice
 * reaches the tool, and Word and plain text do not show it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class PdfToExcelOneSheetLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences("tools_ui", 0).edit().clear().commit()
    }

    private fun pdf(): Uri {
        val file = File(context.cacheDir, "one_sheet_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(3) { index ->
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f)
                    cs.showText("Statement line on page ${index + 1}, long enough to count as text"); cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun heightDp(node: SemanticsNodeInteraction): Float = node.fetchSemanticsNode().boundsInRoot.height / rule.density.density

    private fun assertOnScreen(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed()
        val bottom = node.fetchSemanticsNode().boundsInRoot.bottom / rule.density.density
        assertTrue("bottom at $bottom dp", bottom <= 640.5f)
    }

    /**
     * The file's own row and the card with the page counts come from two background reads and move the choices down: a tap or a
     * measurement just then hit another place.
     */
    private fun settled() {
        for (words in listOf("Pages with text (copied)", "Now")) {
            rule.waitUntil(15_000) { rule.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        rule.waitForIdle()
    }

    private fun excelRoundTrip() {
        val uri = pdf()
        var asked: Pair<TextExportFormat, Boolean>? = null
        rule.setContent {
            MaterialTheme { PdfToTextDialog(uri, onDismiss = {}, onConfirm = { format, _, one, _ -> asked = format to one }, initialFormat = TextExportFormat.EXCEL) }
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("All tables on one sheet").fetchSemanticsNodes().isNotEmpty() }
        settled()
        val row = rule.onNodeWithTag("pdf2excel_one_sheet")
        row.performScrollTo()
        assertTrue("switch row ${heightDp(row)} dp", heightDp(row) in 47.9f..72f * 2)
        row.performClick()
        rule.waitForIdle()
        row.assertIsOn()
        val button = rule.onNode(hasText("Convert to Excel") and hasClickAction())
        rule.waitUntil(15_000) { runCatching { button.assertIsEnabled() }.isSuccess }
        assertOnScreen(button)
        button.performClick()
        assertEquals(TextExportFormat.EXCEL to true, asked)
    }

    @Test fun excelOffersOneSheetAndPassesItOn() {
        excelRoundTrip()
        val row = rule.onNodeWithTag("pdf2excel_one_sheet")
        assertTrue("switch row ${heightDp(row)} dp", heightDp(row) in 47.9f..72f)
    }

    @Test @Config(fontScale = 2f) fun atDoubleFontSizeTheRowGrowsAndTheButtonStaysOnScreen() = excelRoundTrip()

    @Test fun wordAndPlainTextDoNotShowTheSwitch() {
        val uri = pdf()
        rule.setContent { MaterialTheme { PdfToTextDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _ -> }, initialFormat = TextExportFormat.WORD) } }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Convert to Word").fetchSemanticsNodes().isNotEmpty() }
        settled()
        rule.onNodeWithTag("pdf2excel_one_sheet").assertDoesNotExist()
        rule.onNodeWithText("Plain text", substring = true).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("pdf2excel_one_sheet").assertDoesNotExist()
    }

    /** R156: the PowerPoint card is a bounded tap target, selecting it changes the button, and it reaches the tool. */
    @Test fun powerPointCardIsBoundedSelectableAndPassedOn() {
        val uri = pdf()
        var asked: TextExportFormat? = null
        rule.setContent {
            MaterialTheme { PdfToTextDialog(uri, onDismiss = {}, onConfirm = { format, _, _, _ -> asked = format }, initialFormat = TextExportFormat.WORD) }
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Convert to Word").fetchSemanticsNodes().isNotEmpty() }
        settled()
        val card = rule.onNodeWithText("PowerPoint presentation (.pptx)").performScrollTo()
        val card_h = heightDp(card)
        assertTrue("card height $card_h dp", card_h in 40f..200f)
        card.performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("pdf2excel_one_sheet").assertDoesNotExist()
        val button = rule.onNode(hasText("Convert to PowerPoint") and hasClickAction())
        rule.waitUntil(15_000) { runCatching { button.assertIsEnabled() }.isSuccess }
        assertOnScreen(button)
        button.performClick()
        assertEquals(TextExportFormat.POWERPOINT, asked)
    }
}
