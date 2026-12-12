package com.example.scanpro.scanner.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.scenes.LOADING_DELAY_MS
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Photos shared into ScanPro are copied behind a labelled loading state (e2e-ux-4), not a bare spinner on black,
 * and the loader keeps its own size instead of filling the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi", application = Application::class)
class IncomingImportLoadingTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows the copying label at a bounded size after the loading delay`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { IncomingImportProgress() } }
        var left = LOADING_DELAY_MS + 600L
        while (left > 0) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(50L)
            left -= 50L
        }
        compose.onNodeWithText("Copying photos…").assertIsDisplayed()
        val bounds = compose.onNodeWithTag("incoming_import_loading").getUnclippedBoundsInRoot()
        assertTrue("width ${bounds.width}", bounds.width in 124.dp..240.dp)
        assertTrue("height ${bounds.height}", bounds.height in 124.dp..220.dp)
    }
}
