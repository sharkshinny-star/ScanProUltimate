package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CameraHintStack
import com.example.scanpro.scanner.ui.CameraHintPill
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R61: the camera's hint pill and the "Retaking page N" label overlapped when the pill grew taller (quality dots, a
 * two-line hint, large fonts), and the pill ran under the spirit-level bubble. [CameraHintStack] is the composable the
 * camera screen draws them with (the whole camera screen needs CameraX and OpenCV, which Robolectric cannot run); it is
 * rendered here in a 360 dp phone-sized camera Box with a tall, long pill, at 2x font.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class CameraHintStackLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val longHint = "Move closer so the whole page fills the frame and hold the phone steady over it"

    private fun render(levelShowing: Boolean, showPill: Boolean = true, fontScale: Float = 2f): Triple<Rect, Rect, Float> {
        var pill = Rect.Zero
        var density = 1f
        rule.setContent {
            val base = LocalDensity.current
            density = base.density
            androidx.compose.runtime.CompositionLocalProvider(
                LocalDensity provides androidx.compose.ui.unit.Density(base.density, fontScale)
            ) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        CameraHintStack(
                            showPill = showPill,
                            levelShowing = levelShowing,
                            panelClearance = 0.dp,
                            retakeLabel = "Retaking page 3",
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            Column(Modifier.onGloballyPositioned { pill = it.boundsInRoot() }.padding(7.dp)) {
                                Text(longHint)
                                // The quality dots row under the hint.
                                Box(Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }
        val label = rule.onNodeWithText("Retaking page 3", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return Triple(pill, label, density)
    }

    @Test fun theRetakeLabelSitsBelowATallPill() {
        val (pill, label, density) = render(levelShowing = false)
        assertTrue("pill should be taller than the old 46 dp gap: $pill", pill.height > 46f * density)
        assertTrue("label $label overlaps pill $pill", label.top >= pill.bottom)
    }

    @Test fun thePillKeepsClearOfTheLevelBubble() {
        val (pill, _, density) = render(levelShowing = true)
        val screenWidth = 360f * density
        // The bubble is 44 dp wide, 16 dp from the end edge, from 62 dp to 106 dp down (statusBarsPadding aside).
        val bubbleLeft = screenWidth - (16f + 44f) * density
        assertTrue("pill $pill runs under the level bubble at x=$bubbleLeft", pill.right <= bubbleLeft)
        assertTrue("pill $pill is not centred", kotlin.math.abs((pill.left + pill.right) / 2f - screenWidth / 2f) <= density)
    }

    @Test fun withoutAPillTheLabelTakesItsPlaceAndStaysBounded() {
        val (_, label, density) = render(levelShowing = false, showPill = false)
        // 62 dp, plus at most the label's own 8 dp text padding.
        assertTrue("label $label should start at the pill's 62 dp line", label.top >= 61f * density && label.top <= 71f * density)
        assertTrue("label $label should wrap its text, not stretch", label.height < 200f * density)
    }

    /** flash-3: the pill is the same size either way and carries the "Turn on the torch" label only while a tap does that. */
    @Test fun thePillCarriesTheTorchLabelOnlyWhenTappable() {
        var tappable by androidx.compose.runtime.mutableStateOf(true)
        var taps = 0
        var pill = Rect.Zero
        rule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    CameraHintPill(tapTurnsOnTorch = tappable, found = false, onTurnOnTorch = { taps++ }) {
                        Text("Too dark", Modifier.onGloballyPositioned { pill = it.boundsInRoot() }.padding(7.dp))
                    }
                }
            }
        }
        val onClick = rule.onNodeWithText("Too dark").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)
        assertEquals("Turn on the torch", onClick?.label)
        val tappableSize = pill
        onClick?.action?.invoke()
        assertEquals(1, taps)
        tappable = false
        rule.waitForIdle()
        val after = rule.onNodeWithText("Too dark").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)
        assertNull("a pill that cannot turn the torch on has no torch label: ${after?.label}", after?.label)
        assertEquals(tappableSize, pill)
    }
}

