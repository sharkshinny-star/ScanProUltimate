package com.example.scanpro.scanner

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.scanner.ui.ShutterCountdownNumber
import com.example.scanpro.scanner.ui.countdownRing
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shutter with the 3-2-1 number and ring at 360 dp and 2x font: bounded size, the number inside the disc, not clipped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class AutoCountdownShutterLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun check(number: Int, fontScale: Float, motion: Boolean) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                Box(Modifier.size(360.dp, 200.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(72.dp).countdownRing({ (4 - number) / 3f }, Color(0xFF2EE6A6)).padding(7.dp), contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = Color.White, modifier = Modifier.size(58.dp)) {}
                        ShutterCountdownNumber(number, motion)
                    }
                }
            }
        }
        rule.waitForIdle()
        val text = rule.onNodeWithText("$number")
        text.assertIsDisplayed()
        val b = text.getUnclippedBoundsInRoot()
        assertTrue("number $number inside the 58 dp disc at ${fontScale}x: ${b.width} x ${b.height}", b.width <= 58.dp && b.height <= 58.dp)
    }

    @Test fun threeAtNormalFont() = check(3, 1f, true)
    @Test fun twoAtNormalFont() = check(2, 1f, true)
    @Test fun oneAtNormalFont() = check(1, 1f, true)
    @Test fun threeAtDoubleFontWithoutAnimation() = check(3, 2f, false)
    @Test fun twoAtDoubleFontWithoutAnimation() = check(2, 2f, false)
    @Test fun oneAtDoubleFont() = check(1, 2f, true)
}
