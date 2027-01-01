package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W1-D: the result dialog has one filled button (Open), Share beside it in the tonal colour, and Done as a plain text
 * button. A line says where the file was saved. At 360 dp and at twice the text size everything stays inside the width.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultActionsHierarchyLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val outDir = File(System.getProperty("user.dir"), "build/screenshots")

    private var primary: Int = 0

    /** In Made with tools like a finished result, or still in the cache when it could not be kept (keep-14). */
    private fun pdfResult(kept: Boolean): PdfToolResult {
        val dir = if (kept) File(context.filesDir, ToolResultsStore.DIR) else File(context.cacheDir, "exports")
        val pdf = File(dir.apply { mkdirs() }, "Merged scan.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        return PdfToolResult(outputFile = pdf, pageCount = 3, originalSizeBytes = 0, outputSizeBytes = 3, message = "3 files joined")
    }

    private fun render(kept: Boolean) {
        rule.setContent {
            MaterialTheme {
                primary = MaterialTheme.colorScheme.primary.toArgb()
                ResultDialog(pdfResult(kept), onDismiss = {}, onView = {}, onSaveAs = {})
            }
        }
        rule.waitForIdle()
    }

    private fun assertInside(node: SemanticsNodeInteraction, what: String) {
        val b = node.fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("$what runs outside 360 dp: ${b.left / d}..${b.right / d}", b.left >= 0f && b.right / d <= 360.5f)
        assertTrue("$what is only ${b.height / d} dp tall", b.height / d >= 47.5f)
    }

    /** The colour of a pixel just inside the button's left edge, half way down: its container colour. */
    private fun fillOf(tag: String): Int {
        val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        return image.getPixel((image.width * 0.04f).toInt().coerceAtLeast(2), image.height / 2)
    }

    private fun check(shot: String, kept: Boolean = true) {
        render(kept)
        // Before any scrolling at the normal text size: the way on and the way out are both on a small screen.
        if (rule.density.fontScale < 1.5f) { rule.onNodeWithTag("result-share").assertIsDisplayed(); rule.onNodeWithTag("result-open").assertIsDisplayed() }
        rule.onNodeWithTag("result-done").assertIsDisplayed()
        // The "Saved in Files › Made with tools" line is there and inside the width, never clipped away.
        val saved = rule.onNodeWithTag("result-saved-in").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertTrue(saved.left >= 0f && saved.right / rule.density.density <= 360.5f)
        val where = if (kept) R.string.ux3_result_saved_in else R.string.keep14_result_not_kept
        rule.onNodeWithTag("result-saved-in").assertTextEquals(context.getString(where))
        val save = rule.onNodeWithTag("result-save").performScrollTo()
        val open = rule.onNodeWithTag("result-open"); val share = rule.onNodeWithTag("result-share"); val done = rule.onNodeWithTag("result-done")
        assertInside(open, "Open"); assertInside(save, "Save to device"); assertInside(done, "Done")
        // Share leads; Open and Save to device are under it: side by side at one height, or stacked when the text is large.
        val s = share.fetchSemanticsNode().boundsInRoot
        val o = open.fetchSemanticsNode().boundsInRoot
        val d = save.fetchSemanticsNode().boundsInRoot
        assertTrue("Share is not above Open", s.bottom <= o.top + 1f)
        if (rule.density.fontScale >= 1.5f) assertTrue("Open is not above Save", o.bottom <= d.top + 1f)
        else {
            assertTrue("Open is not left of Save", o.right <= d.left + 1f)
            assertEquals(o.height, d.height, 1f)
        }
        val openFill = fillOf("result-open")
        val doneFill = fillOf("result-done")
        assertInside(share.performScrollTo(), "Share")
        assertEquals("Share is the filled button", primary, fillOf("result-share"))
        assertNotEquals(primary, openFill)
        assertNotEquals(primary, doneFill)
        outDir.mkdirs()
        val image = rule.onNodeWithTag("result-sheet").captureToImage().asAndroidBitmap()
        File(outDir, "$shot.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun shareIsFilledOpenAndSaveOutlinedDoneTextAt360dp() = check("result-dialog-360dp")

    // The font scale comes from the configuration: a LocalDensity override does not reach the dialog window.
    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun sameHierarchyAtTwiceTheTextSize() = check("result-dialog-360dp-200pc")

    @Test fun aResultThatCouldNotBeKeptSaysToSaveItNow() = check("result-dialog-not-kept-360dp", kept = false)

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun aResultThatCouldNotBeKeptSaysSoAtTwiceTheTextSize() = check("result-dialog-not-kept-360dp-200pc", kept = false)
}
