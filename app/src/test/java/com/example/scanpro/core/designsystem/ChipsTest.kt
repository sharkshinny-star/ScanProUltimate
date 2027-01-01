package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.model.AccentPalette
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1049: the app's own chips keep Material's selected state and 48 dp target, and end on the chosen colour with and without animations. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ChipsTest {
    @get:Rule val rule = createComposeRule()

    private fun choosing(motion: Boolean) {
        var on by mutableStateOf(false)
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion) {
                ScanProTheme {
                    Row {
                        FilterChip(selected = on, onClick = { on = !on }, label = { Text("All") }, modifier = Modifier.testTag("chip"))
                        AssistChip(onClick = {}, label = { Text("Crop") }, modifier = Modifier.testTag("action"))
                    }
                }
            }
        }
        val scheme = paletteScheme(AccentPalette.INDIGO, dark = false)
        // Inside the pill, left of its label.
        fun fill() = rule.onNodeWithTag("chip").captureToImage().asAndroidBitmap().let { it.getPixel(16, it.height / 2) }
        rule.onNodeWithTag("chip").assertIsNotSelected().assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithTag("action").assertTouchHeightIsEqualTo(48.dp)
        assertEquals(scheme.surfaceContainerLow.toArgb(), fill())
        rule.onNodeWithTag("chip").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("chip").assertIsSelected()
        assertEquals(scheme.secondaryContainer.toArgb(), fill())
    }

    @Test fun aChosenChipTakesTheChosenColour() = choosing(motion = true)
    @Test fun withAnimationsOffToo() = choosing(motion = false)
}
