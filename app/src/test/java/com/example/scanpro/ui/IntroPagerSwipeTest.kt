package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F941: a swipe on the first pages that turns back past the middle leaves the title in view; it used to vanish and glide in again. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class IntroPagerSwipeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theTitleStaysWhenASwipeTurnsBack() {
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides true) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { IntroPagerScreen(onDone = {}) }
            }
        }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        val title = ApplicationProvider.getApplicationContext<Application>().getString(R.string.intro_welcome_scan_title)
        val next = ApplicationProvider.getApplicationContext<Application>().getString(R.string.intro_welcome_files_title)
        fun ink(): Int {
            val b = rule.onNodeWithText(title).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            val all = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            return all.count { android.graphics.Color.luminance(it) < 0.2f }
        }
        val settled = ink()
        assertTrue("the title is drawn", settled > 200)
        rule.mainClock.autoAdvance = false
        val root = rule.onRoot()
        fun drag(dx: Float, steps: Int) = repeat(steps) {
            root.performTouchInput { moveBy(Offset(dx / steps, 0f), 16) }
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        root.performTouchInput { down(Offset(width * 0.95f, height * 0.5f)) }
        val far = 360f * 0.75f * rule.density.density
        drag(-far, 20)
        assertTrue("the next page has come in", rule.onAllNodes(hasText(next)).fetchSemanticsNodes().isNotEmpty())
        // Back quickly: a title that started again is still faint when the page is home.
        drag(far, 3)
        rule.mainClock.advanceTimeByFrame()
        val back = ink()
        root.performTouchInput { up() }
        assertTrue("the title is still there: $back of $settled", back > settled * 0.8f)
    }
}
