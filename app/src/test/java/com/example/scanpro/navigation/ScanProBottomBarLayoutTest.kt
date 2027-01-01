package com.example.scanpro.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U12: the "Scan" caption under the raised centre button. It must stay inside the bar's fixed height and the 72 dp gap
 * between the tabs at 100 % and 200 % text and in Tamil (the longest label), level with the other labels, leave the
 * raised button where R61 put it, and be read by TalkBack once (the button's own description).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanProBottomBarLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun px(dp: Float) = with(Density(rule.density.density)) { dp.dp.toPx() }

    private fun check(scanLabel: String) {
        var scans = 0
        rule.setContent {
            ScanProTheme {
                Box(Modifier.fillMaxSize().padding(top = 100.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.testTag("bar")) { ScanProBottomBar(ScanProDestinations.HOME, {}, { scans++ }) }
                }
            }
        }
        rule.waitForIdle()
        val bar = rule.onNodeWithTag("bar").fetchSemanticsNode().boundsInRoot
        val caption = rule.onNodeWithTag("scan_caption", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = rule.onNodeWithContentDescription(scanLabel).fetchSemanticsNode().boundsInRoot
        val tolerance = px(1f)

        assertTrue("caption ${caption.bottom} stays inside the bar's height ${bar.bottom}", caption.bottom <= bar.bottom + tolerance)
        assertTrue("caption width ${caption.width} within the 72 dp gap", caption.width <= px(72f) + tolerance)
        assertEquals("caption centred under the button", button.center.x, caption.center.x, tolerance)
        assertEquals("button still 14 dp above the bar (R61)", bar.top - px(14f), button.top, tolerance)
        assertEquals("button still 60 dp", px(60f), button.height, tolerance)
        assertTrue("caption sits below the button's middle, not over the icon", caption.top > button.center.y)
        // Level with the tabs' own labels.
        val home = rule.onAllNodesWithText("Home", useUnmergedTree = true)
        if (scanLabel == "Scan") assertEquals("level with the Home label", home[0].fetchSemanticsNode().boundsInRoot.top, caption.top, px(3f))
        // Read once: the caption is hidden from TalkBack, the button keeps its description.
        rule.onAllNodesWithContentDescription(scanLabel).assertCountEquals(1)
        if (scanLabel == "Scan") rule.onAllNodesWithText("Scan").assertCountEquals(0)
        // Render for a look (build/screenshots), the bar with the raised button above it.
        val image = rule.onNodeWithTag("bar").captureToImage().asAndroidBitmap()
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("bottom_bar_scan_caption_${rule.density.fontScale}_${if (scanLabel == "Scan") "en" else "ta"}.png")
            .outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        // A tap on the caption scans like the button.
        rule.onNodeWithTag("scan_caption", useUnmergedTree = true).performClick()
        assertEquals(1, scans)
    }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
    fun captionFitsAtNormalFont() = check("Scan")

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi", fontScale = 2.0f)
    fun captionFitsAtDoubleFont() = check("Scan")

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h740dp-xxhdpi", fontScale = 2.0f)
    fun captionFitsInTamilAtDoubleFont() = check("ஸ்கேன்")

    /** R6 polish: the five labels share one fitted size, none is cut, and the bar's labels stay inside its height. */
    private fun checkSharedLabelSize(labels: List<String>, name: String) {
        rule.setContent {
            ScanProTheme {
                Box(Modifier.fillMaxSize().padding(top = 100.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.testTag("bar")) { ScanProBottomBar(ScanProDestinations.HOME, {}, {}) }
                }
            }
        }
        repeat(4) { rule.mainClock.advanceTimeBy(300); rule.waitForIdle() }
        fun sizeOf(node: androidx.compose.ui.test.SemanticsNodeInteraction): Float {
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(out)
            return out.first().layoutInput.style.fontSize.value
        }
        val sizes = labels.map { sizeOf(rule.onAllNodesWithText(it, useUnmergedTree = true)[0]) }
        assertTrue("the four tab labels share one size: $sizes", sizes.all { kotlin.math.abs(it - sizes.first()) < 0.01f })
        // The Scan caption has no text semantics (it is hidden from TalkBack): its line is as tall as a tab label's.
        val caption = rule.onNodeWithTag("scan_caption", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        val tab = rule.onAllNodesWithText(labels[0], useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.height
        assertEquals("the Scan caption is the same size as the tab labels", tab, caption, px(2f))
        val bar = rule.onNodeWithTag("bar").fetchSemanticsNode().boundsInRoot
        labels.forEach { assertTrue("'$it' inside the bar", rule.onAllNodesWithText(it, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.bottom <= bar.bottom + px(1f)) }
        val image = rule.onNodeWithTag("bar").captureToImage().asAndroidBitmap()
        java.io.File(System.getenv("SCANPRO_RENDER_DIR") ?: "build/screenshots").apply { mkdirs() }.resolve("$name.png")
            .outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h740dp-xxhdpi", fontScale = 2.0f)
    fun fiveLabelsShareOneSizeInTamilAtDoubleFont() =
        checkSharedLabelSize(listOf("முகப்பு", "ஃபைல்கள்", "கருவிகள்", "அமைப்புகள்"), "bottom-bar-ta-200pc")

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi", fontScale = 2.0f)
    fun fiveLabelsShareOneSizeAtDoubleFont() = checkSharedLabelSize(listOf("Home", "Files", "Tools", "Settings"), "bottom-bar-en-200pc")
}
