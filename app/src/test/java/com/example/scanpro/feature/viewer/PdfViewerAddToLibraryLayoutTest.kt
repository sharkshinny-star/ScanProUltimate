package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * R95 (1): renders the real [PdfViewerScreen] with the "Add to library" action at phone width (360 dp),
 * checks bounds and touch-target size at 1x and 2x font, and verifies one-shot invocation.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w360dp-h800dp-xxhdpi",
    shadows = [OnePagePdfRenderer::class]
)
class PdfViewerAddToLibraryLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun samplePdfUri(): Uri {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("external-sample.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun show(
        dark: Boolean = false,
        fontScale: Float = 1f,
        onAddToLibrary: (() -> Unit)?,
        withTools: Boolean = false
    ) {
        val uri = samplePdfUri()
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                    PdfViewerScreen(
                        title = "Very_Long_External_Invoice_Statement_2026_Final.pdf",
                        pdfUri = uri,
                        onBack = {},
                        onShare = {},
                        onOpenTool = if (withTools) ({}) else null,
                        onAddToLibrary = onAddToLibrary
                    )
                }
            }
        }
        rule.awaitViewerBar()
    }

    @Test
    fun theLineUnderTheBarFitsAt360dpAndDoubleFont() {
        show(dark = true, fontScale = 2f, onAddToLibrary = {})
        val add = rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_add_to_library))
        add.assertIsDisplayed()
        add.assertIsEnabled()
        val bounds = add.getUnclippedBoundsInRoot()
        assertTrue("Add $bounds is on screen", bounds.left >= 0.dp && bounds.right <= 360.5.dp)
        assertTrue("touch target ${bounds.right - bounds.left} x ${bounds.bottom - bounds.top}", bounds.right - bounds.left >= 48.dp && bounds.bottom - bounds.top >= 48.dp)
        val line = rule.onNodeWithText(ctx.getString(R.string.viewer_not_in_library)).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the words $line end before the button $bounds", line.right <= bounds.left + 0.5.dp && line.left >= 0.dp)
        // Under the name, which keeps the bar's width now that Add is not in it; Search and More stay in the bar.
        val title = rule.onNodeWithTag(VIEWER_TITLE_TAG).getUnclippedBoundsInRoot()
        assertTrue("the line $line is under the name $title", line.top >= title.bottom - 1.dp)
        val search = rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_search_pdf)).getUnclippedBoundsInRoot()
        val more = rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).getUnclippedBoundsInRoot()
        assertTrue("the name $title ends before Search $search", title.right <= search.left + 0.5.dp)
        assertTrue("More $more is on screen", more.right <= 360.5.dp && search.right <= more.left + 0.5.dp)
        assertTrue("the name has most of the bar: ${title.right - title.left}", title.right - title.left >= 190.dp)
    }

    /** F827 (owner, 2026-12-25): the app's near-white background round the page passed for more paper. */
    @Test
    fun thePageRunsEdgeToEdgeOnADarkDeskInTheLightTheme() {
        show(dark = false, onAddToLibrary = null)
        val picture = rule.onRoot().captureToImage().asAndroidBitmap()
        val desk = ViewerDesk.toArgb()
        // Down the very edge of the screen: the desk, the page's white for its whole height, the desk again.
        val edge = (0 until picture.height).map { picture.getPixel(1, it) }
        val top = edge.indexOf(desk)
        assertTrue("there is desk over the page", top >= 0)
        val paper = edge.drop(top).dropWhile { it == desk }.takeWhile { it != desk }.size
        assertTrue("the page is as wide as the screen: $paper px of white at its edge", paper > picture.width)
        assertEquals("the desk goes on under the page", desk, edge[top + edge.drop(top).takeWhile { it == desk }.size + paper + 10])
    }

    @Test
    fun addTriggersOnce() {
        var calls = 0
        show(onAddToLibrary = { calls++ })
        val addLabel = ctx.getString(R.string.viewer_add_to_library)
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithContentDescription(addLabel).assertIsEnabled() }.isSuccess }
        rule.onNodeWithContentDescription(addLabel).performClick()
        rule.waitForIdle()
        assertEquals(1, calls)
        val again = rule.onNodeWithContentDescription(addLabel)
        again.assertIsNotEnabled()
        again.performClick()
        rule.waitForIdle()
        assertEquals(1, calls)
    }

    @Test
    fun addToLibraryIsHiddenWhenViewerIsNotExternal() {
        show(onAddToLibrary = null)
        rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_add_to_library)).assertDoesNotExist()
        rule.onNodeWithText(ctx.getString(R.string.viewer_not_in_library)).assertDoesNotExist()
    }

    @Test
    fun theMenuIsForMovingAroundThePdf() {
        show(onAddToLibrary = {}, withTools = true)
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ctx.getString(R.string.viewer_add_to_library)).assertDoesNotExist()
        val tops = listOf(R.string.viewer_zoom_in, R.string.viewer_keep_screen_on).map { rule.onNodeWithText(ctx.getString(it)).getUnclippedBoundsInRoot().top }
        assertEquals("menu order $tops", tops.sorted(), tops)
        for (gone in listOf(R.string.viewer_compress_pdf, R.string.viewer_protect_with_password, R.string.viewer_print_save_as_pdf)) {
            rule.onNodeWithText(ctx.getString(gone)).assertDoesNotExist()
        }
    }
}

/**
 * Waits until the PDF is open: the viewer opens it on Dispatchers.IO, which waitForIdle knows nothing about, so on a
 * busy machine (or in the first test of a run) the bottom bar was looked for before there was a page.
 */
fun ComposeTestRule.awaitViewerBar() {
    waitUntil(20_000) { onAllNodesWithTag(VIEWER_BAR_TAG).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/** Robolectric's PdfRenderer reports 0 pages; expose 1 page so TopAppBar renders title + subtitle + actions. */
@Suppress("unused")
@Implements(android.graphics.pdf.PdfRenderer::class)
class OnePagePdfRenderer {
    @Implementation
    fun getPageCount(): Int = 1
}
