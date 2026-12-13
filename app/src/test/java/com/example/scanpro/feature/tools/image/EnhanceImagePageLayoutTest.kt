package com.example.scanpro.feature.tools.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.TOOL_PREFS
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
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
 * Enhance photo (P3-1): the real page on a phone. The preview keeps its fixed 260 dp whatever the picture's shape,
 * every look, Remove shadows, Rotate and Mirror is a 48 dp target, and Save hands over what was chosen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class EnhanceImagePageLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** A tall picture: if the preview were not bounded it would stretch to the picture's shape. */
    private fun picture(): Uri {
        val file = File(context.cacheDir, "enhance_layout_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(600, 2400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    @Test fun boundedPreviewAndTouchTargetsAndTheChoiceReachesSave() {
        var confirmed: ImageEnhanceConfig? = null
        rule.setContent {
            MaterialTheme { EnhanceImagePage(context, picture(), onDismiss = {}, onConfirm = { confirmed = it }) }
        }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("enhance-preview").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("enhance-preview").assertHeightIsEqualTo(260.dp)
        val targets = ImageLook.entries.map { "enhance-look-${it.name}" } + listOf("enhance-shadows", "enhance-rotate", "enhance-mirror")
        targets.forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        rule.onNodeWithTag("enhance-look-COLOUR").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-shadows").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-rotate").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-mirror").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("enhance-preview").assertHeightIsEqualTo(260.dp)
        val save = hasText("Save photo") and isEnabled()
        rule.waitUntil(20_000) { rule.onAllNodes(save).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(save)[0].performClick()
        rule.waitForIdle()
        assertEquals(ImageEnhanceConfig(ImageLook.COLOUR, removeShadows = true, rotation = 90, flipHorizontal = true), confirmed)
    }
}
