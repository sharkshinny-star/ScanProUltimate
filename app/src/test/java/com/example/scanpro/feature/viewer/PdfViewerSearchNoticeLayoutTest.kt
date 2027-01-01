package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Searching a scan with no text layer says so under the top bar instead of a bare "0 matches", and the notice does not
 * squeeze the search field or stretch the 64 dp bar (rendered on a 360 dp phone).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w360dp-h800dp-xxhdpi",
    shadows = [OnePagePdfRenderer::class]
)
class PdfViewerSearchNoticeLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    /** A page with nothing drawn on it: like a scan without OCR, the text stripper reads a blank string. */
    private fun blankPdfUri(): Uri {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("scan-without-text.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    @Test
    fun scanWithoutTextShowsNoticeBelowABoundedTopBar() {
        val uri = blankPdfUri()
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = "Scan.pdf", pdfUri = uri, onBack = {}, onShare = {})
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_search_pdf)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("invoice")
        rule.mainClock.advanceTimeBy(400)
        rule.waitUntil(10_000) {
            rule.mainClock.advanceTimeBy(50)
            runCatching { rule.onNodeWithTag(SEARCH_NOTICE_TAG).assertExists() }.isSuccess
        }

        val expected = ctx.getString(R.string.viewer_search_no_text, ctx.getString(R.string.tools_ocr_title))
        rule.onNodeWithText(expected).assertIsDisplayed()
        // The short red "0 matches" is not shown as well: the notice explains it.
        rule.onNodeWithText(ctx.getString(R.string.viewer_no_matches)).assertDoesNotExist()

        val field = rule.onNodeWithTag(SEARCH_FIELD_TAG).getUnclippedBoundsInRoot()
        val notice = rule.onNodeWithTag(SEARCH_NOTICE_TAG).getUnclippedBoundsInRoot()
        val close = rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_close_search)).getUnclippedBoundsInRoot()
        assertTrue("search field squeezed: $field", field.right - field.left >= 160.dp)
        assertTrue("search field left the 64 dp bar: $field", field.top >= 0.dp && field.bottom <= 64.dp)
        assertTrue("close button left the 64 dp bar: $close", close.bottom <= 64.dp && close.right <= 360.dp)
        assertTrue("notice not under the bar: $notice", notice.top >= 64.dp - 0.5.dp)
        assertTrue("notice escaped the screen width: $notice", notice.left >= 0.dp && notice.right <= 360.dp)
        assertTrue("notice not bounded: $notice", notice.bottom - notice.top <= 64.dp)
    }
}
