package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.tools.redact.RedactPreviewStep
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
 * Redact areas (owner's report, 2026-12-18): boxes are drawn solid black by default (Peek shows the page through), a
 * drag inside a box moves it rather than drawing another, undo puts it back; and the check-before-saving step fits a
 * 360 dp phone. Stand-in page pictures (PdfRenderer does not run here).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class RedactAreasEditingUiTest {
    @get:Rule val rule = createComposeRule()

    private val white = AnnotatePageImages { _, _ -> Bitmap.createBitmap(707, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
    private val uri = Uri.fromFile(File("unused.pdf"))

    /** The page's colour at ([fx], [fy]) of its width and height, as shown. */
    private fun pixel(fx: Float, fy: Float): Int {
        val map = rule.onNodeWithTag("redact_box_page").captureToImage().toPixelMap()
        val c = map[(fx * map.width).toInt(), (fy * map.height).toInt()]
        return Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    }

    private fun isBlack(c: Int) = Color.red(c) < 16 && Color.green(c) < 16 && Color.blue(c) < 16
    private fun isWhite(c: Int) = Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240

    private fun open() {
        rule.setContent { MaterialTheme { RedactBoxesEditor(uri, onDismiss = {}, onConfirm = { _, _ -> }, images = white, imagePageCount = 2) } }
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("redact_box_page").fetchSemanticsNode() }.isSuccess }
        rule.onNodeWithTag("redact_box_page").performTouchInput { swipe(Offset(width * 0.2f, height * 0.2f), Offset(width * 0.6f, height * 0.5f), 300) }
        rule.waitForIdle()
    }

    @Test fun aBoxIsOpaqueByDefaultAndPeekShowsThePage() {
        open()
        assertTrue("solid black, as saved", isBlack(pixel(0.4f, 0.35f)))
        rule.onNodeWithContentDescription("Peek under the boxes").performClick()
        rule.waitForIdle()
        val peeked = pixel(0.4f, 0.35f)
        assertTrue("see-through while peeking: ${Integer.toHexString(peeked)}", !isBlack(peeked) && !isWhite(peeked))
        rule.onNodeWithContentDescription("Peek under the boxes").performClick()
        rule.waitForIdle()
        assertTrue(isBlack(pixel(0.4f, 0.35f)))
    }

    @Test fun aDragInsideABoxMovesItAndUndoPutsItBack() {
        open()
        rule.onNodeWithText("Redact 1 area").assertExists()
        // From the middle of the box, 0.3 of the page to the right: moved, not a second box.
        rule.onNodeWithTag("redact_box_page").performTouchInput { swipe(Offset(width * 0.4f, height * 0.35f), Offset(width * 0.7f, height * 0.35f), 300) }
        rule.waitForIdle()
        rule.onNodeWithText("Redact 1 area").assertExists()
        assertTrue("left part uncovered", isWhite(pixel(0.3f, 0.35f)))
        assertTrue("now covers the right", isBlack(pixel(0.8f, 0.35f)))
        rule.onNodeWithText("Page 1 of 2 · 1 area").assertExists()

        rule.onNodeWithContentDescription("Undo").performClick()
        rule.waitForIdle()
        assertTrue("back where it was", isBlack(pixel(0.3f, 0.35f)))
        assertTrue(isWhite(pixel(0.8f, 0.35f)))
        rule.onNodeWithContentDescription("Redo").performClick()
        rule.waitForIdle()
        assertTrue(isBlack(pixel(0.8f, 0.35f)))
    }

    @Test fun thePreviewStepFitsAPhone() {
        var back = 0
        var confirmed = 0
        rule.setContent { MaterialTheme { RedactPreviewStep(pageCount = 3, images = white, onBack = { back++ }, onConfirm = { confirmed++ }) } }
        rule.waitForIdle()
        val d = rule.density.density
        rule.onNodeWithText("Text and pictures under the boxes are removed, not just covered.").assertExists()
        rule.onNodeWithText("Page 1 of 3").assertExists()
        for (tag in listOf("redact_preview_back", "redact_preview_confirm")) {
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag inside 360 dp: $b", b.left >= 0f && b.right / d <= 360.5f)
            assertTrue("$tag on screen: $b", b.top >= 0f && b.bottom / d <= 740.5f)
            assertTrue("$tag at least 48 dp tall", b.height / d >= 48f)
        }
        val page = rule.onAllNodesWithTag("redact_preview_page")[0].fetchSemanticsNode().boundsInRoot
        assertEquals("a page is shown large, edge to edge less the margins", 328f, page.width / d, 1f)
        rule.onNodeWithTag("redact_preview_confirm").performClick()
        rule.onNodeWithTag("redact_preview_back").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, back)
    }
}
