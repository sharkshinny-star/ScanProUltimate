package com.example.scanpro.feature.tools

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfToolResult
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
 * Image to text (P3-1): a text result shows its first lines in a bounded box and offers Copy text as a 48 dp target
 * that puts the whole text on the clipboard; other results offer neither.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultCopyTextTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun result(name: String, text: String): PdfToolResult {
        val file = File(context.cacheDir, name).apply { writeText(text) }
        return PdfToolResult(outputFile = file, pageCount = 1, originalSizeBytes = 0, outputSizeBytes = file.length(), message = "")
    }

    @Test fun aTextResultShowsItsWordsAndCopiesThemAll() {
        val text = "Total 12.50\nThank you\n" + (1..40).joinToString("\n") { "line $it" } + "\n"
        rule.setContent { MaterialTheme { ResultDialog(result("receipt text.txt", text), onDismiss = {}, onView = {}, onSaveAs = {}) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("result-text").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Total 12.50", substring = true).assertExists()
        val box = rule.onNodeWithTag("result-text").fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("excerpt box $box dp", box <= 140.5f)
        rule.onNodeWithTag("result-more").performScrollTo().performClick()
        rule.onNodeWithTag("result-copy-text").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        rule.waitUntil(10_000) {
            // The copy reads the file off the main thread, then copies on it: let the main looper run.
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip != null
        }
        val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!
        assertEquals(text.trimEnd(), clip.getItemAt(0).text.toString())
    }

    @Test fun aPictureResultOffersNoCopyText() {
        val file = File(context.cacheDir, "photo.png").apply { writeBytes(ByteArray(4)) }
        val picture = PdfToolResult(outputFile = file, pageCount = 1, originalSizeBytes = 0, outputSizeBytes = 4, message = "")
        rule.setContent { MaterialTheme { ResultDialog(picture, onDismiss = {}, onView = {}, onSaveAs = {}) } }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("result-copy-text").fetchSemanticsNodes().size)
    }
}
