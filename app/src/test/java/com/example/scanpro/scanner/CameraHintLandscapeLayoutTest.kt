package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CameraHintStack
import com.example.scanpro.scanner.ui.GuidancePillRow
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R190: in landscape the camera's hint pill was cut off ("Hold steady · the image is blu…"). Renders [CameraHintStack]
 * in a landscape phone-sized Box with the 244 dp side panel clearance and a long hint, at normal and 2x font, and
 * asserts the pill stays inside the free area (left of the panel) and the text is neither clipped nor ellipsised.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w780dp-h360dp-xxhdpi")
class CameraHintLandscapeLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val hint = "Hold steady · the image is blurry, so hold the phone still over the page"

    private fun check(fontScale: Float, levelShowing: Boolean) {
        var pill = Rect.Zero
        var density = 1f
        rule.setContent {
            val base = LocalDensity.current
            density = base.density
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        CameraHintStack(
                            showPill = true, levelShowing = levelShowing, panelClearance = 244.dp, retakeLabel = null,
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            Surface(Modifier.onGloballyPositioned { pill = it.boundsInRoot() }) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                                    GuidancePillRow(androidx.compose.material.icons.Icons.Default.PanTool, hint)
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val free = (780f - 244f) * density
        assertTrue("pill $pill runs into the side panel (free edge $free)", pill.right <= free + 1f)
        assertTrue("pill $pill starts off screen", pill.left >= 0f)
        val text = rule.onNodeWithText(hint, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("hint text $text sticks out of its pill $pill", text.right <= pill.right + 1f && text.left >= pill.left)
        assertTrue("hint text $text should wrap within 2x lines of a 480 dp pill", pill.width <= 480f * density)
    }

    @Test fun landscapeHintIsWholeAtNormalFont() = check(1f, levelShowing = true)
    @Test fun landscapeHintIsWholeAtLargeFont() = check(2f, levelShowing = true)
    @Test fun landscapeHintIsWholeWithoutTheLevel() = check(2f, levelShowing = false)
}
