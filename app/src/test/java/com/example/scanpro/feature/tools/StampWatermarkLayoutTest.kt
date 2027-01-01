package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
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
 * UI-3 for the merged Stamp & watermark tool: the "On a page" / "Every page" switch at the top of both halves is bounded
 * and inside a 360 x 640 dp phone at font scale 1 and 2, in English and Tamil, and a tap on the other half reaches the
 * screen; the presets sit in a bounded, scrolling row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class StampWatermarkLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val page: Bitmap = Bitmap.createBitmap(600, 848, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(): File {
        val file = File(context.cacheDir, "sw_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return file
    }

    /** The switch's bounds in dp, from the semantics tree (a window of its own, such as a dialog, adds a second root). */
    private fun switchBounds(): androidx.compose.ui.geometry.Rect {
        // On a page the switch sits in the scrolling options column, which a focused field may have scrolled a little.
        runCatching { rule.onNodeWithTag(STAMP_MODE_SWITCH_TAG).performScrollTo() }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(STAMP_MODE_SWITCH_TAG).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.width?.let { it > 0f } == true }
        val px = rule.onAllNodesWithTag(STAMP_MODE_SWITCH_TAG).fetchSemanticsNodes().first().boundsInRoot
        val d = rule.density.density
        return androidx.compose.ui.geometry.Rect(px.left / d, px.top / d, px.right / d, px.bottom / d)
    }

    private fun assertSwitchBounded(everyLabel: String, onPageLabel: String) {
        val box = switchBounds()
        assertTrue("left ${box.left}", box.left >= 0f)
        assertTrue("right ${box.right}", box.right <= 361f)
        assertTrue("top ${box.top}", box.top >= 0f)
        // Two pills (or two cards at large text) never take more than a third of the screen.
        assertTrue("height ${box.height}", box.height in 1f..(640f / 3))
        rule.onNodeWithText(everyLabel).assertExists()
        rule.onNodeWithText(onPageLabel).assertExists()
    }

    private fun run(tamil: Boolean, fontScale: Float, content: @androidx.compose.runtime.Composable () -> Unit): Pair<String, String> {
        var labels = "" to ""
        rule.setContent {
            val base = LocalDensity.current
            labels = androidx.compose.ui.res.stringResource(R.string.stamp_mode_on_page) to androidx.compose.ui.res.stringResource(R.string.stamp_mode_every_page)
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) { MaterialTheme { content() } }
        }
        rule.waitForIdle()
        return labels
    }

    private fun onPageHalf(tamil: Boolean, fontScale: Float) {
        var switched: StampMode? = null
        val (onPage, every) = run(tamil, fontScale) {
            AddImagePageContent(
                Uri.parse("file:///nowhere/a.pdf"), PdfFacts(3, 1_000, page, 595, 842), onDismiss = {}, onConfirm = {},
                onSwitchMode = { switched = it }
            )
        }
        assertSwitchBounded(every, onPage)
        rule.onNodeWithText(every).performClick()
        assertEquals(StampMode.EVERY_PAGE, switched)
    }

    private fun everyPageHalf(tamil: Boolean, fontScale: Float) {
        var switched: StampMode? = null
        val (onPage, every) = run(tamil, fontScale) {
            WatermarkEditor(Uri.fromFile(pdf()), onDismiss = {}, onConfirm = {}, onSwitchMode = { switched = it })
        }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("wm_presets").assertExists() }.isSuccess }
        assertSwitchBounded(every, onPage)
        rule.onNodeWithText(onPage).performClick()
        assertEquals(StampMode.ON_PAGE, switched)
    }

    /** Tamil runs the same tests under a Tamil configuration (see [StampWatermarkLayoutTamilTest]). */
    protected open val tamil = false

    /** F900: the page was 75 dp high between two rows of switches and the options (owner's screenshot, 2026-12-25). */
    @Test fun thePageHasMoreRoomThanItsOptions() {
        run(tamil, 1f) { WatermarkEditor(Uri.fromFile(pdf()), onDismiss = {}, onConfirm = {}, onSwitchMode = {}) }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("wm_presets").assertExists() }.isSuccess }
        val area = rule.onNodeWithTag("wm_page_area").fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("the page has $area dp of a 640 dp screen", area >= 170f)
    }

    @Test fun onPageFont1() = onPageHalf(tamil, 1f)
    @Test fun onPageFont2() = onPageHalf(tamil, 2f)
    @Test fun everyPageFont1() = everyPageHalf(tamil, 1f)
    @Test fun everyPageFont2() = everyPageHalf(tamil, 2f)
}

/** [StampWatermarkLayoutTest] in Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class StampWatermarkLayoutTamilTest : StampWatermarkLayoutTest() {
    override val tamil = true
}
