package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Fill scanned forms on a narrow phone (360dp): the Text | Tick choice under the page is 48dp tall, Save stays on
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
        assertEquals(48f, toggle.height, 0.5f)
        assertTrue("toggle $toggle", toggle.width <= 360f)
        assertEquals(48f, boundsDp("fill_scan_mode_tick").height, 0.5f)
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
}
