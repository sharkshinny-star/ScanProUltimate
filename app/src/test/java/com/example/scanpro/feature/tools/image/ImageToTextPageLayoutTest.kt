package com.example.scanpro.feature.tools.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.TOOL_PREFS
import com.example.scanpro.model.OcrScript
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
 * Image to text (P3-1): the real page on a phone. The preview keeps its fixed 220 dp whatever the picture's shape,
 * every writing system is a 48 dp target, and Read text hands over the one chosen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ImageToTextPageLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** A tall picture: if the preview were not bounded it would stretch to the picture's shape. */
    private fun picture(): Uri {
        val file = File(context.cacheDir, "img2text_layout_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(600, 2400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    @Test fun boundedPreviewAndTouchTargetsAndTheScriptReachesReadText() {
        var confirmed: OcrScript? = null
        rule.setContent {
            MaterialTheme { ImageToTextPage(context, picture(), onDismiss = {}, onConfirm = { confirmed = it }) }
        }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("img2text-preview").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("img2text-preview").assertHeightIsEqualTo(220.dp)
        // R240 (4): the picture is labelled for screen readers like Enhance photo's.
        // The box is there before the picture has loaded; wait for the picture (it was racing in full runs).
        rule.waitUntil(20_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Result")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Result")).assertExists()
        listOf("Latin (English, Spanish, French…)", "Devanagari", "Chinese", "Japanese", "Korean").forEach { label ->
            rule.onNode(hasText(label) and hasClickAction()).performScrollTo().assertHeightIsAtLeast(48.dp)
        }
        rule.onNode(hasText("Devanagari") and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("img2text-preview").assertHeightIsEqualTo(220.dp)
        val read = hasText("Read text") and isEnabled()
        rule.waitUntil(20_000) { rule.onAllNodes(read).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(read)[0].performClick()
        rule.waitForIdle()
        assertEquals(OcrScript.DEVANAGARI, confirmed)
    }
}
