package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanToolsTest
import com.example.scanpro.imaging.SyntheticPages
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Fill scanned forms on a narrow phone (360dp): the mode cards under the page are 72dp tall, Save stays on
 * screen, and in Tick mode a tap where no place was found adds a square tick there (a box the detector missed).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class FillScanEditorLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var vm: FillScanViewModel? = null

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() { vm?.close() }

    private fun boundsDp(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let {
        val d = rule.density.density
        Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
    }

    @Test fun tickAtIsSquareInPointsCentredAndKeptOnThePage() {
        val (l, t, r, b) = tickAt(0.5f, 0.5f, 595f, 842f)
        val side = PdfFillScanTools.FREE_TEXT_PT * 1.2f
        assertEquals(side, (r - l) * 595f, 0.01f)
        assertEquals(side, (b - t) * 842f, 0.01f)
        assertEquals(0.5f, (l + r) / 2f, 0.0001f)
        assertEquals(0.5f, (t + b) / 2f, 0.0001f)
        val corner = tickAt(0f, 1f, 595f, 842f)
        assertEquals(0f, corner[0], 0.0001f)
        assertEquals(1f, corner[3], 0.0001f)
        assertEquals(side, (corner[2] - corner[0]) * 595f, 0.01f)
        assertEquals(side, (corner[3] - corner[1]) * 842f, 0.01f)
    }

    @Test fun tickModeToggleIsBoundedAndATapAddsATick() {
        val file = File(context.cacheDir, "fillscan_layout_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        val model = FillScanViewModel(context, SavedStateHandle()).also { vm = it }
        model.open(Uri.fromFile(file))
        val blank = AnnotatePageImages { _, _ -> SyntheticPages.Page(PdfFillScanToolsTest.W, PdfFillScanToolsTest.H).bitmap() }
        rule.setContent { MaterialTheme { FillScanEditor(model, onDismiss = {}, onConfirm = { _, _ -> }, images = blank) } }
        rule.waitUntil(60_000) { model.state.value.pageSizes.isNotEmpty() && model.state.value.fields[0] != null }
        rule.waitForIdle()

        val toggle = boundsDp("fill_scan_mode")
        assertEquals(80f, toggle.height, 0.5f)
        assertTrue("toggle $toggle", toggle.width <= 360f)
        assertEquals(72f, boundsDp("fill_scan_mode_tick").height, 0.5f)
        val save = boundsDp("fill_scan_save")
        assertTrue("save $save on screen below the toggle", save.bottom <= 740f && save.top >= toggle.bottom - 0.5f)
        assertTrue("page above the toggle", boundsDp("fill_scan_page").bottom <= toggle.top + 0.5f)

        rule.onNodeWithTag("fill_scan_mode_tick").performClick()
        rule.onNodeWithTag("fill_scan_page").performTouchInput {
            val fitW = minOf(width.toFloat(), height * 595f / 842f)
            val fitH = fitW * 842f / 595f
            click(Offset((width - fitW) / 2f + 0.5f * fitW, (height - fitH) / 2f + 0.5f * fitH))
        }
        rule.waitForIdle()
        val entry = model.state.value.entries.single()
        assertTrue(entry.tick)
        assertEquals(0.5f, (entry.left + entry.right) / 2f, 0.02f)
        assertEquals(0.5f, (entry.top + entry.bottom) / 2f, 0.02f)
        // No text bar opened: the tick is placed straight away.
        rule.onNodeWithTag("fill_scan_field").assertDoesNotExist()
    }

    /** Opens the typing row with a Hindi word in it; returns the field's height and its text line's height, in dp. */
    private fun typingRow(fontScale: Float): Pair<Float, Float> {
        RuntimeEnvironment.setFontScale(fontScale)
        val file = File(context.cacheDir, "fillscan_typing_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        val model = FillScanViewModel(context, SavedStateHandle()).also { vm = it }
        model.open(Uri.fromFile(file))
        val blank = AnnotatePageImages { _, _ -> SyntheticPages.Page(PdfFillScanToolsTest.W, PdfFillScanToolsTest.H).bitmap() }
        rule.setContent { MaterialTheme { FillScanEditor(model, onDismiss = {}, onConfirm = { _, _ -> }, images = blank) } }
        rule.waitUntil(60_000) { model.state.value.pageSizes.isNotEmpty() && model.state.value.fields[0] != null }
        rule.waitForIdle()
        rule.onNodeWithTag("fill_scan_page").performTouchInput { click() }
        rule.waitForIdle()
        rule.onNodeWithTag("fill_scan_field").performClick().performTextInput("\u0915\u0941\u0930\u094D\u0938\u0940 gyp")
        rule.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("fill_scan_field").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val done = boundsDp("fill_scan_done")
        assertTrue("done $done on screen", done.right <= 360f && done.bottom <= 740f && done.height >= 47.5f)
        val line = layouts.first().let { it.getLineBottom(0) - it.getLineTop(0) } / rule.density.density
        return boundsDp("fill_scan_field").height to line
    }

    @Test fun typingFieldIsSixtyDpAtNormalText() {
        val (field, line) = typingRow(1f)
        assertEquals(60f, field, 0.5f)
        assertTrue("a line of $line dp in $field dp", field >= line + 32f - 0.5f)
    }

    @Test fun typingFieldGrowsWithTheLargestTextButStaysBounded() {
        val (field, line) = typingRow(2f)
        assertTrue("a line of $line dp in $field dp", field >= line + 32f - 0.5f)
        assertTrue("field is $field dp", field <= 120.5f)
    }
}
