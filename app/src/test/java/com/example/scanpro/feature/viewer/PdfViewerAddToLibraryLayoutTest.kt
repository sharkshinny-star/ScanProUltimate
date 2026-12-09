package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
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
                        onProtect = if (withTools) ({}) else null,
                        onCompress = if (withTools) ({}) else null,
                        onAddToLibrary = onAddToLibrary
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun addToLibraryActionFitsInTopBarAt360dpAndDoubleFont() {
        show(dark = true, fontScale = 2f, onAddToLibrary = {})
        val addLabel = ctx.getString(R.string.viewer_add_to_library)
        val addNode = rule.onNodeWithContentDescription(addLabel)
        addNode.assertIsDisplayed()
        addNode.assertIsEnabled()

        val bounds = addNode.getUnclippedBoundsInRoot()
        assertTrue("top bar action $bounds escaped left edge", bounds.left >= 0.dp)
        assertTrue("top bar action $bounds escaped 360 dp right edge", bounds.right <= 360.dp)
        assertTrue("top bar action $bounds escaped top bar height", bounds.top >= 0.dp && bounds.bottom <= 80.dp)
        assertTrue("touch target width ${bounds.right - bounds.left}", (bounds.right - bounds.left) >= 48.dp)
        assertTrue("touch target height ${bounds.bottom - bounds.top}", (bounds.bottom - bounds.top) >= 48.dp)

        // All companion top bar icons stay inside the 360 dp width without clipping or overlap.
        val searchBounds = rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_search_pdf)).getUnclippedBoundsInRoot()
        val shareBounds = rule.onNodeWithContentDescription(ctx.getString(R.string.common_share)).getUnclippedBoundsInRoot()
        val moreBounds = rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).getUnclippedBoundsInRoot()
        assertTrue("add button $bounds overlaps search $searchBounds", bounds.right <= searchBounds.left + 0.5.dp)
        assertTrue("more button $moreBounds escaped 360 dp width", moreBounds.right <= 360.dp)
        assertTrue("share button $shareBounds escaped 360 dp width", shareBounds.right <= moreBounds.left + 0.5.dp)
    }

    @Test
    fun addToLibraryAlsoAppearsInMenuAndTriggersOnce() {
        var calls = 0
        show(dark = false, fontScale = 1f, onAddToLibrary = { calls++ })

        // Wait for the PDF to finish loading so the top-bar action is enabled.
        val addLabel = ctx.getString(R.string.viewer_add_to_library)
        rule.waitUntil(5_000) {
            runCatching { rule.onNodeWithContentDescription(addLabel).assertIsEnabled() }.isSuccess
        }

        // Open the overflow menu to verify the labelled menu item bounds as well.
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
        val menuItem = rule.onNodeWithText(addLabel)
        menuItem.assertIsDisplayed()
        val menuBounds = menuItem.getUnclippedBoundsInRoot()
        assertTrue("menu item $menuBounds outside 360 dp width", menuBounds.left >= 0.dp && menuBounds.right <= 360.dp)

        // Tap the menu item once: callback runs once, and subsequent taps do not re-trigger.
        menuItem.performClick()
        rule.waitForIdle()
        assertEquals(1, calls)

        val topBarAdd = rule.onNodeWithContentDescription(addLabel)
        topBarAdd.assertIsNotEnabled()
        topBarAdd.performClick()
        rule.waitForIdle()
        assertEquals(1, calls)
    }

    @Test
    fun addToLibraryIsHiddenWhenViewerIsNotExternal() {
        show(dark = false, fontScale = 1f, onAddToLibrary = null)
        val addLabel = ctx.getString(R.string.viewer_add_to_library)
        rule.onNodeWithContentDescription(addLabel).assertDoesNotExist()
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(addLabel).assertDoesNotExist()
    }

    /** Audit row 21: the menu follows the document screen's order: the file, then moving around it, then output. */
    @Test
    fun menuOrderMatchesTheDocumentScreen() {
        show(dark = false, fontScale = 1f, onAddToLibrary = {}, withTools = true)
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
        val tops = listOf(
            R.string.viewer_add_to_library, R.string.viewer_zoom_in, R.string.viewer_compress_pdf,
            R.string.viewer_protect_with_password, R.string.viewer_print_save_as_pdf
        ).map { rule.onNodeWithText(ctx.getString(it)).getUnclippedBoundsInRoot().top }
        assertEquals("menu order $tops", tops.sorted(), tops)
    }
}

/** Robolectric's PdfRenderer reports 0 pages; expose 1 page so TopAppBar renders title + subtitle + actions. */
@Suppress("unused")
@Implements(android.graphics.pdf.PdfRenderer::class)
class OnePagePdfRenderer {
    @Implementation
    fun getPageCount(): Int = 1
}
