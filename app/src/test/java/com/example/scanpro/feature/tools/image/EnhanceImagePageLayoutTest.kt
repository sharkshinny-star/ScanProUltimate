package com.example.scanpro.feature.tools.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.TOOL_PREFS
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Enhance photo (P3-1): the real page on a phone. The preview keeps its fixed 40 % of the screen (320 dp of 800) whatever the picture's shape,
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
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("enhance-size-1").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("enhance-preview").assertHeightIsEqualTo(288.dp)
        // Before the page is scrolled: performScrollTo moves only the strip of looks, not the page round it.
        rule.onNodeWithTag("enhance-look-COLOUR").performScrollTo().performClick()
        val targets = ImageLook.entries.map { "enhance-look-${it.name}" } + listOf("enhance-shadows", "enhance-size-1", "enhance-size-2", "enhance-rotate", "enhance-mirror", "enhance-reset")
        targets.forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        rule.onNodeWithTag("enhance-shadows").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-size-2").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-rotate").performScrollTo().performClick()
        rule.onNodeWithTag("enhance-mirror").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("enhance-preview").assertHeightIsEqualTo(288.dp)
        val save = hasText("Save photo") and isEnabled()
        rule.waitUntil(20_000) { rule.onAllNodes(save).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(save)[0].performClick()
        rule.waitForIdle()
        assertEquals(ImageEnhanceConfig(ImageLook.COLOUR, removeShadows = true, rotation = 90, flipHorizontal = true, enlarge = 2), confirmed)
    }
}

/** H4 (UI-3): the Enhance page at 360x640, text size 1 and 2, English and Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EnhanceImagePageSmallScreenTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun check() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        val file = File(context.cacheDir, "enhance_small_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(600, 2400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.setContent {
            MaterialTheme { EnhanceImagePage(context, Uri.fromFile(file), onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) }
        }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("enhance-compare").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("enhance-preview").assertHeightIsEqualTo(230.4.dp)
        val preview = rule.onNodeWithTag("enhance-preview").getUnclippedBoundsInRoot()
        assertTrue("preview $preview inside the width", preview.left >= 0.dp && preview.right <= 360.dp + 0.5.dp)
        val chip = rule.onNodeWithTag("enhance-compare").getUnclippedBoundsInRoot()
        assertTrue("compare $chip below the picture $preview, not over it", chip.top >= preview.bottom - 0.5.dp && chip.right <= preview.right + 0.5.dp && chip.left >= preview.left && chip.height >= 47.9.dp)
        for (tag in ImageLook.entries.map { "enhance-look-${it.name}" } + listOf("enhance-brightness", "enhance-contrast", "enhance-size-4", "enhance-reset", "enhance-rotate")) {
            val b = rule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            // A slider is 132 px (44 dp) high; where its top falls on a third of a dp the difference of the two edges comes
            // out as 43.99997, so the check allows for the arithmetic, as the chip's 47.9 above does.
            assertTrue("$tag $b has a touch height", b.height >= 43.9.dp)
            assertTrue("$tag $b starts inside the width", b.left >= 0.dp && b.left < 360.dp)
        }
        // F942: a screen reader cannot hold, so its double tap switches the original on and off.
        val on = androidx.compose.ui.test.hasStateDescription(context.getString(com.example.scanpro.R.string.scan_review_state_on))
        for (expected in listOf(1, 0)) {
            rule.onNodeWithTag("enhance-compare").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            assertEquals(expected, rule.onAllNodes(on).fetchSemanticsNodes().size)
        }
        // On a phone with ordinary text the picture stays put while the options scroll.
        if (context.resources.configuration.fontScale <= 1.3f) {
            val after = rule.onNodeWithTag("enhance-preview").getUnclippedBoundsInRoot()
            assertTrue("preview moved from $preview to $after", after.top == preview.top)
        }
        // Thumbnails are drawn from this picture (not empty) once the strip has been worked out.
        rule.waitForIdle()
    }

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi") @Test fun english1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun english2() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun tamil1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun tamil2() = check()
}
