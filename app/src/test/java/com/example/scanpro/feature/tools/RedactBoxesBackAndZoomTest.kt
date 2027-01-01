package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.redact.MAX_REDACT_ZOOM
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.tools.redact.toPageContent
import com.example.scanpro.feature.tools.redact.zoomAbout
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Redact areas (B03/E06, B04): Back or Close with boxes drawn asks before they are thrown away, and the page can be
 * zoomed about the fingers. Rendered at phone size with stand-in page pictures (PdfRenderer does not run here).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class RedactBoxesBackAndZoomTest {
    @get:Rule val rule = createComposeRule()

    private val page = AnnotatePageImages { _, _ -> Bitmap.createBitmap(707, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
    private val uri = Uri.fromFile(File("unused.pdf"))

    @Test fun closeWithBoxesAsksAndKeepEditingKeepsThem() {
        var dismissed = 0
        rule.setContent { MaterialTheme { RedactBoxesEditor(uri, onDismiss = { dismissed++ }, onConfirm = { _, _ -> }, images = page, imagePageCount = 2) } }
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("redact_box_page").fetchSemanticsNode() }.isSuccess }

        // Nothing drawn: Close just closes.
        rule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, dismissed)

        rule.onNodeWithTag("redact_box_page").performTouchInput { swipe(Offset(width * 0.2f, height * 0.2f), Offset(width * 0.7f, height * 0.4f), 300) }
        rule.onNodeWithText("Redact 1 area").assertExists()

        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Save your changes?").assertExists()
        assertEquals(1, dismissed)
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithText("Redact 1 area").assertExists()

        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Leave without saving").performClick()
        assertEquals(2, dismissed)
    }

    @Test fun thePageFitsInsideTheScreenBelowTheBars() {
        rule.setContent { MaterialTheme { RedactBoxesEditor(uri, onDismiss = {}, onConfirm = { _, _ -> }, images = page, imagePageCount = 1) } }
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("redact_box_page").fetchSemanticsNode() }.isSuccess }
        val d = rule.density.density
        val b = rule.onNodeWithTag("redact_box_page").fetchSemanticsNode().boundsInRoot
        assertTrue("page within 360 dp: $b", b.left >= 0f && b.right / d <= 360.5f)
        assertTrue("page within 740 dp: $b", b.top >= 0f && b.bottom / d <= 740.5f)
        assertEquals(0.707f, b.width / b.height, 0.01f)
    }

    @Test fun zoomKeepsThePointUnderTheFingersAndStaysOnThePage() {
        val centre = Offset(300f, 400f)
        val fingers = Offset(500f, 700f)
        val under = toPageContent(fingers, centre, Offset.Zero, 1f)
        val (zoom, pan) = zoomAbout(fingers, 2f, Offset.Zero, centre, Offset.Zero, 1f, 600f, 800f)
        assertEquals(2f, zoom, 1e-4f)
        val after = toPageContent(fingers, centre, pan, zoom)
        assertEquals(under.x, after.x, 0.01f)
        assertEquals(under.y, after.y, 0.01f)
        // Never zoomed out past the page, never panned off it.
        val (out, outPan) = zoomAbout(fingers, 0.2f, Offset(5000f, 0f), centre, pan, zoom, 600f, 800f)
        assertEquals(1f, out, 1e-4f)
        assertEquals(Offset.Zero, outPan)
        val (_, far) = zoomAbout(fingers, 1f, Offset(5000f, 5000f), centre, pan, zoom, 600f, 800f)
        assertTrue(far.x <= 300.01f && far.y <= 400.01f)
        assertFalse(zoomAbout(fingers, 100f, Offset.Zero, centre, pan, zoom, 600f, 800f).first > MAX_REDACT_ZOOM)
    }
}
