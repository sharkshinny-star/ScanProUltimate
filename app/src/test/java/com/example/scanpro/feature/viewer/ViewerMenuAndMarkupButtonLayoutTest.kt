package com.example.scanpro.feature.viewer

import org.junit.Assert.assertFalse
import org.robolectric.util.ReflectionHelpers
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.platform.ViewRootForTest
import android.view.View
import android.view.KeyEvent
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

/**
 * UX audit 2026-12-19, item 8: in the real viewer on a 360 x 640 dp phone (normal and 200 % text, English and Tamil)
 * the way into markup is a button with its name on it, 56 dp tall and wholly on screen; the menu no longer repeats
 * Mark up; Keep screen on is a switch that says on or off; and the tools sit under one heading.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class ViewerMenuAndMarkupButtonLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun show(fontScale: Float) {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("contract.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    PdfViewerScreen(title = "contract.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, onOpenTool = {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun check(fontScale: Float) {
        show(fontScale)
        val markUp = ctx.getString(R.string.viewer_mk_edit)
        // The button: its name on it, 56 dp tall, wider than a bare icon, wholly on screen.
        val fab = rule.onNodeWithTag(MARKUP_FAB_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        // Material reads the button out by its icon's description; its drawn label makes it wider than a bare 56 dp icon.
        rule.onNode(hasContentDescription(markUp) and hasTestTag(MARKUP_FAB_TAG)).assertIsDisplayed()
        assertEquals("button height at x$fontScale", 56f, (fab.bottom - fab.top).value, 0.6f)
        assertTrue("button ${fab.right - fab.left} wide", fab.right - fab.left > 80.dp)
        assertTrue("button $fab on screen", fab.left >= 0.dp && fab.right <= 360.5.dp && fab.bottom <= 640.5.dp && fab.top >= 0.dp)

        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
        // Mark up is only the button. Zoom in is here for whoever cannot pinch or double tap: a row like the others.
        rule.onAllNodes(hasText(markUp) and hasClickAction()).assertCountEquals(0)
        val zoom = rule.onNodeWithText(ctx.getString(R.string.viewer_zoom_in)).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("zoom row $zoom on screen", zoom.left >= 0.dp && zoom.right <= 360.5.dp && zoom.bottom - zoom.top >= 48.dp)
        // Keep screen on: a switch row of 48 dp at least, inside the screen, that turns on with a tap and stays open.
        val keep = rule.onNodeWithTag(KEEP_SCREEN_ON_TAG)
        val row = keep.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("row ${row.bottom - row.top} tall", row.bottom - row.top >= 48.dp)
        assertTrue("row $row on screen", row.left >= 0.dp && row.right <= 360.5.dp)
        keep.assertIsOff()
        keep.performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(KEEP_SCREEN_ON_TAG).assertIsOn()
        // The tools come under their heading, and Print after them.
        val heading = rule.onNodeWithText(ctx.getString(R.string.lib_quick_pdf_tools)).getUnclippedBoundsInRoot()
        val sign = rule.onNodeWithText(ctx.getString(R.string.tools_card_sign)).getUnclippedBoundsInRoot()
        assertTrue("heading above the tools", heading.bottom <= sign.top + 1.dp && heading.top >= row.bottom - 1.dp)
        assertTrue("tool row ${sign.right} on screen", sign.right <= 360.5.dp)
    }

    @Test fun english() = check(1f)

    @Test fun englishAt200PercentText() = check(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil() = check(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilAt200PercentText() = check(2f)

    private fun pageActions() = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.CustomActions))
        .fetchSemanticsNodes().flatMap { it.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions] }

    @Test fun theMenuZoomsInAndResetsTheZoom() {
        show(1f)
        val zoomIn = ctx.getString(R.string.viewer_zoom_in)
        val reset = ctx.getString(R.string.viewer_reset_zoom)
        rule.waitUntil(10_000) { pageActions().any { it.label == zoomIn } }
        fun choose(label: String) {
            rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
            rule.onNodeWithText(label).performClick()
            rule.waitForIdle()
        }
        choose(zoomIn)
        assertTrue(pageActions().any { it.label == reset })
        choose(reset)
        assertTrue(pageActions().any { it.label == zoomIn })
    }

    @Test fun ctrlWithPlusMinusAndZeroZooms() {
        fun key(code: Int, meta: Int = KeyEvent.META_CTRL_ON, action: Int = KeyEvent.ACTION_DOWN) = KeyEvent(0L, 0L, action, code, 0, meta)
        assertEquals(1.25f, zoomForKey(key(KeyEvent.KEYCODE_EQUALS), 1f))
        assertEquals(1.25f, zoomForKey(key(KeyEvent.KEYCODE_PLUS), 1f))
        assertEquals(3.5f, zoomForKey(key(KeyEvent.KEYCODE_NUMPAD_ADD), 3.4f))
        assertEquals(1.6f, zoomForKey(key(KeyEvent.KEYCODE_MINUS), 2f)!!, 0.001f)
        assertEquals(1f, zoomForKey(key(KeyEvent.KEYCODE_MINUS), 1.1f))
        assertEquals(1f, zoomForKey(key(KeyEvent.KEYCODE_0), 3f))
        assertEquals("without Ctrl it is a typed character", null, zoomForKey(key(KeyEvent.KEYCODE_MINUS, meta = 0), 2f))
        assertEquals(null, zoomForKey(key(KeyEvent.KEYCODE_0, action = KeyEvent.ACTION_UP), 2f))
        assertEquals(null, zoomForKey(key(KeyEvent.KEYCODE_A), 2f))
    }

    /** The real path of a key press that nothing on screen has taken, with nothing focused. */
    @Test fun ctrlPlusReachesTheViewer() {
        show(1f)
        val view = (rule.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val zoomIn = ctx.getString(R.string.viewer_zoom_in)
        val reset = ctx.getString(R.string.viewer_reset_zoom)
        rule.waitUntil(10_000) { pageActions().any { it.label == zoomIn } }
        fun press(code: Int) {
            // What the window does with a key: the views first, then whoever listens for the keys they leave.
            rule.runOnIdle {
                val root = view.rootView
                val event = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, 0, KeyEvent.META_CTRL_ON)
                assertFalse("nothing on screen takes it", root.dispatchKeyEvent(event))
                ReflectionHelpers.callInstanceMethod<Any?>(
                    View::class.java, root, "dispatchUnhandledKeyEvent", ReflectionHelpers.ClassParameter.from(KeyEvent::class.java, event)
                )
            }
            rule.waitForIdle()
        }
        press(KeyEvent.KEYCODE_EQUALS)
        assertTrue("zoomed in", pageActions().any { it.label == reset })
        press(KeyEvent.KEYCODE_0)
        assertTrue("back at fit", pageActions().any { it.label == zoomIn })
    }

    /** TalkBack can neither pinch nor double tap: zoom is an action on the pages as well. */
    @Test fun zoomIsAnAccessibilityActionThatTurnsIntoResetZoom() {
        show(1f)
        val zoomIn = ctx.getString(R.string.viewer_zoom_in)
        val reset = ctx.getString(R.string.viewer_reset_zoom)
        val width = { rule.onNodeWithTag(VIEWER_PAGES_TAG).fetchSemanticsNode().boundsInWindow }
        rule.waitUntil(10_000) { pageActions().any { it.label == zoomIn } }
        rule.runOnIdle { pageActions().single { it.label == zoomIn }.action() }
        rule.waitForIdle()
        assertTrue("zoomed in ${width()}", pageActions().none { it.label == zoomIn })
        rule.runOnIdle { pageActions().single { it.label == reset }.action() }
        rule.waitForIdle()
        assertTrue(pageActions().any { it.label == zoomIn } && pageActions().none { it.label == reset })
    }
}
