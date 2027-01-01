package com.example.scanpro.scanner

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.scanner.ui.BookOrderSwapButton
import com.example.scanpro.scanner.ui.CameraGridToggle
import com.example.scanpro.scanner.ui.FlashCycleButton
import com.example.scanpro.scanner.ui.FlashMode
import com.example.scanpro.scanner.ui.FlashSupport
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.test.onAllNodesWithContentDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * camera-scan-1: the book A | B swap pill and the grid toggle in the camera's book row were about 32 dp, below the
 * 48 dp of the other camera controls. The real controls are rendered (the CameraX screen cannot be) in a 360 dp row
 * at 1x and 2x font; the clickable node must be at least 48 dp square and keep its description and on/off state.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class CameraTouchTargetLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun render(fontScale: Float, leftFirst: Boolean, grid: Boolean, swaps: IntArray, toggles: IntArray) {
        rule.setContent {
            val d = LocalDensity.current
            var left by remember { mutableStateOf(leftFirst) }
            var showGrid by remember { mutableStateOf(grid) }
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    BookOrderSwapButton(
                        letters = if (left) "A | B" else "B | A",
                        orderText = if (left) "Left page first" else "Right page first",
                        enabled = true,
                        onClick = { swaps[0]++; left = !left },
                    )
                    CameraGridToggle(
                        showGrid = showGrid, gridLabel = "Show grid", onLabel = "On", offLabel = "Off",
                        onClick = { toggles[0]++; showGrid = !showGrid },
                    )
                }
            }
        }
    }

    private fun assertAtLeast48(description: String) {
        val node = rule.onNodeWithContentDescription(description).assert(hasClickAction())
        val b = node.getUnclippedBoundsInRoot()
        assertTrue("$description width ${b.right - b.left}", b.right - b.left >= 48.dp)
        assertTrue("$description height ${b.bottom - b.top}", b.bottom - b.top >= 48.dp)
    }

    private fun check(fontScale: Float, leftFirst: Boolean, grid: Boolean) {
        val swaps = IntArray(1)
        val toggles = IntArray(1)
        render(fontScale, leftFirst, grid, swaps, toggles)
        val order = if (leftFirst) "Left page first" else "Right page first"
        assertAtLeast48(order)
        assertAtLeast48("Show grid")
        rule.onNodeWithContentDescription("Show grid")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (grid) "On" else "Off"))
        // A tap 2 dp inside the top-left corner of the 48 dp target (outside the drawn circle) still toggles.
        rule.onNodeWithContentDescription("Show grid").performTouchInput { click(Offset(2.dp.toPx(), 2.dp.toPx())) }
        rule.onNodeWithContentDescription(order).performTouchInput { click(Offset(2.dp.toPx(), 2.dp.toPx())) }
        rule.waitForIdle()
        assertEquals(1, toggles[0])
        assertEquals(1, swaps[0])
        rule.onNodeWithContentDescription("Show grid")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (grid) "Off" else "On"))
        assertAtLeast48(if (leftFirst) "Right page first" else "Left page first")
    }

    @Test fun leftFirstGridOffAt1x() = check(1f, leftFirst = true, grid = false)
    @Test fun rightFirstGridOnAt1x() = check(1f, leftFirst = false, grid = true)
    @Test fun leftFirstGridOnAt2x() = check(2f, leftFirst = true, grid = true)
    @Test fun rightFirstGridOffAt2x() = check(2f, leftFirst = false, grid = false)

    /**
     * flash-1: the real flash button is 48 dp on a camera with a flash unit and not drawn at all without one, while the
     * other top-bar button beside it keeps its 48 dp.
     */
    private fun renderFlashRow(hasFlash: Boolean, taps: IntArray) {
        rule.setContent {
            Row(Modifier.fillMaxWidth().wrapContentHeight(), horizontalArrangement = Arrangement.End) {
                FlashCycleButton(FlashMode.TORCH, hasFlash, onClick = { taps[0]++ })
                CameraGridToggle(showGrid = false, gridLabel = "Show grid", onLabel = "On", offLabel = "Off", onClick = {})
            }
        }
    }

    @Test fun flashButtonIs48dpWithAFlashUnit() {
        val taps = IntArray(1)
        renderFlashRow(hasFlash = true, taps)
        assertAtLeast48("Flash")
        assertAtLeast48("Show grid")
        rule.onNodeWithContentDescription("Flash").performTouchInput { click(Offset(2.dp.toPx(), 2.dp.toPx())) }
        rule.waitForIdle()
        assertEquals(1, taps[0])
    }

    /**
     * flash-6: the flash button reads "Flash" with the mode as its state and "Change flash" as its action, so TalkBack
     * announces the new mode after a tap; three taps from Off give Torch and the target stays 48 dp.
     */
    @Test fun flashButtonAnnouncesItsModeAndAction() {
        rule.setContent {
            var mode by remember { mutableStateOf(FlashMode.OFF) }
            Row(Modifier.fillMaxWidth().wrapContentHeight(), horizontalArrangement = Arrangement.End) {
                FlashCycleButton(mode, hasFlash = true, onClick = { mode = FlashSupport.next(mode, hasFlash = true) })
            }
        }
        val flash = rule.onNodeWithContentDescription("Flash")
        flash.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "off"))
        flash.assert(SemanticsMatcher("has click label Change flash") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Change flash" })
        repeat(3) { flash.performClick(); rule.waitForIdle() }
        flash.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "torch"))
        assertAtLeast48("Flash")
    }

    @Test fun flashButtonIsNotDrawnWithoutAFlashUnit() {
        renderFlashRow(hasFlash = false, IntArray(1))
        assertEquals(0, rule.onAllNodesWithContentDescription("Flash", substring = true).fetchSemanticsNodes().size)
        assertAtLeast48("Show grid")
    }
}
