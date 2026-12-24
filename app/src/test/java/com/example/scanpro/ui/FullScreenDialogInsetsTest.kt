package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.CropEditorDialog
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.feature.document.PAGE_PREVIEW_STRIP_TAG
import com.example.scanpro.feature.document.PagePreviewDialog
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.example.scanpro.feature.tools.image.ExtractImagesPicker
import com.example.scanpro.feature.tools.image.ExtractPreview
import com.example.scanpro.feature.tools.image.PdfPagesForImages
import com.example.scanpro.imaging.PdfCleanupTools.ExtractedImage
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R98-a: on a phone lying on its side, the full-screen crop editor, page preview, signature pad and picture pickers keep
 * Back and their other edge controls clear of navigation buttons (48 dp) and of a camera cut-out (32 dp) at either side,
 * while the panel behind a bottom bar still reaches the edge. The insets are handed over by the test, not by a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w804dp-h360dp-land-xhdpi", shadows = [ThreePagePdfRenderer::class])
internal class FullScreenDialogInsetsTest {
    @get:Rule val rule = Sweep.newRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val samples = Sweep.samples()

    private fun show(content: @Composable () -> Unit) {
        Sweep.edgeToEdge(rule)
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { content() } }
        Sweep.settle(rule)
    }

    private fun SemanticsNodeInteraction.dp(): Rect = fetchSemanticsNode().boundsInRoot.let { b ->
        val d = rule.density.density
        Rect(b.left / d, b.top / d, b.right / d, b.bottom / d)
    }

    private fun back() = rule.onNodeWithContentDescription(app.getString(R.string.common_back))
    private fun button(text: String) = rule.onNode(hasText(text, substring = true) and hasClickAction())

    private fun atLeast(what: String, min: Float, actual: Float) = assertTrue("$what at $actual dp, expected at least $min", actual >= min - 0.5f)
    private fun atMost(what: String, max: Float, actual: Float) = assertTrue("$what at $actual dp, expected at most $max", actual <= max + 0.5f)

    /** The window [node] is in has its bottom panel's colour in both bottom corners, so the panel spans the whole width. */
    private fun assertPanelReachesBothEdges(node: SemanticsNodeInteraction) {
        val view = (node.fetchSemanticsNode().root as ViewRootForTest).view
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(picture)) }
        val y = picture.height - 3
        val (left, middle, right) = listOf(2, picture.width / 2, picture.width - 3).map { picture.getPixel(it, y) }
        val above = picture.getPixel(2, picture.height / 2)
        assertTrue("the panel has a colour of its own", middle != above)
        assertEquals("panel at the left edge", middle, left)
        assertEquals("panel at the right edge", middle, right)
    }

    private fun showCrop() = show {
        CropEditorDialog(
            sourcePath = samples.pageFiles[0].path,
            initial = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f)),
            onDismiss = {}, onConfirm = {}, pageIndex = 0, pageCount = 1
        )
    }

    private fun showPreview() = show { PagePreviewDialog(pages = samples.document.pages, index = 0, onDismiss = {}, onCrop = {}, onPage = {}) }

    private fun showPicker() = show {
        ExtractImagesPicker(
            uri = Uri.EMPTY, preview = ExtractPreview(samples.pageFiles[0].parentFile!!, samples.pageFiles.mapIndexed { i, f -> ExtractedImage(f, i + 1) }),
            selected = setOf(0), onLoaded = {}, onSelectedChange = {}, onDismiss = {}
        )
    }

    @Test fun cropEditorClearsBothSides() {
        showCrop()
        Sweep.applyInsets(rule, 24, 0, cutoutLeft = 32)
        atLeast("Back beside a cut-out", 32f, back().dp().left)
        Sweep.applyInsets(rule, 24, 0, navLeft = 48)
        atLeast("Back beside the buttons", 48f, back().dp().left)
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 32)
        atMost("Done", 756f, button(app.getString(R.string.common_done)).dp().right)
        assertPanelReachesBothEdges(back())
    }

    @Test fun pagePreviewClearsBothSides() {
        showPreview()
        Sweep.applyInsets(rule, 24, 0, cutoutLeft = 32)
        atLeast("Back beside a cut-out", 32f, back().dp().left)
        Sweep.applyInsets(rule, 24, 0, navLeft = 48)
        atLeast("Back beside the buttons", 48f, back().dp().left)
        atLeast("page strip beside the buttons", 48f, rule.onNodeWithTag(PAGE_PREVIEW_STRIP_TAG).dp().left)
        assertPanelReachesBothEdges(back())
    }

    @Test fun signaturePadClearsACutOut() {
        show { SignaturePadDialog(onDismiss = {}, onConfirm = { _, _ -> }) }
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 32)
        atLeast("Back beside a cut-out", 32f, back().dp().left)
    }

    @Test fun picturePickerAndItsViewerClearBothSides() {
        showPicker()
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 32)
        atMost("Select all", 756f, button(app.getString(R.string.cvt_ximg_select_all)).dp().right)
        atLeast("Back beside a cut-out", 32f, back().dp().left)
        val done = button(app.resources.getQuantityString(R.plurals.cvt_ximg_pick_done, 1, 1)).dp()
        atLeast("the bottom button", 48f, done.left)
        atMost("the bottom button", 740f, done.right)
        assertPanelReachesBothEdges(back())

        rule.onAllNodes(hasContentDescription(app.getString(R.string.cvt_ximg_view_larger))).onFirst().performClick()
        Sweep.settle(rule)
        Sweep.applyInsets(rule, 24, 0, navLeft = 48)
        val viewerBack = rule.onAllNodes(hasContentDescription(app.getString(R.string.common_back))).onLast()
        atLeast("the viewer's Back beside the buttons", 48f, viewerBack.dp().left)
        assertPanelReachesBothEdges(viewerBack)
    }

    @Test fun pdfPagesButtonClearsACutOut() {
        PDFBoxResourceLoader.init(app)
        val pdf = File(app.cacheDir, "three.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(pdf) }
        show { PdfPagesForImages(Uri.fromFile(pdf), "three.pdf", dirFor = { app.cacheDir }, onDismiss = {}, onPages = { _, _ -> }) }
        rule.waitUntil(30_000) { rule.onAllNodes(hasTestTag("pdf_pages_add")).fetchSemanticsNodes().isNotEmpty() }
        Sweep.applyInsets(rule, 24, 0, navRight = 48, cutoutLeft = 32)
        val add = rule.onNodeWithTag("pdf_pages_add").dp()
        atLeast("the bottom button", 48f, add.left)
        atMost("the bottom button", 740f, add.right)
    }

    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    @Test fun uprightBackStaysWhereItWas() {
        showCrop()
        Sweep.applyInsets(rule, 24, 48)
        val b = back().dp()
        // The row's 12 and 8 dp, and 4 dp more to the button inside its 48 dp touch area; the status bar is 24 dp.
        assertEquals(16f, b.left, 0.5f)
        assertEquals(36f, b.top, 0.5f)
    }
}
