package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.convert.ImagesToPdfDialog
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageMargin
import com.example.scanpro.imaging.PdfToImagesMath
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R205: PDF to images, Images to PDF and Split start on what was chosen the last time they ran, and on their usual
 * defaults when nothing was saved (or the saved value is no longer valid).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class ToolChoicesMemoryTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun pdf(): Uri {
        val file = File(context.cacheDir, "memory_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun picture(): Uri {
        val file = File(context.cacheDir, "memory_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun waitForText(text: String) =
        rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun choice(text: String): SemanticsNodeInteraction = rule.onNode(hasText(text) and hasClickAction())

    private fun tap(node: SemanticsNodeInteraction) {
        runCatching { node.performScrollTo() }
        // By its action, not by a touch: what loads a moment later can move the choices from under the finger (R442).
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun click(text: String) { waitForText(text); tap(choice(text)) }

    private fun assertSelected(text: String, selected: Boolean = true) {
        waitForText(text)
        val count = rule.onAllNodes(hasText(text) and isSelected()).fetchSemanticsNodes().size
        assertEquals("'$text' selected", if (selected) 1 else 0, count)
    }

    private fun press(label: String) {
        val button = hasText(label, substring = true) and hasClickAction() and isEnabled()
        rule.waitUntil(15_000) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        tap(rule.onNode(button))
    }

    /** Shows [page], lets [act] change and run it, then removes and re-adds the page and returns. */
    private fun remount(page: @Composable () -> Unit, act: () -> Unit) {
        var show by mutableStateOf(true)
        rule.setContent { MaterialTheme { if (show) page() } }
        act()
        rule.runOnUiThread { show = false }
        rule.waitForIdle()
        rule.runOnUiThread { show = true }
        rule.waitForIdle()
    }

    private fun openFormat() { waitForText("More options"); tap(rule.onNodeWithText("More options")) }

    @Test fun pdfToImagesKeepsFormatAndResolution() {
        val uri = pdf()
        val export = context.getString(R.string.tools_pdf2img_export_button)
        var got: ImageExportFormat? = null
        remount({ PdfToImagesDialog(uri, onDismiss = {}, onConfirm = { f, _, _ -> got = f }) }) {
            click("300 dpi"); openFormat(); click("PNG"); press(export)
        }
        assertEquals(ImageExportFormat.PNG, got)
        assertSelected("300 dpi")
        openFormat()
        assertSelected("PNG")
    }

    @Test fun imagesToPdfKeepsSizeQualityAndMargin() {
        val uris = listOf(picture())
        val create = context.getString(R.string.tools_img2pdf_create)
        remount({ ImagesToPdfDialog(uris, onDismiss = {}, onConfirm = { _, _, _ -> }) }) {
            click(context.getString(PdfPageSize.A4.labelRes)); click(context.getString(PdfQuality.HIGH.labelRes))
            openFormat(); click(context.getString(R.string.cvt_margin_large)); press(create)
        }
        assertSelected(context.getString(PdfPageSize.A4.labelRes))
        assertSelected(context.getString(PdfQuality.HIGH.labelRes))
        openFormat()
        assertSelected(context.getString(R.string.cvt_margin_large))
    }

    @Test fun splitKeepsItsMode() {
        val uri = pdf()
        val ranges = context.getString(SplitMode.PAGE_RANGES.labelRes)
        remount({ SplitDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) }) {
            click(ranges); press(context.getString(R.string.tools_split_pdf))
        }
        assertSelected(ranges)
    }

    @Test fun clearedPreferencesGiveTheUsualDefaults() {
        val uri = pdf()
        val pics = listOf(picture())
        var which by mutableStateOf(0)
        rule.setContent {
            MaterialTheme {
                when (which) {
                    0 -> PdfToImagesDialog(uri, onDismiss = {}, onConfirm = { _, _, _ -> })
                    1 -> ImagesToPdfDialog(pics, onDismiss = {}, onConfirm = { _, _, _ -> })
                    else -> SplitDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _, _ -> })
                }
            }
        }
        assertSelected("${PdfToImagesMath.DEFAULT_DPI} dpi")
        openFormat(); assertSelected("JPG")
        rule.runOnUiThread { which = 1 }; rule.waitForIdle()
        assertSelected(context.getString(PdfPageSize.AUTO.labelRes))
        assertSelected(context.getString(PdfQuality.BALANCED.labelRes))
        openFormat(); assertSelected(context.getString(R.string.cvt_margin_small))
        rule.runOnUiThread { which = 2 }; rule.waitForIdle()
        assertSelected(context.getString(SplitMode.SINGLE_PAGES.labelRes))
    }

    @Test fun unknownSavedValuesFallBackToTheDefaults() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit()
            .putString(PREF_IMG_EXPORT_FORMAT, "GONE").putInt(PREF_IMG_EXPORT_DPI, 123).putString(PREF_SPLIT_MODE, "GONE").commit()
        assertEquals(ImageExportFormat.JPEG, readToolChoice(context, PREF_IMG_EXPORT_FORMAT, ImageExportFormat.JPEG))
        assertEquals(150, readToolInt(context, PREF_IMG_EXPORT_DPI, PdfToImagesMath.DPI_CHOICES, PdfToImagesMath.DEFAULT_DPI))
        assertEquals(SplitMode.SINGLE_PAGES, readToolChoice(context, PREF_SPLIT_MODE, SplitMode.SINGLE_PAGES))
        assertEquals(ImageMargin.SMALL, readToolChoice(context, PREF_IMG2PDF_MARGIN, ImageMargin.SMALL))
    }
}
