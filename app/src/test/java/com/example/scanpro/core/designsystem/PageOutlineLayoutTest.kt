package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.PAGE_OUTLINE_TAG
import com.example.scanpro.core.designsystem.scenes.PageOutline
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The outline of a page that is opening: nothing for the first 250 ms, then the largest A4 page that fits its area, in the
 * middle (or at the top, in the viewer), with its words and progress under it and nothing past the edge, in tall, wide and
 * very low areas and at twice the text size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h800dp-mdpi", application = Application::class)
class PageOutlineLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(width: Dp, height: Dp, label: String? = null, progress: Float? = null, scale: Float = 1f, alignment: Alignment = Alignment.Center) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    Box(Modifier.size(width, height).testTag("area")) {
                        PageOutlineArea(label = label, progress = progress, alignment = alignment)
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(150)
        compose.onAllNodesWithTag(PAGE_OUTLINE_TAG).assertCountEquals(0)
        compose.mainClock.advanceTimeBy(700)
    }

    private fun page() = compose.onNodeWithTag(PAGE_OUTLINE_TAG).getUnclippedBoundsInRoot()

    private fun assertPage(width: Dp, height: Dp) {
        val page = page()
        assertTrue("inside: $page", page.left >= 0.dp && page.top >= 0.dp && page.right <= width + 0.5.dp && page.bottom <= height + 0.5.dp)
        assertEquals("the shape of A4: $page", 1.414f, page.height / page.width, 0.03f)
        assertEquals("in the middle: $page", width.value / 2f, (page.left + page.width / 2f).value, 1f)
    }

    @Test
    fun `fills a tall area from side to side, in the middle`() {
        show(360.dp, 640.dp)
        assertPage(360.dp, 640.dp)
        assertEquals(360f, page().width.value, 1f)
        assertEquals(320f, (page().top + page().height / 2f).value, 1f)
    }

    @Test
    fun `fits a wide and a very low area by its height`() {
        show(640.dp, 200.dp)
        assertPage(640.dp, 200.dp)
        assertEquals(200f, page().height.value, 1f)
    }

    @Test
    fun `leaves room for words and progress at twice the text size`() {
        val label = "முன்னோட்டம் தயாராகிறது: 80 இல் 12 ஆம் பக்கம்"
        show(360.dp, 420.dp, label, progress = 0.15f, scale = 2f)
        assertPage(360.dp, 420.dp)
        val words = compose.onNodeWithText(label).getUnclippedBoundsInRoot()
        assertTrue("under the page: $words, ${page()}", words.top >= page().bottom && words.bottom <= 420.dp && words.right <= 360.dp)
        assertTrue("the page is still a page: ${page()}", page().height > 120.dp)
    }

    @Test
    fun `sits at the top where the viewer's first page does`() {
        show(360.dp, 700.dp, "Loading document…", alignment = Alignment.TopCenter)
        assertPage(360.dp, 700.dp)
        assertEquals(0f, page().top.value, 0.5f)
    }

    /** Two moments of the same outline, 320 ms apart. */
    private fun twoMoments(motion: Boolean): Pair<IntArray, IntArray> {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalMotionEnabled provides motion) {
                    PageOutline(Modifier.size(200.dp, 283.dp).testTag("page"))
                }
            }
        }
        fun pixels(): IntArray {
            val picture = compose.onNodeWithTag("page").captureToImage().toPixelMap()
            return IntArray(picture.width * picture.height) { picture[it % picture.width, it / picture.width].toArgb() }
        }
        compose.mainClock.advanceTimeBy(300)
        val first = pixels()
        compose.mainClock.advanceTimeBy(320)
        return first to pixels()
    }

    @Test
    fun `light passes over the page`() {
        val (first, second) = twoMoments(motion = true)
        assertTrue("the picture changes", !first.contentEquals(second))
    }

    @Test
    fun `stays still with animations off`() {
        val (first, second) = twoMoments(motion = false)
        assertTrue("the picture does not change", first.contentEquals(second))
    }

    @Test
    fun `a small loader keeps its place but draws nothing for the first 250 ms`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { Box(Modifier.testTag("small").background(Color.Black)) { FileLoadingAnimation(size = 72.dp) } }
        }
        fun drawn(): Boolean {
            val picture = compose.onNodeWithTag("small").captureToImage().toPixelMap()
            return picture[picture.width / 2, picture.height / 2] != Color.Black
        }
        compose.mainClock.advanceTimeBy(150)
        assertEquals(72f, compose.onNodeWithTag("small").getUnclippedBoundsInRoot().height.value, 0.5f)
        assertTrue("nothing yet", !drawn())
        compose.mainClock.advanceTimeBy(300)
        assertTrue("the page is there", drawn())
    }
}
