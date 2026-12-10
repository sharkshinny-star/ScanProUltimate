package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R61: the Tools top bar tints to surfaceContainer when the list scrolls under it (as Library and Settings do), height unchanged. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h740dp")
class ToolsTopBarScrollColourTest {
    @get:Rule val rule = createComposeRule()

    @Test fun barTintsWhenTheListScrollsUnderIt() {
        var background = Color.Unspecified
        var scrolled = Color.Unspecified
        var barHeight = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                background = MaterialTheme.colorScheme.background
                scrolled = MaterialTheme.colorScheme.surfaceContainer
                PdfToolsScreen(recentPdfs = emptyList())
            }
        }
        rule.waitForIdle()
        fun pixel(): Int {
            val bmp: Bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
            // Right-hand side of the bar, clear of the title.
            return bmp.getPixel(bmp.width - 8, 8)
        }
        fun bar(): Int = rule.onNodeWithTag("tools-list").fetchSemanticsNode().positionInRoot.y.toInt()
        barHeight = bar()
        assertEquals(background.toArgb(), pixel())
        assertNotEquals(background.toArgb(), scrolled.toArgb())
        rule.onNodeWithTag("tools-list").performTouchInput { swipeUp() }
        // Let the bar's colour transition finish before reading the pixel.
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(scrolled.toArgb(), pixel())
        assertEquals("bar height", barHeight, bar())
    }
}
