package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home's title is the app name beside the mark with the greeting under it,
 * in a top bar with two action buttons. On a 320 dp phone, at normal and double font size, the name must stay inside
 * the bar's width and height and nothing may be cut off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w320dp-h640dp-xhdpi")
class BrandLockupLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun check(fontScale: Float) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ScanProTheme {
                    TopAppBar(
                        title = { Row { BrandLockup(subtitle = "Good morning") } },
                        actions = {
                            IconButton(onClick = {}) { Icon(Icons.Filled.Search, null) }
                            IconButton(onClick = {}) { Icon(Icons.Filled.Settings, null) }
                        }
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(300)
        val stacked = ApplicationProvider.getApplicationContext<Application>().getString(R.string.brand_wordmark)
        val node = compose.onNodeWithText(stacked, useUnmergedTree = true).fetchSemanticsNode()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val b = node.boundsInRoot
        // The two action buttons are 48 dp each on the right; the name must end before them.
        val actionsLeft = root.right - 2 * 48f * 2f
        assertTrue("starts on screen: ${b.left}", b.left >= 0f)
        assertTrue("ends before the action buttons: ${b.right} of $actionsLeft", b.right <= actionsLeft + 0.5f)
        assertTrue("inside the 64 dp bar: bottom ${b.bottom}", b.bottom <= 64f * 2f + 0.5f)
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()
        assertTrue("one line: ${layout.lineCount}", layout.lineCount == 1)
        assertFalse("nothing cut off: size ${layout.size} constraints ${layout.layoutInput.constraints} lines ${layout.lineCount} bounds $b root $root", layout.hasVisualOverflow)
    }

    @Test fun fitsHomeBarOnASmallPhone() = check(1f)

    @Test fun fitsHomeBarAtDoubleFontSize() = check(2f)
}
