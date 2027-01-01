package com.example.scanpro.scanner.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.CropCornerExclusionSize
import com.example.scanpro.core.ui.CropCornerGestureExclusions
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U3: a drag on a review edge slider or on a crop corner handle near the screen edge must not start Android's Back
 * gesture. The sliders and handles register gesture-exclusion rectangles with the window (at most 200 dp per edge).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class BackGestureExclusionTest {
    @get:Rule val rule = createComposeRule()

    private fun px(dp: Float) = with(Density(rule.density.density)) { dp.dp.toPx() }

    @Test
    fun sliderRectIsCentredOnTheTrackAndNeverTallerThan200dp() {
        val full = sideSliderExclusionRect(width = 48f, height = 300f, header = 44f, footer = 10f, maxHeight = 200f)
        assertEquals(200f, full.height, 0.01f)
        assertEquals(48f, full.width, 0.01f)
        assertEquals("centred on the track (44..290)", 167f, full.center.y, 0.01f)
        // A short slider is excluded whole; the rect never leaves the slider.
        val short = sideSliderExclusionRect(width = 48f, height = 120f, header = 44f, footer = 10f, maxHeight = 200f)
        assertEquals(0f, short.top, 0.01f)
        assertEquals(120f, short.bottom, 0.01f)
        // A tall one is clamped inside its bounds.
        val tall = sideSliderExclusionRect(width = 48f, height = 600f, header = 44f, footer = 10f, maxHeight = 200f)
        assertTrue(tall.top >= 0f && tall.bottom <= 600f)
        assertEquals(200f, tall.height, 0.01f)
    }

    @Test
    fun bothSlidersRegisterOneBoundedRectEach() {
        lateinit var view: android.view.View
        rule.setContent {
            view = LocalView.current
            ScanProTheme {
                Box(Modifier.fillMaxSize()) {
                    ReviewSideSlider(
                        label = "Brightness", icon = Icons.Default.WbSunny, value = 0, enabled = true, atStart = true,
                        onValueChange = {}, onReset = {},
                        modifier = Modifier.align(Alignment.CenterStart).requiredHeight(300.dp)
                    )
                    ReviewSideSlider(
                        label = "Contrast", icon = Icons.Default.WbSunny, value = 0, enabled = true, atStart = false,
                        onValueChange = {}, onReset = {},
                        modifier = Modifier.align(Alignment.CenterEnd).requiredHeight(300.dp)
                    )
                }
            }
        }
        rule.waitForIdle()
        val rects = view.systemGestureExclusionRects
        assertEquals("one rect per slider: $rects", 2, rects.size)
        val width = view.width
        assertTrue("one on each edge", rects.any { it.left == 0 } && rects.any { it.right == width })
        rects.forEach {
            assertTrue("at most 200 dp tall (${it.height()} px)", it.height() <= px(200f) + 1f)
            assertEquals("the slider's 48 dp touch width", px(48f), it.width().toFloat(), 1.5f)
        }
    }

    @Test
    fun cropCornersGetASquareEachFromTheStartAndFollowTheOutline() {
        val quad = mutableStateOf(
            CropQuad(NormalizedPoint(0f, 0f), NormalizedPoint(1f, 0f), NormalizedPoint(1f, 1f), NormalizedPoint(0f, 1f))
        )
        lateinit var view: android.view.View
        rule.setContent {
            view = LocalView.current
            ScanProTheme {
                Box(Modifier.fillMaxSize()) {
                    CropCornerGestureExclusions(
                        corners = { quad.value.let { listOf(it.topLeft, it.topRight, it.bottomRight, it.bottomLeft) } },
                        place = { androidx.compose.ui.geometry.Rect(0f, 0f, view.width.toFloat(), view.height.toFloat()) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        rule.waitForIdle()
        val rects = view.systemGestureExclusionRects
        assertEquals("four squares: $rects", 4, rects.size)
        rects.forEach { assertEquals(px(CropCornerExclusionSize.value), it.width().toFloat(), 1.5f) }
        // Two squares per edge stay within the 200 dp the system honours.
        val leftEdge = rects.filter { it.left <= 0 }
        assertTrue(leftEdge.sumOf { it.height() } <= px(200f))
        // A corner moved inwards moves its square (it follows the outline, not just a drag).
        quad.value = quad.value.copy(topLeft = NormalizedPoint(0.5f, 0.5f))
        rule.waitForIdle()
        assertTrue("the moved corner's square is now mid-screen", view.systemGestureExclusionRects.any { it.centerX() > view.width / 3 && it.centerX() < view.width * 2 / 3 })
    }
}
