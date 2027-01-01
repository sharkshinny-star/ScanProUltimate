package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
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

/** R154: the Read aloud chip, in the Text tab's scrolling chip row at 360 dp wide, keeps a chip's size, also at 2x text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ReadAloudChipLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun measure(fontScale: Float): Pair<Float, Float> {
        var w = 0; var h = 0; var d = 1f
        rule.setContent {
            val base = LocalDensity.current
            d = base.density
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.onGloballyPositioned { w = it.size.width; h = it.size.height }) { ReadAloudChip("Some text", enabled = true, readAloud = rememberReadAloud("doc")) }
                    }
                }
            }
        }
        rule.waitForIdle()
        return w / d to h / d
    }

    @Test fun chipIsBoundedAtNormalText() {
        val (w, h) = measure(1f)
        rule.onNodeWithText("Read aloud").assertExists()
        assertTrue("height $h", h in 32f..64f)
        assertTrue("width $w", w in 80f..260f)
    }

    @Test fun chipStaysBoundedAtDoubleText() {
        val (w, h) = measure(2f)
        rule.onNodeWithText("Read aloud").assertExists()
        assertTrue("height $h", h in 32f..96f)
        assertTrue("width $w", w <= 360f)
    }
}
