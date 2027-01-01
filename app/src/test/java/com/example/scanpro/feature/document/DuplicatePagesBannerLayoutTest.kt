package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R153: the warning wraps its text inside a screen-high parent (it must not take the screen) and can be dismissed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DuplicatePagesBannerLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun bannerIsBoundedAt360dpWithDoubleText() {
        var h = 0; var w = 0
        rule.setContent {
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.onGloballyPositioned { h = it.size.height; w = it.size.width }) { DuplicatePagesBanner(listOf(listOf(1, 3), listOf(5, 6, 9))) }
                    }
                }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        assertTrue("width ${w / d}", w / d <= 360f)
        assertTrue("height ${h / d}", h / d <= 420f)
    }

    @Test fun bannerStaysSmallAndDismisses() {
        var h = 0; var w = 0
        rule.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.onGloballyPositioned { h = it.size.height; w = it.size.width }) {
                        DuplicatePagesBanner(listOf(listOf(1, 3), listOf(5, 6, 9)))
                    }
                }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        rule.onNodeWithText("Pages 1, 3, 5, 6, 9", substring = true).assertExists()
        assertTrue("height ${h / d}", h / d in 60f..200f)
        assertTrue("width ${w / d}", w / d <= 411f)
        rule.onNodeWithText("Dismiss").performClick()
        rule.onNodeWithText("Dismiss").assertDoesNotExist()
    }
}
