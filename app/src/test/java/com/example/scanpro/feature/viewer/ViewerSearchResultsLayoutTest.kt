package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI-3 for E17 at 360 x 640 dp, text scale 1 and 2, English and Tamil: the real viewer searched for a word found three
 * times on one page. The field stays in the 64 dp bar and keeps its width, "1 of 3" with Show all sits under the bar,
 * and the results sheet lists each place (48 dp rows); picking the second goes to it ("2 of 3").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class ViewerSearchResultsLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun pdfUri(): Uri {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("invoice.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also { doc.addPage(it) }
            PDPageContentStream(doc, page).use {
                it.beginText()
                it.setFont(PDType1Font.HELVETICA, 12f)
                it.newLineAtOffset(50f, 700f)
                it.showText("The invoice number is 4471. Pay the invoice by March. Keep this invoice.")
                it.endText()
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun check(fontScale: Float) {
        val uri = pdfUri()
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    PdfViewerScreen(title = "Invoice.pdf", pdfUri = uri, onBack = {}, onShare = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_search_pdf)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("invoice")
        rule.mainClock.advanceTimeBy(400)
        rule.waitUntil(15_000) {
            rule.mainClock.advanceTimeBy(50)
            runCatching { rule.onNodeWithTag(SEARCH_RESULTS_ROW_TAG).assertExists() }.isSuccess
        }
        rule.onNodeWithText(ctx.getString(R.string.viewer_search_position, 1, 3)).assertIsDisplayed()

        val field = rule.onNodeWithTag(SEARCH_FIELD_TAG).getUnclippedBoundsInRoot()
        val row = rule.onNodeWithTag(SEARCH_RESULTS_ROW_TAG).getUnclippedBoundsInRoot()
        val close = rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_close_search)).getUnclippedBoundsInRoot()
        assertTrue("search field squeezed: $field", field.right - field.left >= 140.dp)
        assertTrue("search field left the 64 dp bar: $field", field.top >= 0.dp && field.bottom <= 64.dp)
        assertTrue("close button off screen: $close", close.bottom <= 64.dp && close.right <= 360.dp)
        assertTrue("results row not under the bar: $row", row.top >= 64.dp - 0.5.dp)
        assertTrue("results row escaped the width: $row", row.left >= 0.dp && row.right <= 360.dp)
        assertTrue("results row not bounded: $row", row.bottom - row.top <= 120.dp)

        rule.onNodeWithText(ctx.getString(R.string.viewer_search_show_all)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SEARCH_RESULTS_SHEET_TAG).assertExists()
        for (i in 0 until 3) rule.onNodeWithTag(searchResultTag(i)).assertExists().assertHeightIsAtLeast(48.dp)
        val first = rule.onNodeWithTag(searchResultTag(0)).getUnclippedBoundsInRoot()
        assertTrue("result row escaped the width: $first", first.left >= 0.dp && first.right <= 360.dp)
        rule.onNodeWithTag(searchResultTag(1)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SEARCH_RESULTS_SHEET_TAG).assertDoesNotExist()
        rule.onNodeWithText(ctx.getString(R.string.viewer_search_position, 2, 3)).assertIsDisplayed()
    }

    @Test fun `english scale 1`() = check(1f)
    @Test fun `english scale 2`() = check(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 1`() = check(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 2`() = check(2f)
}
